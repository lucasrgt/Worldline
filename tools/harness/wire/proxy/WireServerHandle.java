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

  private WireServerHandle(Path runDir, int port, int stepPort) {
    this.runDir = runDir;
    this.port = port;
    this.stepPort = stepPort;
  }

  static WireServerHandle startOfficial(Path runDir, Path classesDir, Path serverJar,
      Path fixtureWorld, String game, boolean multi, boolean lockstep, TwinJava twin)
      throws Exception {
    return startOfficial(runDir, classesDir, serverJar, fixtureWorld, game, multi, lockstep, 60, twin);
  }

  static WireServerHandle startOfficial(Path runDir, Path classesDir, Path serverJar,
      Path fixtureWorld, String game, boolean multi, boolean lockstep, int startupSeconds, TwinJava twin)
      throws Exception {
    int port = findFreePort();
    int stepPort = lockstep ? findFreePort() : 0;
    WireServerHandle handle = new WireServerHandle(runDir, port, stepPort);
    handle.prepareDir(fixtureWorld, game, multi);
    boolean is125 = "1.2.5".equals(game);
    String serverClasses = is125 ? "server125" : "server";
    String mainClass = is125 ? "OfficialWire125ServerMain" : "OfficialWireServerMain";
    String cp = classesDir.resolve(serverClasses) + java.io.File.pathSeparator
        + classesDir.resolve("sync") + java.io.File.pathSeparator + serverJar;
    List<String> cmd = launchCmd(twin, classesDir, cp, mainClass, is125, "1.2.5-server", List.of());
    if (lockstep) {
      cmd.add("--step-port");
      cmd.add(Integer.toString(stepPort));
    }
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
    int port = findFreePort();
    int controlPort = stepped ? separatePort(port) : 0;
    WireServerHandle handle = new WireServerHandle(runDir, port, controlPort);
    handle.reportExternalClock = stepped;
    handle.prepareDir(fixtureWorld, game, multi);
    handle.launch(externalCommand(serverSpec, controlPort), 60);
    return handle;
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
    process = GameSlots.start(pb, "wire server");
    Thread reader = new Thread(this::pumpLog, "wire-server-log");
    reader.setDaemon(true);
    reader.start();
    try {
      awaitMarker("Done (", startupSeconds);
    } catch (Exception failure) {
      process.destroyForcibly();
      process.waitFor(20, TimeUnit.SECONDS);
      throw failure;
    }
  }

  private void pumpLog() {
    try (BufferedReader br = new BufferedReader(
        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      String line;
      while ((line = br.readLine()) != null) {
        logLines.add(line);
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

  void stopCleanly() {
    if (process == null) {
      return;
    }
    try {
      if (process.isAlive()) {
        if (stepPort == 0) {
          Writer w = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8);
          w.write("stop\n");
          w.flush();
        }
        process.waitFor(20, TimeUnit.SECONDS);
      }
    } catch (Exception ignored) {
    } finally {
      if (process.isAlive()) {
        process.destroyForcibly();
      }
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

  private static int findFreePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
      return socket.getLocalPort();
    }
  }

  private static int separatePort(int gamePort) throws IOException {
    int fresh;
    do { fresh = findFreePort(); } while (fresh == gamePort);
    return fresh;
  }

  static List<String> externalCommand(String spec, int controlPort) {
    List<String> command = new ArrayList<>(parseCommand(spec));
    if (controlPort > 0) command.addAll(List.of("--step-port", Integer.toString(controlPort)));
    return command;
  }

  private static List<String> parseCommand(String spec) {
    Path asPath = Path.of(spec);
    if (Files.isRegularFile(asPath)) {
      return List.of(asPath.toAbsolutePath().normalize().toString());
    }
    List<String> parts = new ArrayList<>();
    for (String token : spec.trim().split("\\s+")) {
      if (!token.isEmpty()) {
        parts.add(token);
      }
    }
    if (parts.isEmpty()) {
      throw new IllegalArgumentException("empty server command");
    }
    Path exe = Path.of(parts.get(0));
    if (Files.isRegularFile(exe)) {
      parts.set(0, exe.toAbsolutePath().normalize().toString());
    }
    return parts;
  }

  static void copyTree(Path source, Path target) throws IOException {
    try (var walk = Files.walk(source)) {
      for (Path p : walk.toList()) {
        Path dest = target.resolve(source.relativize(p));
        if (Files.isDirectory(p)) {
          Files.createDirectories(dest);
        } else {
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

  static Path[] prepareJars(Path root, Path outDir, Path classesDir, Path serverJar,
      Path clientJar, String game, TwinJava twin) throws Exception {
    if (twin.isModular()) {
      return new Path[] {serverJar, clientJar};
    }
    boolean is125 = "1.2.5".equals(game);
    Path preDir = outDir.resolve("prerewritten").resolve(game);
    Path preSrv = TwinJava.runPreRewrite(root, classesDir.resolve("launcher"),
        is125 ? List.of("-Dwire.compat=1.2.5-server") : List.of(),
        "WireRewriter", "all", serverJar, preDir.resolve("server.jar"));
    Path preCli = TwinJava.runPreRewrite(root, classesDir.resolve("launcher"),
        is125 ? List.of("-Dwire.compat=1.2.5-client") : List.of(),
        "WireRewriter", "client", clientJar, preDir.resolve("client.jar"));
    return new Path[] {preSrv, preCli};
  }

  /** Generates the fixture world once per game and mode under {@code outDir}. */
  static Path ensureFixtureWorld(Path outDir, Path classesDir, Path serverJar, String game,
      boolean multi, TwinJava twin) throws Exception {
    String base = "b1.7.3".equals(game) && !multi ? "fixture"
        : "fixture-" + game + (multi ? "-multi" : "");
    String name = twin.isCustom() ? base + "-jdk" + twin.major() : base;
    Path fixtureDir = outDir.resolve(name);
    Path world = fixtureDir.resolve("world");
    if (Files.isRegularFile(world.resolve("level.dat"))) {
      return world;
    }
    WireEvidence.deleteTree(fixtureDir);
    Files.createDirectories(fixtureDir);
    boolean is125 = "1.2.5".equals(game);
    String serverClasses = is125 ? "server125" : "server";
    String fixtureMain = is125 ? "OfficialWire125Fixture" : "OfficialWireFixture";
    String cp = classesDir.resolve(serverClasses) + java.io.File.pathSeparator + serverJar;
    List<String> cmd = launchCmd(twin, classesDir, cp, fixtureMain, is125, "1.2.5-server", List.of());
    cmd.add(fixtureDir.toString());
    if (multi) {
      cmd.add("--multi");
    }
    ProcessBuilder pb = new ProcessBuilder(JvmThroughput.command(cmd)).directory(fixtureDir.toFile()).inheritIO();
    TwinJava.stripDisplay(pb);
    Process p = GameSlots.start(pb, "wire fixture");
    if (!p.waitFor(120, TimeUnit.SECONDS) || p.exitValue() != 0) {
      throw new IllegalStateException("fixture world generation failed for " + name);
    }
    return world;
  }
}
