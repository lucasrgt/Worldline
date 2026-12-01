import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Runs one script through both twins, twice each, in fresh headless JVMs and requires four
 * byte-identical {@code client-trace 1} files.
 */
final class ClientstepTwins {
  private static final String[] TWINS = {"mapped", "official"};
  private static final String HEADLESS = "CLIENTSTEP_HEADLESS=awt:true,display:false,lwjgl-natives:false";
  private final ClientstepWorkspace w;
  private final Path classes;
  private Path official; // the untouched client JAR, SHA-256-checked once per agree

  ClientstepTwins(ClientstepWorkspace workspace, Path classes) {
    w = workspace;
    this.classes = classes;
  }

  /**
   * Runs both twins twice and returns the single agreed trace hash. At most two game JVMs run at
   * once (the two runs of one twin), so a host never holds more than two 1 GB heaps for this. The
   * agreed trace is kept as NAME.trace; the per-process traces and run directories are deleted
   * once they have been compared.
   */
  String agree(Path script) throws Exception {
    String name = ClientstepWorkspace.stem(script);
    official = w.officialJar();
    boolean connect = ClientstepConnectRun.connect(script);
    ClientstepConnectRun server = new ClientstepConnectRun(w, classes);
    List<Path> traces = new ArrayList<>(), directories = new ArrayList<>();
    boolean sequential = "1".equals(System.getenv("CLIENTSTEP_SEQUENTIAL"));
    for (String twin : TWINS) {
      List<Process> pair = new ArrayList<Process>();
      for (int run = 1; run <= 2; run++) {
        Path directory = w.out.resolve("runs/" + name + "-" + twin + "-" + run);
        if (Files.exists(directory))
          w.delete(directory);
        Files.createDirectories(directory);
        directories.add(directory);
        Path trace = w.out.resolve(name + "-" + twin + "-" + run + ".trace");
        Files.deleteIfExists(trace);
        traces.add(trace);
        String agent = w.coverage && twin.equals("official") && run == 1 ? name : null;
        Process proc;
        if (connect) // server and client to completion, one pair at a time
          proc = server.run(twin, script, directory,
              (properties, arguments) -> launch(twin, script, trace, directory, agent, properties, arguments));
        else
          proc = launch(twin, script, trace, directory, agent,
              Collections.<String>emptyList(), Collections.<String>emptyList());
        pair.add(proc);
        if (sequential) {
          awaitChecked(proc, trace, twin, pair);
        }
      }
      if (!sequential) {
        for (int index = 0; index < 2; index++) {
          awaitChecked(pair.get(index), traces.get(traces.size() - 2 + index), twin, pair);
        }
      }
    }
    for (Path trace : traces)
      ClientstepWorkspace.require(Files.mismatch(traces.get(0), trace) == -1, "client traces differ: "
          + traces.get(0) + " vs " + trace + " (first line " + firstDifference(traces.get(0), trace) + ")");
    String sha = HexDigest.sha256Hex(Files.readAllBytes(traces.get(0)));
    Files.move(traces.get(0), w.out.resolve(name + ".trace"), StandardCopyOption.REPLACE_EXISTING);
    for (Path trace : traces) {
      Files.deleteIfExists(trace);
      Files.deleteIfExists(log(trace));
    }
    if (!"1".equals(System.getenv("CLIENTSTEP_KEEP"))) // CLIENTSTEP_KEEP=1 keeps the run directories
      for (Path directory : directories)
        w.delete(directory);
    return sha;
  }

  /**
   * Runs one headless official client JVM instrumented with JaCoCo (strictly one game process at a
   * time) and returns its trace SHA-256 so the caller can verify it against frozen evidence.
   */
  String officialCoverageOnce(Path script) throws Exception {
    String name = ClientstepWorkspace.stem(script);
    official = w.officialJar();
    ClientstepWorkspace.require(!ClientstepConnectRun.connect(script),
        "officialCoverageOnce is for singleplayer scripts only: " + name);
    Path directory = w.out.resolve("runs/" + name + "-official-cov");
    if (Files.exists(directory)) {
      w.delete(directory);
    }
    Files.createDirectories(directory);
    Path trace = w.out.resolve(name + "-official-cov.trace");
    Files.deleteIfExists(trace);
    Process process = launch("official", script, trace, directory, name,
        Collections.<String>emptyList(), Collections.<String>emptyList());
    awaitChecked(process, trace, "official", Collections.singletonList(process));
    String sha = HexDigest.sha256Hex(Files.readAllBytes(trace));
    Files.move(trace, w.out.resolve(name + ".trace"), StandardCopyOption.REPLACE_EXISTING);
    Files.deleteIfExists(log(trace));
    if (!"1".equals(System.getenv("CLIENTSTEP_KEEP"))) {
      w.delete(directory);
    }
    return sha;
  }

