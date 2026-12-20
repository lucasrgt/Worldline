import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Manages a dedicated Beta 1.7.3 or Minecraft 1.2.5 server process (either the untouched official
 * server JAR wrapped in {@code WireLauncher} for seeded randomness, or an external
 * {@code --server <exe>} binary).
 */
final class WireServerHandle implements AutoCloseable {
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  /** The level seed of every wire session; the normalized traces record it in their seed line. */
  static final long SEED = 17320110707L;
  private final Path runDir;
  private final int port;
  private final int stepPort;
  private final List<String> logLines = Collections.synchronizedList(new ArrayList<>());
  private Process process;
  private boolean reportExternalClock;
  private Thread reader;
  private WireMappedArm mappedArm;
  private String seeds;

  private WireServerHandle(Path runDir, int port, int stepPort) {
    this.runDir = runDir;
    this.port = port;
    this.stepPort = stepPort;
  }

  static WireServerHandle startOfficial(Path runDir, Path classesDir, Path serverJar,
      Path fixtureWorld, String game, boolean multi, boolean lockstep, int startupSeconds, TwinJava twin)
      throws Exception {
    return startOfficial(runDir, classesDir, serverJar, fixtureWorld, game, WireSessions.of(multi),
        lockstep, startupSeconds, twin, null);
  }

  /** A non-null arm runs the mapped server classes with the official JAR's resources instead. */
  static WireServerHandle startOfficial(Path runDir, Path classesDir, Path serverJar,
      Path fixtureWorld, String game, String session, boolean lockstep, int startupSeconds,
      TwinJava twin, WireMappedArm arm) throws Exception {
    WireServerHandle handle = new WireServerHandle(runDir, findFreePort(),
        lockstep ? findFreePort() : 0);
    handle.prepareDir(fixtureWorld, game, WireSessions.isMulti(session));
    return launchOfficial(handle, classesDir, serverJar, game, lockstep, startupSeconds, twin,
        arm, new ArrayList<>(WireSessions.seedOptions(session, game)));
  }

  /** Launches a lockstep b1.7.3 official server in an already-prepared run directory. */
  static WireServerHandle startOfficialPrepared(Path runDir, int port, Path classesDir,
      Path serverJar, String wireSeeds, int startupSeconds, TwinJava twin, WireMappedArm arm)
      throws Exception {
    WireServerHandle handle = new WireServerHandle(runDir, port, separatePort(port));
    List<String> extra = new ArrayList<>();
    if (wireSeeds != null && !wireSeeds.isBlank()) extra.add("-Dwire.seeds=" + wireSeeds);
    return launchOfficial(handle, classesDir, serverJar, "b1.7.3", true, startupSeconds,
        twin, arm, extra);
  }

  private static WireServerHandle launchOfficial(WireServerHandle handle, Path classesDir,
      Path serverJar, String game, boolean lockstep, int startupSeconds, TwinJava twin,
      WireMappedArm arm, List<String> extra) throws Exception {
    handle.mappedArm = arm;
    boolean is125 = "1.2.5".equals(game);
    String cp = classesDir.resolve(is125 ? "server125" : "server") + java.io.File.pathSeparator
        + classesDir.resolve("sync") + java.io.File.pathSeparator
        + (arm == null ? serverJar : arm.mapped() + java.io.File.pathSeparator + arm.resources());
    if (arm != null) {
      if (!lockstep) throw new IllegalArgumentException("mapped wire needs lockstep");
      extra.add("-Dwire.mappedServer=true");
      extra.addAll(arm.options());
      if (!arm.options().isEmpty()) startupSeconds = Math.max(startupSeconds, 300);
    }
    String mainClass = is125 ? "OfficialWire125ServerMain" : "OfficialWireServerMain";
    List<String> cmd = launchCmd(twin, classesDir, cp, mainClass, is125, "1.2.5-server", extra);
    if (lockstep) cmd.addAll(List.of("--step-port", Integer.toString(handle.stepPort)));
    handle.launch(JvmThroughput.command(cmd), startupSeconds);
    return handle;
  }

  static List<String> launchCmd(TwinJava twin, Path classesDir, String cp, String mainClass,
      boolean is125, String compatRole, List<String> extraProps) {
    List<String> cmd = new ArrayList<>(List.of(
        twin.executable(), "-Djava.awt.headless=true", "-Xms64m", "-Xmx1g"));
    if (twin.isModular()) {
      cmd.addAll(List.of("--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED",
          "--add-opens", "java.base/java.lang=ALL-UNNAMED"));
      if (is125) cmd.addAll(compat125(compatRole));
      cmd.addAll(extraProps);
      cmd.addAll(List.of("-cp", classesDir.resolve("launcher").toString(),
          "WireLauncher", cp, mainClass));
    } else {
      if (is125) cmd.addAll(List.of("-XX:+UnlockExperimentalVMOptions", "-XX:hashCode=2"));
      cmd.addAll(extraProps);
      cmd.addAll(List.of("-cp", cp, mainClass));
    }
    return cmd;
  }

