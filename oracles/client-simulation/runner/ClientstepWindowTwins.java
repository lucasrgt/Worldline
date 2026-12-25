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
 * Runs one script through the real-window driver: the mapped twin twice, then the official twin
 * twice, each game process alone on its own private display (ClientstepWindowDisplay), at most two
 * at once. The class path holds the real LWJGL 2.9.4, JInput and paulscode JARs of the RetroMCP
 * workspace and no stand-in; OpenAL Soft writes the mixed output to a WAV file per run. The four
 * traces must be byte-identical; the mixed audio is summarised per run (ClientstepWindowWav).
 */
final class ClientstepWindowTwins {
  private static final String[] TWINS = {"mapped", "official"};
  private static final String[] LIBRARIES = {
      "org/lwjgl/lwjgl/lwjgl/2.9.4-nightly-20150209/lwjgl-2.9.4-nightly-20150209.jar",
      "org/lwjgl/lwjgl/lwjgl_util/2.9.4-nightly-20150209/lwjgl_util-2.9.4-nightly-20150209.jar",
      "net/java/jinput/jinput/2.0.5/jinput-2.0.5.jar", "net/java/jutils/jutils/1.0.0/jutils-1.0.0.jar",
      "com/paulscode/soundsystem/20120107/soundsystem-20120107.jar",
      "com/paulscode/librarylwjglopenal/20100824/librarylwjglopenal-20100824.jar",
      "com/paulscode/codecjorbis/20230120/codecjorbis-20230120.jar",
      "com/paulscode/codecwav/20101023/codecwav-20101023.jar"};
  private final ClientstepWorkspace w;
  private final Path classes;
  final Path out;
  final ClientstepWindowResources resources;
  private final Path[] preWindow;

  ClientstepWindowTwins(ClientstepWorkspace workspace, Path classes) throws Exception {
    w = workspace;
    this.classes = classes;
    out = w.out.resolve("window");
    Files.createDirectories(out);
    resources = new ClientstepWindowResources(w, out);
    preWindow = w.twin.isModular() ? null
        : w.preRewritten(classes, "window", List.of("-Dclientstep.window=1"),
            List.of("-Dclientstep.window=1"));
  }

  /** Runs the four processes and returns the agreed trace hash; NAME.trace and NAME.audio stay. */
  String agree(Path script) throws Exception {
    return agree(script, false);
  }

  /** With scene set, each process writes the title screen's RGBA framebuffer instead of a trace. */
  String agree(Path script, boolean scene) throws Exception {
    return agree(script, scene, false);
  }

  /** As above; {@code confirm} runs the official twin once, for a case whose 4/4 proof holds (FreezeProof). */
  String agree(Path script, boolean scene, boolean confirm) throws Exception {
    String name = ClientstepWorkspace.stem(script);
    List<Path> traces = new ArrayList<>(), directories = new ArrayList<>();
    List<String> audio = new ArrayList<>();
    Path logs = Files.createDirectories(out.resolve("logs"));
    boolean serial = "1".equals(System.getenv("WORLDLINE_WINDOW_SERIAL"));
    for (String twin : confirm ? new String[] {"official"} : VerifyMode.twins(TWINS)) {
      List<Process> pair = new ArrayList<>();
      List<ClientstepWindowDisplay> displays = new ArrayList<>();
      try {
        int runs = confirm ? 1 : VerifyMode.runs();
        for (int run = 1; run <= runs; run++) {
          Path directory = out.resolve("runs/" + name + "-" + twin + "-" + run);
          if (Files.exists(directory))
            w.delete(directory);
          Files.createDirectories(directory);
          directories.add(directory);
          Path trace = out.resolve(name + "-" + twin + "-" + run + ".trace");
          Files.deleteIfExists(trace);
          traces.add(trace);
          ClientstepWindowDisplay display = new ClientstepWindowDisplay(logs);
          displays.add(display);
          String agent = w.coverage && twin.equals("official") && run == 1 ? "window-" + name : null;
          pair.add(launch(display, twin, script, trace, directory, scene ? "scene" : null, agent));
          if (serial) {
            awaitPair(pair, traces, displays, directories, audio, twin);
            pair.clear();
            for (ClientstepWindowDisplay used : displays)
              used.close();
            displays.clear();
          }
        }
        awaitPair(pair, traces, displays, directories, audio, twin);
      } finally {
        for (Process process : pair)
          if (process.isAlive()) {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
          }
        for (ClientstepWindowDisplay display : displays)
          display.close();
      }
    }
    for (Path trace : traces)
      ClientstepWorkspace.require(Files.mismatch(traces.get(0), trace) == -1, "window traces differ: " + traces.get(0)
          + " vs " + trace + (scene ? "" : " (first line " + firstDifference(traces.get(0), trace) + ")"));
    String sha = HexDigest.sha256Hex(Files.readAllBytes(traces.get(0)));
    Files.move(traces.get(0), out.resolve(name + ".trace"), StandardCopyOption.REPLACE_EXISTING);
    Files.writeString(out.resolve(name + ".audio"), audio.isEmpty() ? "" : String.join("\n", audio) + "\n",
        StandardCharsets.UTF_8);
    for (Path trace : traces) {
      Files.deleteIfExists(trace);
      Files.deleteIfExists(log(trace));
    }
    if (!"1".equals(System.getenv("CLIENTSTEP_WINDOW_KEEP")))
      for (Path directory : directories)
        w.delete(directory);
    return sha;
  }