  private void awaitChecked(Process process, Path trace, String twin, List<Process> group)
      throws Exception {
    Path log = log(trace);
    if (!process.waitFor(3600, TimeUnit.SECONDS)) {
      for (Process p : group) {
        p.destroyForcibly();
      }
      throw new IllegalStateException("client twin timed out: " + log);
    }
    ClientstepWorkspace.require(process.exitValue() == 0, "client twin failed: " + tail(log));
    String output = ClientstepWorkspace.readUtf8(log);
    ClientstepWorkspace.require(output.contains(HEADLESS), "headless proof is absent from " + log);
    String source = twin.equals("mapped") ? "/minecraft/bin/net/minecraft/client/Minecraft.class"
        : w.game.officialSourceMarker;
    ClientstepWorkspace.require(output.contains("CLIENTSTEP_CLIENT_SOURCE=")
        && output.replace('\\', '/').contains(source), "wrong Minecraft class source in " + log);
  }

  /**
   * One headless twin JVM: java.awt.headless, no DISPLAY/WAYLAND_DISPLAY/XAUTHORITY in its
   * environment, and a class path that holds no LWJGL, JInput or audio library, only the
   * driver, the Worldline LWJGL stand-ins and the client classes.
   */
  private Process launch(String twin, Path script, Path trace, Path directory, String agent,
      List<String> properties, List<String> arguments) throws IOException {
    String sep = File.pathSeparator;
    boolean mapped = twin.equals("mapped");
    String game = mapped
        ? classes.resolve("mapped") + sep + classes.resolve("headless") + sep
            + w.workspace.resolve("minecraft/bin") + sep + classes.resolve("resources")
        : classes.resolve("official") + sep + classes.resolve("headless") + sep
            + official;
    if (!arguments.isEmpty()) // connect mode: the wire barrier classes beside the driver
      game += sep + classes.resolve("wire-sync");
    String asm = ClientstepWorkspace.ASM;
    List<String> command = new ArrayList<>(List.of(ClientstepWorkspace.java("java"), "--add-exports",
        asm + "=ALL-UNNAMED", "--add-exports", asm + ".tree=ALL-UNNAMED", "--add-opens",
        "java.base/java.util=ALL-UNNAMED", "--add-opens", "java.base/java.lang=ALL-UNNAMED",
        "-Djava.awt.headless=true", "-Dclientstep.game=" + w.game.id, "-Duser.home=" + directory, "-Xmx1g"));
    command.addAll(w.game.jvmOptions());
    String tmpDir = System.getenv("TMPDIR");
    if (tmpDir != null && !tmpDir.isEmpty()) {
      command.add("-Djava.io.tmpdir=" + tmpDir);
    }
    if (agent != null) {
      Path dump = w.out.resolve("coverage/classes");
      Files.createDirectories(dump);
      command.add("-javaagent:" + w.jacoco("agent") + "=destfile=" + w.out.resolve("coverage/" + agent + ".exec")
          + ",append=false,inclnolocationclasses=true,includes=*,excludes=Clientstep*:org.lwjgl.*:Wire*:BoundedSleep"
          + ",exclclassloader=WireLauncher"); // the peer's loader: its client is the wire's, not this one
      command.add("-Dclientstep.dump=" + dump);
    }
    command.addAll(properties);
    command.addAll(List.of("-cp", classes.resolve("launcher").toString(), "ClientstepLauncher",
        mapped ? "net/minecraft/src/" : "-", game,
        mapped ? "net.minecraft.src.ClientstepMain" : "ClientstepMain", script.toString(),
        trace.toString(), directory.toString()));
    command.addAll(arguments);
    ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile())
        .redirectErrorStream(true).redirectOutput(log(trace).toFile());
    Map<String, String> environment = builder.environment();
    environment.remove("DISPLAY");
    environment.remove("WAYLAND_DISPLAY");
    environment.remove("XAUTHORITY");
    return builder.start();
  }

  private static Path log(Path trace) {
    return trace.resolveSibling(trace.getFileName() + ".log");
  }

  private static String tail(Path log) throws IOException {
    List<String> lines = Files.readAllLines(log);
    return log + "\n" + String.join("\n", lines.subList(Math.max(0, lines.size() - 15), lines.size()));
  }

  private static String firstDifference(Path left, Path right) throws IOException {
    List<String> a = Files.readAllLines(left), b = Files.readAllLines(right);
    for (int index = 0; index < Math.min(a.size(), b.size()); index++)
      if (!a.get(index).equals(b.get(index)))
        return (index + 1) + ": " + a.get(index) + " | " + b.get(index);
    return Math.min(a.size(), b.size()) + 1 + ": length";
  }
}