  static WireServerHandle startExternal(Path runDir, String serverSpec, Path fixtureWorld,
      String game, boolean multi, boolean stepped) throws Exception {
    return startExternal(runDir, serverSpec, fixtureWorld, game, WireSessions.of(multi), stepped);
  }

  /**
   * A stepped candidate also receives the session's server seeds in {@code WORLDLINE_WIRE_SEEDS}
   * (the six {@code wire.seeds} values the official server of that session runs with).
   */
  static WireServerHandle startExternal(Path runDir, String serverSpec, Path fixtureWorld,
      String game, String session, boolean stepped) throws Exception {
    int port = findFreePort();
    int controlPort = stepped ? separatePort(port) : 0;
    WireServerHandle handle = new WireServerHandle(runDir, port, controlPort);
    handle.reportExternalClock = stepped;
    handle.prepareDir(fixtureWorld, game, WireSessions.isMulti(session));
    if (stepped) handle.seeds = WireSessions.serverSeeds(session, game);
    handle.launch(externalCommand(serverSpec, controlPort), candidateStartupSeconds(60));
    return handle;
  }

  /** Launches an external stepped candidate in an already-prepared run directory. */
  static WireServerHandle startExternalPrepared(Path runDir, int port, String serverSpec,
      String wireSeeds) throws Exception {
    int controlPort = separatePort(port);
    WireServerHandle handle = new WireServerHandle(runDir, port, controlPort);
    handle.reportExternalClock = true;
    handle.seeds = wireSeeds;
    handle.launch(externalCommand(serverSpec, controlPort), candidateStartupSeconds(60));
    return handle;
  }

  /**
   * The startup budget of an external candidate: {@code WORLDLINE_CANDIDATE_STARTUP_SECONDS}
   * (60 to 3600), otherwise {@code fallback}. Startup time is not part of any trace; the official
   * server keeps its own budget.
   */
  static int candidateStartupSeconds(int fallback) {
    String raw = System.getenv("WORLDLINE_CANDIDATE_STARTUP_SECONDS");
    if (raw == null || raw.isBlank()) return fallback;
    int seconds = Integer.parseInt(raw.trim());
    if (seconds < 60 || seconds > 3600)
      throw new IllegalArgumentException("WORLDLINE_CANDIDATE_STARTUP_SECONDS must be between 60 and 3600");
    return seconds;
  }

  int port() {
    return port;
  }

  int stepPort() {
    return stepPort;
  }

  private void prepareDir(Path fixtureWorld, String game, boolean multi) throws IOException {
    Files.createDirectories(runDir);
    copyTree(fixtureWorld, runDir.resolve("world"));
    StringBuilder props = new StringBuilder();
    props.append("level-name=world\n")
        .append("level-seed=").append(SEED).append('\n')
        .append("server-ip=127.0.0.1\n")
        .append("server-port=").append(port).append('\n')
        .append("online-mode=false\n")
        .append("view-distance=3\n")
        .append("allow-nether=true\n")
        .append("spawn-monsters=false\n")
        .append("spawn-animals=true\n")
        .append("pvp=true\n")
        .append("allow-flight=false\n")
        .append("max-players=20\n")
        .append("white-list=false\n");
    if ("1.2.5".equals(game)) {
      props.append("level-type=DEFAULT\n")
          .append("gamemode=0\n")
          .append("difficulty=1\n")
          .append("spawn-npcs=true\n")
          .append("generate-structures=false\n")
          .append("motd=Worldline 1.2.5 Wire Oracle\n");
    }
    Files.writeString(runDir.resolve("server.properties"), props.toString(),
        StandardCharsets.UTF_8);
    String ops = multi ? "WirePlayer1\nWirePlayer2\n" : "WirePlayer\n";
    Files.writeString(runDir.resolve("ops.txt"), ops, StandardCharsets.UTF_8);
  }

