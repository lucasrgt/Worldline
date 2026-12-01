import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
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
    List<Path> traces = new ArrayList<>(), directories = new ArrayList<>();
    for (String twin : TWINS) {
      List<Process> pair = new ArrayList<>();
      for (int run = 1; run <= 2; run++) {
        Path directory = w.out.resolve("runs/" + name + "-" + twin + "-" + run);
        if (Files.exists(directory))
          w.delete(directory);
        Files.createDirectories(directory);
        directories.add(directory);
        Path trace = w.out.resolve(name + "-" + twin + "-" + run + ".trace");
        Files.deleteIfExists(trace);
        traces.add(trace);
        boolean agent = w.coverage && twin.equals("official") && run == 1;
        pair.add(launch(twin, script, trace, directory, agent ? name : null));
      }
      for (int index = 0; index < 2; index++) {
        Process process = pair.get(index);
        Path log = log(traces.get(traces.size() - 2 + index));
        if (!process.waitFor(3600, TimeUnit.SECONDS)) {
          pair.forEach(Process::destroyForcibly);
          throw new IllegalStateException("client twin timed out: " + log);
        }
        ClientstepWorkspace.require(process.exitValue() == 0, "client twin failed: " + tail(log));
        String output = Files.readString(log, StandardCharsets.UTF_8);
        ClientstepWorkspace.require(output.contains(HEADLESS), "headless proof is absent from " + log);
        String source = twin.equals("mapped") ? "/minecraft/bin/net/minecraft/client/Minecraft.class"
            : "/jars/minecraft.jar!/net/minecraft/client/Minecraft.class";
        ClientstepWorkspace.require(output.contains("CLIENTSTEP_CLIENT_SOURCE=")
            && output.replace('\\', '/').contains(source), "wrong Minecraft class source in " + log);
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
    for (Path directory : directories)
      w.delete(directory);
    return sha;
  }

  /** Runs one official vanilla process to produce a reference trace verified against its frozen hash. */
  Path referenceVanilla(Path script, String expectedSha) throws Exception {
    String name = ClientstepWorkspace.stem(script);
    Path target = w.out.resolve(name + ".trace");
    if (Files.isRegularFile(target)
        && HexDigest.sha256Hex(Files.readAllBytes(target)).equals(expectedSha))
      return target;
    Path directory = w.out.resolve("runs/" + name + "-ref");
    if (Files.exists(directory))
      w.delete(directory);
    Files.createDirectories(directory);
    Path trace = w.out.resolve(name + "-ref.trace");
    Files.deleteIfExists(trace);
    Process process = launch("official", script, trace, directory, null);
    Path log = log(trace);
    if (!process.waitFor(3600, TimeUnit.SECONDS)) {
      process.destroyForcibly();
      throw new IllegalStateException("vanilla reference timed out: " + log);
    }
    ClientstepWorkspace.require(process.exitValue() == 0, "vanilla reference failed: " + tail(log));
    String sha = HexDigest.sha256Hex(Files.readAllBytes(trace));
    ClientstepWorkspace.require(sha.equals(expectedSha),
        name + " reference trace no longer matches frozen vanilla sha256 " + expectedSha + ": " + sha);
    Files.move(trace, target, StandardCopyOption.REPLACE_EXISTING);
    Files.deleteIfExists(log);
    w.delete(directory);
    return target;
  }

  /** Runs two fresh headless processes of one mod variant and requires byte-identical traces. */
  String agreeVariant(Path script, ClientstepVariant variant, Path agentJar) throws Exception {
    String name = ClientstepWorkspace.stem(script);
    String twin = variant.twin();
    List<Path> traces = new ArrayList<Path>();
    List<Path> directories = new ArrayList<Path>();
    List<Process> pair = new ArrayList<Process>();
    for (int run = 1; run <= 2; run++) {
      Path directory = w.out.resolve("runs/" + variant.id + "-" + name + "-" + twin + "-" + run);
      if (Files.exists(directory))
        w.delete(directory);
      Files.createDirectories(directory);
      directories.add(directory);
      Path trace = w.out.resolve(variant.id + "-" + name + "-" + twin + "-" + run + ".trace");
      Files.deleteIfExists(trace);
      traces.add(trace);
      pair.add(launchVariant(variant, agentJar, script, trace, directory));
    }
    for (int index = 0; index < 2; index++) {
      Process process = pair.get(index);
      Path log = log(traces.get(index));
      if (!process.waitFor(3600, TimeUnit.SECONDS)) {
        for (int j = 0; j < pair.size(); j++)
          pair.get(j).destroyForcibly();
        throw new IllegalStateException("client variant timed out: " + log);
      }
      if ("1".equals(System.getenv("CLIENTSTEP_COLLECT")) && index == 0)
        printUnlisted(log);
      ClientstepWorkspace.require(process.exitValue() == 0,
          "client variant failed: " + tail(log));
      String output = new String(Files.readAllBytes(log), StandardCharsets.UTF_8);
      ClientstepWorkspace.require(output.contains(HEADLESS),
          "headless proof is absent from " + log);
      String expected = variant.launch.equals("knot")
          ? "client-intermediary.jar!/net/minecraft/client/Minecraft.class"
          : "/jars/minecraft.jar!/net/minecraft/client/Minecraft.class";
      ClientstepWorkspace.require(output.contains("CLIENTSTEP_CLIENT_SOURCE=")
          && output.replace('\\', '/').contains(expected),
          "wrong Minecraft class source in " + log);
    }
    byte[] first = Files.readAllBytes(traces.get(0));
    byte[] second = Files.readAllBytes(traces.get(1));
    ClientstepWorkspace.require(java.util.Arrays.equals(first, second),
        "client variant traces differ: " + traces.get(0) + " vs " + traces.get(1)
            + " (first line " + firstDifference(traces.get(0), traces.get(1)) + ")");
    String sha = HexDigest.sha256Hex(first);
    Files.move(traces.get(0), w.out.resolve(variant.id + "-" + name + ".trace"),
        StandardCopyOption.REPLACE_EXISTING);
    for (int i = 0; i < traces.size(); i++) {
      Files.deleteIfExists(traces.get(i));
      Files.deleteIfExists(log(traces.get(i)));
    }
    for (int i = 0; i < directories.size(); i++)
      w.delete(directories.get(i));
    return sha;
  }

  private Process launchVariant(ClientstepVariant variant, Path agentJar, Path script, Path trace,
      Path directory) throws IOException {
    String twin = variant.twin();
    List<String> policyLines = new ArrayList<String>();
    policyLines.add("clientstep-policy 1");
    policyLines.add("own " + classes.resolve(twin));
    policyLines.add("own " + classes.resolve("headless"));
    if (variant.launch.equals("jar-mod"))
      policyLines.add("game " + w.workspace.resolve("jars/minecraft.jar"));
    policyLines.addAll(variant.prepare(directory));
    Path policy = directory.resolve("clientstep.policy");
    StringBuilder policyText = new StringBuilder();
    for (int i = 0; i < policyLines.size(); i++)
      policyText.append(policyLines.get(i)).append('\n');
    Files.write(policy, policyText.toString().getBytes(StandardCharsets.UTF_8));
    List<String> command = variant.launch.equals("knot")
        ? ClientstepKnot.command(w, classes, variant, agentJar, policy, script, trace, directory)
        : jarModCommand(variant, agentJar, policy, script, trace, directory);
    ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile())
        .redirectErrorStream(true).redirectOutput(log(trace).toFile());
    Map<String, String> environment = builder.environment();
    environment.remove("DISPLAY");
    environment.remove("WAYLAND_DISPLAY");
    environment.remove("XAUTHORITY");
    return builder.start();
  }

  private List<String> jarModCommand(ClientstepVariant variant, Path agentJar, Path policy,
      Path script, Path trace, Path directory) {
    String sep = File.pathSeparator;
    StringBuilder game = new StringBuilder();
    game.append(classes.resolve("official")).append(sep).append(classes.resolve("headless"));
    List<Path> overlays = variant.overlays(directory);
    for (int i = 0; i < overlays.size(); i++)
      game.append(sep).append(overlays.get(i));
    game.append(sep).append(w.workspace.resolve("jars/minecraft.jar"));
    String asm = ClientstepWorkspace.ASM;
    List<String> cmd = new ArrayList<String>();
    cmd.add(ClientstepWorkspace.java("java"));
    cmd.add("--add-exports");
    cmd.add(asm + "=ALL-UNNAMED");
    cmd.add("--add-exports");
    cmd.add(asm + ".tree=ALL-UNNAMED");
    cmd.add("--add-opens");
    cmd.add("java.base/java.util=ALL-UNNAMED");
    cmd.add("--add-opens");
    cmd.add("java.base/java.lang=ALL-UNNAMED");
    cmd.add("--add-opens");
    cmd.add("java.base/java.net=ALL-UNNAMED");
    cmd.add("-Djava.awt.headless=true");
    cmd.add("-Duser.home=" + directory);
    cmd.add("-Xmx1g");
    cmd.addAll(variant.jvmArgs);
    if ("1".equals(System.getenv("CLIENTSTEP_COLLECT")))
      cmd.add("-Dclientstep.collect=true");
    cmd.add("-javaagent:" + agentJar + "=" + policy);
    cmd.add("-cp");
    cmd.add(classes.resolve("launcher").toString());
    cmd.add("ClientstepLauncher");
    cmd.add("@agent");
    cmd.add(game.toString());
    cmd.add("ClientstepMain");
    cmd.add(script.toString());
    cmd.add(trace.toString());
    cmd.add(directory.toString());
    return cmd;
  }

  private static void printUnlisted(Path log) throws IOException {
    java.util.Set<String> seen = new java.util.TreeSet<String>();
    List<String> lines = Files.readAllLines(log, StandardCharsets.UTF_8);
    for (int i = 0; i < lines.size(); i++)
      if (lines.get(i).startsWith("CLIENTSTEP_AGENT_UNLISTED "))
        seen.add(lines.get(i));
    for (String line : seen)
      System.out.println("  " + line);
  }

  /**
   * One headless twin JVM: java.awt.headless, no DISPLAY/WAYLAND_DISPLAY/XAUTHORITY in its
   * environment, and a class path that holds no LWJGL, JInput or audio library, only the
   * driver, the Worldline LWJGL stand-ins and the client classes.
   */
  private Process launch(String twin, Path script, Path trace, Path directory, String agent) throws IOException {
    String sep = File.pathSeparator;
    boolean mapped = twin.equals("mapped");
    String game = mapped
        ? classes.resolve("mapped") + sep + classes.resolve("headless") + sep
            + w.workspace.resolve("minecraft/bin") + sep + classes.resolve("resources")
        : classes.resolve("official") + sep + classes.resolve("headless") + sep
            + w.workspace.resolve("jars/minecraft.jar");
    String asm = ClientstepWorkspace.ASM;
    List<String> command = new ArrayList<>(List.of(ClientstepWorkspace.java("java"), "--add-exports",
        asm + "=ALL-UNNAMED", "--add-exports", asm + ".tree=ALL-UNNAMED", "--add-opens",
        "java.base/java.util=ALL-UNNAMED", "--add-opens", "java.base/java.lang=ALL-UNNAMED",
        "-Djava.awt.headless=true", "-Duser.home=" + directory, "-Xmx1g"));
    if (agent != null) {
      Path dump = w.out.resolve("coverage/classes");
      Files.createDirectories(dump);
      command.add("-javaagent:" + w.jacoco("agent") + "=destfile=" + w.out.resolve("coverage/" + agent + ".exec")
          + ",append=false,inclnolocationclasses=true,includes=*,excludes=Clientstep*:org.lwjgl.*");
      command.add("-Dclientstep.dump=" + dump);
    }
    command.addAll(List.of("-cp", classes.resolve("launcher").toString(), "ClientstepLauncher",
        mapped ? "net/minecraft/src/" : "-", game,
        mapped ? "net.minecraft.src.ClientstepMain" : "ClientstepMain", script.toString(),
        trace.toString(), directory.toString()));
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
