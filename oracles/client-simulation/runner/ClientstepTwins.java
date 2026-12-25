import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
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
  private volatile Path official; // the untouched client JAR, SHA-256-checked once per agree
  private Path[] preHeadless;
  private Path[] preConnect;

  ClientstepTwins(ClientstepWorkspace workspace, Path classes) {
    w = workspace;
    this.classes = classes;
  }

  private synchronized Path[] ensurePre(boolean connect, ClientstepConnectRun server) throws Exception {
    if (connect) {
      if (preConnect == null) {
        preConnect = w.preRewritten(classes, "connect",
            List.of("-Dclientstep.connect=" + server.names("mapped")),
            List.of("-Dclientstep.connect=" + server.names("official")));
      }
      return preConnect;
    }
    if (preHeadless == null) {
      preHeadless = w.preRewritten(classes, "headless", List.of(), List.of());
    }
    return preHeadless;
  }

  /** Rewrites the class trees a release 8 twin launches from; a modular twin rewrites as it loads. */
  Path prepare(Path script) throws Exception {
    if (!w.twin.isModular())
      ensurePre(ClientstepConnectRun.connect(script), new ClientstepConnectRun(w, classes));
    return script;
  }

  /**
   * Runs both twins twice and returns the single agreed trace hash. At most two game JVMs of one case
   * run at once (the two runs of one twin); each takes a slot of the machine's budget (GameSlots). The
   * agreed trace is kept as NAME.trace; the per-process traces and run directories are deleted
   * once they have been compared.
   */
  String agree(Path script) throws Exception {
    return agree(script, false);
  }

  /** As above; {@code confirm} runs the official twin once, for a case whose 4/4 proof holds (FreezeProof). */
  String agree(Path script, boolean confirm) throws Exception {
    String name = ClientstepWorkspace.stem(script);
    official = w.officialJar();
    boolean connect = ClientstepConnectRun.connect(script);
    ClientstepConnectRun server = new ClientstepConnectRun(w, classes);
    prepare(script);
    List<Path> traces = new ArrayList<>(), directories = new ArrayList<>();
    // CLIENTSTEP_SEQUENTIAL=1: one game JVM at a time (each run is awaited before the next starts)
    boolean sequential = "1".equals(System.getenv("CLIENTSTEP_SEQUENTIAL"));
    for (String twin : confirm ? new String[] {"official"} : VerifyMode.twins(TWINS)) {
      List<Process> pair = new ArrayList<>();
      for (int run = 1; run <= (confirm ? 1 : VerifyMode.runs()); run++) {
        Path directory = w.out.resolve("runs/" + name + "-" + twin + "-" + run);
        if (Files.exists(directory))
          w.delete(directory);
        Files.createDirectories(directory);
        directories.add(directory);
        Path trace = w.out.resolve(name + "-" + twin + "-" + run + ".trace");
        Files.deleteIfExists(trace);
        traces.add(trace);
        String agent = w.coverage && twin.equals("official") && run == 1
            ? (connect ? "connect-" + name : name) : null;
        Process process = connect // server and client to completion, one pair at a time
            ? server.run(twin, script, directory,
                (properties, arguments) -> launch(twin, script, trace, directory, agent, properties, arguments))
            : launch(twin, script, trace, directory, agent, List.of(), List.of());
        pair.add(process);
        if (sequential)
          awaitChecked(process, trace, twin, connect, pair);
      }
      if (!sequential)
        for (int index = 0; index < pair.size(); index++)
          awaitChecked(pair.get(index), traces.get(traces.size() - pair.size() + index), twin, connect, pair);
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

  /** Runs one official vanilla process to produce a reference trace verified against its frozen hash. */
  Path referenceVanilla(Path script, String expectedSha) throws Exception {
    String name = ClientstepWorkspace.stem(script);
    official = w.officialJar(); // launch puts it on the class path, as agree and candidate do
    Path target = w.out.resolve(name + ".trace");
    if (expectedSha != null && Files.isRegularFile(target) // null: a live vanilla run on this game JDK
        && HexDigest.sha256Hex(Files.readAllBytes(target)).equals(expectedSha))
      return target;
    Path directory = w.out.resolve("runs/" + name + "-ref");
    if (Files.exists(directory))
      w.delete(directory);
    Files.createDirectories(directory);
    Path trace = w.out.resolve(name + "-ref.trace");
    Files.deleteIfExists(trace);
    Process process = launch("official", script, trace, directory, null, List.of(), List.of());
    Path log = log(trace);
    if (!process.waitFor(3600, TimeUnit.SECONDS)) {
      process.destroyForcibly();
      throw new IllegalStateException("vanilla reference timed out: " + log);
    }
    ClientstepWorkspace.require(process.exitValue() == 0, "vanilla reference failed: " + tail(log));
    String sha = HexDigest.sha256Hex(Files.readAllBytes(trace));
    ClientstepWorkspace.require(expectedSha == null || sha.equals(expectedSha),
        name + " reference trace no longer matches frozen vanilla sha256 " + expectedSha + ": " + sha);
    Files.move(trace, target, StandardCopyOption.REPLACE_EXISTING);
    Files.deleteIfExists(log);
    w.delete(directory);
    return target;
  }

  /** Run the official headless client once against an explicitly selected external server. */
  void candidate(Path script, Path binary) throws Exception {
    official = w.officialJar();
    String name = ClientstepWorkspace.stem(script);
    String expected = Files.readString(script.resolveSibling(name + ".sha256")).trim();
    Path directory = Files.createTempDirectory(w.out, "candidate-" + name + "-");
    Path trace = directory.resolve("session.trace");
    var server = new ClientstepConnectRun(w, classes);
    Process process = server.run("official", script, directory,
        (properties, arguments) -> launch("official", script, trace, directory, null, properties, arguments), binary);
    String output = Files.readString(log(trace), StandardCharsets.UTF_8);
    ClientstepWorkspace.require(process.exitValue() == 0 && output.contains(HEADLESS)
        && output.replace('\\', '/').contains(w.game.officialSourceMarker), "candidate run failed: " + directory);
    String actual = HexDigest.sha256Hex(Files.readAllBytes(trace));
    System.out.println("CONNECT_CANDIDATE case=" + name + " expected=" + expected + " actual=" + actual
        + " server=" + HexDigest.sha256Hex(Files.readAllBytes(binary)) + " trace=" + trace);
    ClientstepWorkspace.require(actual.equals(expected), "candidate trace differs: " + directory);
  }

  /**
   * Runs one official client JVM (or connect server and client pair) instrumented with JaCoCo and
   * returns its trace SHA-256 for the caller to check against the frozen evidence.
   */
  String officialCoverageOnce(Path script) throws Exception {
    String name = ClientstepWorkspace.stem(script);
    official = w.officialJar();
    boolean connect = ClientstepConnectRun.connect(script);
    prepare(script);
    String execName = connect ? "connect-" + name : name;
    Path directory = w.out.resolve("runs/" + execName + "-official-cov");
    if (Files.exists(directory))
      w.delete(directory);
    Files.createDirectories(directory);
    Path trace = w.out.resolve(execName + "-official-cov.trace");
    Files.deleteIfExists(trace);
    Process process = connect
        ? new ClientstepConnectRun(w, classes).run("official", script, directory,
            (properties, arguments) -> launch("official", script, trace, directory, execName, properties, arguments))
        : launch("official", script, trace, directory, execName, List.of(), List.of());
    awaitChecked(process, trace, "official", connect, List.of(process));
    String sha = HexDigest.sha256Hex(Files.readAllBytes(trace));
    Files.move(trace, w.out.resolve(name + ".trace"), StandardCopyOption.REPLACE_EXISTING);
    Files.deleteIfExists(log(trace));
    if (!"1".equals(System.getenv("CLIENTSTEP_KEEP")))
      w.delete(directory);
    return sha;
  }

  /** Waits for one twin JVM and checks its exit, its headless proof and its Minecraft class source. */
  private void awaitChecked(Process process, Path trace, String twin, boolean connect, List<Process> group)
      throws Exception {
    Path log = log(trace);
    if (!process.waitFor(3600, TimeUnit.SECONDS)) {
      group.forEach(Process::destroyForcibly);
      throw new IllegalStateException("client twin timed out: " + log);
    }
    if (process.exitValue() != 0)
      group.forEach(Process::destroyForcibly); // its twin must not go on in a directory a new attempt reuses
    ClientstepWorkspace.require(process.exitValue() == 0, "client twin failed: " + tail(log));
    String output = Files.readString(log, StandardCharsets.UTF_8);
    ClientstepWorkspace.require(output.contains(HEADLESS), "headless proof is absent from " + log);
    String source;
    if (w.twin.isModular()) {
      source = twin.equals("mapped") ? "/minecraft/bin/net/minecraft/client/Minecraft.class"
          : w.game.officialSourceMarker;
    } else {
      String tag = connect ? "connect" : "headless";
      source = twin.equals("mapped")
          ? "/pre-" + tag + "-mapped/net/minecraft/client/Minecraft.class"
          : "/pre-" + tag + "-official.jar!/net/minecraft/client/Minecraft.class";
    }
    ClientstepWorkspace.require(output.contains("CLIENTSTEP_CLIENT_SOURCE=")
        && output.replace('\\', '/').contains(source), "wrong Minecraft class source in " + log);
  }

  /**
   * One headless twin JVM: java.awt.headless, no DISPLAY/WAYLAND_DISPLAY/XAUTHORITY in its
   * environment, and a class path that holds no LWJGL, JInput or audio library, only the
   * driver, the Worldline LWJGL stand-ins and the client classes.
   */
  Process launch(String side, Path script, Path trace, Path directory, String agent,
      List<String> properties, List<String> arguments) throws IOException {
    String sep = File.pathSeparator;
    boolean mapped = side.equals("mapped");
    boolean connect = !arguments.isEmpty();
    String mainClass = mapped ? "net.minecraft.src.ClientstepMain" : "ClientstepMain";
    List<String> command;
    if (w.twin.isModular()) {
      String game = mapped
          ? classes.resolve("mapped") + sep + classes.resolve("headless") + sep
              + w.workspace.resolve("minecraft/bin") + sep + classes.resolve("resources")
          : classes.resolve("official") + sep + classes.resolve("headless") + sep + official;
      if (connect) // connect mode: the wire barrier classes beside the driver
        game += sep + classes.resolve("wire-sync");
      String asm = ClientstepWorkspace.ASM;
      command = new ArrayList<>(List.of(w.twin.executable(), "--add-exports",
          asm + "=ALL-UNNAMED", "--add-exports", asm + ".tree=ALL-UNNAMED", "--add-opens",
          "java.base/java.util=ALL-UNNAMED", "--add-opens", "java.base/java.lang=ALL-UNNAMED",
          "-Djava.awt.headless=true", "-Dclientstep.game=" + w.game.id, "-Duser.home=" + directory, "-Xmx1g"));
      command.addAll(w.game.jvmOptions());
      command.addAll(tmpDir());
      if (agent != null) {
        Path dump = Files.createDirectories(w.out.resolve("coverage/classes"));
        command.add(coverageAgent(agent));
        command.add("-Dclientstep.dump=" + dump);
      }
      command.addAll(properties);
      command.addAll(List.of("-cp", classes.resolve("launcher").toString(), "ClientstepLauncher",
          mapped ? "net/minecraft/src/" : "-", game, mainClass,
          script.toString(), trace.toString(), directory.toString()));
    } else {
      Path[] pre = connect ? preConnect : preHeadless;
      String game = mapped
          ? classes.resolve("mapped") + sep + classes.resolve("headless") + sep
              + pre[0] + sep + classes.resolve("resources")
          : classes.resolve("official") + sep + classes.resolve("headless") + sep + pre[1];
      if (connect)
        game += sep + classes.resolve("wire-sync");
      command = new ArrayList<>(List.of(w.twin.executable(), "-Djava.awt.headless=true",
          "-Dclientstep.game=" + w.game.id, "-Duser.home=" + directory, "-Xmx1g"));
      command.addAll(w.game.jvmOptions());
      command.addAll(tmpDir());
      if (agent != null) {
        ClientstepCoverage.unpackGame(pre[1], w.out.resolve("coverage/classes"));
        command.add(coverageAgent(agent));
      }
      command.addAll(properties);
      command.addAll(List.of("-cp", game, mainClass,
          script.toString(), trace.toString(), directory.toString()));
    }
    command.addAll(arguments);
    ProcessBuilder builder = new ProcessBuilder(JvmThroughput.command(command)).directory(directory.toFile())
        .redirectErrorStream(true).redirectOutput(log(trace).toFile());
    TwinJava.stripDisplay(builder);
    return GameSlots.start(builder, "client " + trace.getFileName());
  }

  private String coverageAgent(String name) {
    return "-javaagent:" + w.jacoco("agent") + "=destfile=" + w.out.resolve("coverage/" + name + ".exec")
        + ",append=false,inclnolocationclasses=" + w.twin.isModular() + ",includes=*"
        + ",excludes=Clientstep*:org.lwjgl.*:Wire*:NetworkWriterSchedule*:BoundedSleep"
        + ",exclclassloader=WireLauncher"; // the peer's loader: its client is the wire's, not this one
  }

  /** TMPDIR, when set, becomes the twin's java.io.tmpdir. */
  private static List<String> tmpDir() {
    String tmpDir = System.getenv("TMPDIR");
    return tmpDir == null || tmpDir.isEmpty() ? List.of() : List.of("-Djava.io.tmpdir=" + tmpDir);
  }

  static Path log(Path trace) {
    return trace.resolveSibling(trace.getFileName() + ".log");
  }

  static String tail(Path log) throws IOException {
    List<String> lines = Files.readAllLines(log);
    return log + "\n" + String.join("\n", lines.subList(Math.max(0, lines.size() - 15), lines.size()));
  }

  static String firstDifference(Path left, Path right) throws IOException {
    List<String> a = Files.readAllLines(left), b = Files.readAllLines(right);
    for (int index = 0; index < Math.min(a.size(), b.size()); index++)
      if (!a.get(index).equals(b.get(index)))
        return (index + 1) + ": " + a.get(index) + " | " + b.get(index);
    return Math.min(a.size(), b.size()) + 1 + ": length";
  }
}