  private void awaitPair(List<Process> pair, List<Path> traces, List<ClientstepWindowDisplay> displays,
      List<Path> directories, List<String> audio, String twin) throws Exception {
    for (int index = 0; index < pair.size(); index++) {
      Process process = pair.get(index);
      Path trace = traces.get(traces.size() - pair.size() + index), log = log(trace);
      if (!process.waitFor(3600, TimeUnit.SECONDS))
        throw new IllegalStateException("window twin timed out: " + log);
      ClientstepWorkspace.require(process.exitValue() == 0, "window twin failed: " + tail(log));
      String output = Files.readString(log, StandardCharsets.UTF_8);
      ClientstepWorkspace.require(output.contains("CLIENTSTEP_WINDOW=display:" + displays.get(index).display
          + ",created:true"), "no private-display proof in " + log);
      ClientstepWorkspace.require(output.replace('\\', '/').contains(source(twin)),
          "wrong Minecraft class source in " + log);
      Path wav = directories.get(directories.size() - pair.size() + index).resolve("mixed.wav");
      audio.add(twin + "-" + (index + 1) + " " + displays.get(index).backend + " "
          + ClientstepWindowWav.summary(wav));
    }
  }

  /** Where the twin's Minecraft class must come from. */
  private String source(String twin) {
    boolean mapped = twin.equals("mapped");
    return (w.twin.isModular() ? mapped ? "/minecraft/bin" : "/jars/minecraft.jar!"
        : mapped ? "/pre-window-mapped" : "/pre-window-official.jar!") + "/net/minecraft/client/Minecraft.class";
  }

  /** Runs one official real-window JVM under JaCoCo on a private display and returns its trace SHA-256. */
  String officialCoverageOnce(Path script) throws Exception {
    String name = ClientstepWorkspace.stem(script);
    Path logs = Files.createDirectories(out.resolve("logs"));
    Path directory = out.resolve("runs/" + name + "-official-cov");
    if (Files.exists(directory))
      w.delete(directory);
    Files.createDirectories(directory);
    Path trace = out.resolve(name + "-official-cov.trace");
    Files.deleteIfExists(trace);
    ClientstepWindowDisplay display = new ClientstepWindowDisplay(logs);
    Process process = null;
    try {
      process = launch(display, "official", script, trace, directory, null, "window-" + name);
      Path log = log(trace);
      if (!process.waitFor(3600, TimeUnit.SECONDS))
        throw new IllegalStateException("window official coverage timed out: " + log);
      ClientstepWorkspace.require(process.exitValue() == 0, "window official coverage failed: " + tail(log));
      String output = Files.readString(log, StandardCharsets.UTF_8);
      ClientstepWorkspace.require(output.contains("CLIENTSTEP_WINDOW=display:" + display.display + ",created:true"),
          "no private-display proof in " + log);
      ClientstepWorkspace.require(output.replace('\\', '/')
          .contains(source("official")),
          "wrong Minecraft class source in " + log);
      String sha = HexDigest.sha256Hex(Files.readAllBytes(trace));
      Files.move(trace, out.resolve(name + ".trace"), StandardCopyOption.REPLACE_EXISTING);
      Files.deleteIfExists(log);
      return sha;
    } finally {
      if (process != null && process.isAlive()) {
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
      }
      display.close();
      if (!"1".equals(System.getenv("CLIENTSTEP_WINDOW_KEEP")))
        w.delete(directory);
    }
  }

  Process launch(ClientstepWindowDisplay display, String side, Path script, Path trace, Path directory,
      String mode) throws IOException {
    return launch(display, side, script, trace, directory, mode, null);
  }