  private void launch(List<String> cmd, int startupSeconds) throws Exception {
    ProcessBuilder pb = new ProcessBuilder(cmd)
        .directory(runDir.toFile())
        .redirectErrorStream(true);
    pb.environment().remove("DISPLAY");
    pb.environment().remove("WAYLAND_DISPLAY");
    pb.environment().remove("XAUTHORITY");
    if (seeds != null) pb.environment().put("WORLDLINE_WIRE_SEEDS", seeds);
    process = GameSlots.start(pb, "wire server");
    reader = new Thread(this::pumpLog, "wire-server-log");
    reader.setDaemon(true);
    reader.start();
    try {
      awaitMarker("Done (", startupSeconds);
    } catch (Exception startup) {
      process.destroyForcibly();
      if (!process.waitFor(5, TimeUnit.SECONDS))
        startup.addSuppressed(new IOException("failed to reap incomplete server startup in " + runDir));
      throw startup;
    }
  }

  private void pumpLog() {
    try (BufferedReader br = new BufferedReader(
        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      String line;
      while ((line = br.readLine()) != null) {
        logLines.add(line);
        if (mappedArm != null && mappedArm.observation() != null && line.startsWith("SENSITIVITY_"))
          Files.writeString(mappedArm.observation().resolve("agent.log"), line + "\n",
              java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
      }
    } catch (IOException ignored) {
    }
  }

  private void awaitMarker(String marker, int timeoutSeconds) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
    while (System.nanoTime() < deadline) {
      synchronized (logLines) {
        for (String line : logLines) {
          if (line.contains(marker)) {
            return;
          }
        }
      }
      if (!process.isAlive()) {
        throw new IllegalStateException(
            "server exited early (" + process.exitValue() + ")\n" + tail());
      }
      BoundedSleep.millis(25);
    }
    throw new IllegalStateException("server did not print '" + marker + "' in "
        + timeoutSeconds + "s\n" + tail());
  }

  /** A saved world is eligible for handoff only after a successful server shutdown. */
  void finishSave(Path log) throws Exception {
    try {
      requestStop();
      if (!process.waitFor(90, TimeUnit.SECONDS)) throw new IOException("server timed out saving " + runDir);
      reader.join(5_000);
      if (process.exitValue() != 0) throw new IOException("server exit " + process.exitValue() + " in " + runDir);
    } finally {
      synchronized (logLines) {
        Files.writeString(log, logLines.isEmpty() ? "" : String.join("\n", logLines) + "\n", StandardCharsets.UTF_8);
      }
    }
  }

  void closeConsole() throws IOException {
    process.getOutputStream().close();
  }

  private void requestStop() throws IOException {
    if (process.isAlive() && stepPort == 0) {
      Writer w = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8);
      w.write("stop\n");
      w.flush();
    }
  }

  void stopCleanly() {
    if (process == null || !process.isAlive()) return;
    try {
      requestStop();
      process.waitFor(20, TimeUnit.SECONDS);
    } catch (Exception ignored) {
    } finally {
      if (process.isAlive()) process.destroyForcibly();
    }
  }

  String tail() {
    synchronized (logLines) {
      int start = Math.max(0, logLines.size() - 25);
      return String.join("\n", logLines.subList(start, logLines.size()));
    }
  }

  @Override
  public void close() {
    stopCleanly();
    if (reportExternalClock) System.out.println("stepped server console:\n" + tail());
  }

  static int findFreePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
      return socket.getLocalPort();
    }
  }

  private static int separatePort(int gamePort) throws IOException {
    int fresh = findFreePort();
    while (fresh == gamePort) fresh = findFreePort();
    return fresh;
  }

  static List<String> externalCommand(String spec, int controlPort) {
    List<String> command = new ArrayList<>(WireExternalCommand.server(spec));
    if (controlPort > 0) command.addAll(List.of("--step-port", Integer.toString(controlPort)));
    return command;
  }

  static void copyTree(Path source, Path target) throws IOException {
    try (var walk = Files.walk(source)) {
      for (Path p : walk.toList()) {
        if ("session.lock".equals(p.getFileName().toString())) continue;
        Path dest = target.resolve(source.relativize(p));
        if (Files.isDirectory(p)) Files.createDirectories(dest);
        else {
          Files.createDirectories(dest.getParent());
          Files.copy(p, dest);
        }
      }
    }
  }

  /**
   * JVM options of every 1.2.5 wire process. World.scheduledTickSet is the game's HashSet of
   * NextTickListEntry; its bins turn into trees, where equal hashes are ordered by
   * System.identityHashCode. -XX:hashCode=2, a HotSpot mode the real server could run with, makes
   * every identity hash 1, as in the 1.2.5 server lockstep and saves oracles.
   */
  static List<String> compat125(String role) {
    return List.of("-XX:+UnlockExperimentalVMOptions", "-XX:hashCode=2", "-Dwire.compat=" + role);
  }
}