  private Process launch(ClientstepWindowDisplay display, String side, Path script, Path trace, Path directory,
      String mode, String agent) throws IOException {
    String sep = File.pathSeparator;
    boolean mapped = side.equals("mapped");
    StringBuilder game = new StringBuilder(classes.resolve(mapped ? "mapped" : "official").toString());
    for (String library : LIBRARIES)
      game.append(sep).append(w.workspace.resolve("libraries/" + library));
    if (w.twin.isModular()) {
      game.append(sep).append(mapped ? w.workspace.resolve("minecraft/bin") + sep + classes.resolve("resources")
          : w.workspace.resolve("jars/minecraft.jar").toString());
    } else {
      game.append(sep).append(mapped ? preWindow[0] + sep + classes.resolve("resources")
          : preWindow[1].toString());
    }
    Path natives = resources.natives(), alsoft = resources.alsoft(directory);
    resources.install(directory.resolve(".minecraft/resources"));
    String mainClass = mapped ? "net.minecraft.src.ClientstepWindowMain" : "ClientstepWindowMain";
    List<String> command = new ArrayList<>(List.of(w.twin.executable()));
    if (w.twin.isModular()) {
      String asm = ClientstepWorkspace.ASM;
      command.addAll(List.of("--add-exports", asm + "=ALL-UNNAMED", "--add-exports", asm + ".tree=ALL-UNNAMED",
          "--add-opens", "java.base/java.util=ALL-UNNAMED", "--add-opens", "java.base/java.lang=ALL-UNNAMED"));
    }
    command.addAll(List.of("-Xmx1g", "-Dclientstep.window=1",
        "-Dclientstep.window.pace=" + ("0".equals(System.getenv("CLIENTSTEP_WINDOW_PACE")) ? 0 : 1),
        "-Djava.awt.headless=false", "-Duser.home=" + directory,
        "-Djava.library.path=" + natives, "-Dorg.lwjgl.librarypath=" + natives,
        // the resource thread's S3 index request fails at once, as offline, and it installs the local files
        "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9", "-Dhttp.nonProxyHosts=",
        "-Djinput.useDefaultPlugin=false", "-Dnet.java.games.input.useDefaultPlugin=false"));
    if (agent != null) {
      Path dump = w.out.resolve("coverage/window-classes");
      Files.createDirectories(dump);
      command.add("-javaagent:" + w.jacoco("agent") + "=destfile=" + w.out.resolve("coverage/" + agent + ".exec")
          + ",append=false,inclnolocationclasses=" + w.twin.isModular() + ",includes=*"
          + ",excludes=Clientstep*:org.lwjgl.*:net.java.games.*:com.paulscode.*");
      if (w.twin.isModular())
        command.add("-Dclientstep.dump=" + dump);
      else
        ClientstepCoverage.unpackGame(preWindow[1], dump);
    }
    if (w.twin.isModular()) {
      command.addAll(List.of("-cp", classes.resolve("launcher").toString(), "ClientstepLauncher",
          mapped ? "net/minecraft/src/" : "-", game.toString(), mainClass,
          script.toString(), trace.toString(), directory.toString()));
    } else {
      command.addAll(List.of("-cp", game.toString(), mainClass,
          script.toString(), trace.toString(), directory.toString()));
    }
    if (mode != null)
      command.add(mode);
    ProcessBuilder builder = new ProcessBuilder(JvmThroughput.command(command)).directory(directory.toFile())
        .redirectErrorStream(true).redirectOutput(log(trace).toFile());
    Map<String, String> environment = builder.environment();
    environment.clear();
    environment.putAll(display.childEnvironment(directory, alsoft));
    display.guard(environment);
    return GameSlots.start(builder, "window client " + trace.getFileName());
  }

  private static Path log(Path trace) {
    return trace.resolveSibling(trace.getFileName() + ".log");
  }

  private static String tail(Path log) throws IOException {
    List<String> lines = Files.readAllLines(log);
    return log + "\n" + String.join("\n", lines.subList(Math.max(0, lines.size() - 25), lines.size()));
  }

  static String firstDifference(Path left, Path right) throws IOException {
    List<String> a = Files.readAllLines(left), b = Files.readAllLines(right);
    for (int index = 0; index < Math.min(a.size(), b.size()); index++)
      if (!a.get(index).equals(b.get(index)))
        return (index + 1) + ": " + a.get(index) + " | " + b.get(index);
    return Math.min(a.size(), b.size()) + 1 + ": length";
  }
}
