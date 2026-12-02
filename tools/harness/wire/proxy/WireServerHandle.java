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
  private final Path runDir;
  private final int port;
  private final int stepPort;
  private final List<String> logLines = Collections.synchronizedList(new ArrayList<>());
  private Process process;
  private WireMappedArm mappedArm;
  private Thread reader;

  private WireServerHandle(Path runDir, int port, int stepPort) {
    this.runDir = runDir;
    this.port = port;
    this.stepPort = stepPort;
  }

  static WireServerHandle startGame(Path runDir, Path classesDir, Path serverJar,
      Path fixtureWorld, String game, boolean multi, boolean lockstep, WireMappedArm arm) throws Exception {
    return startGame(runDir, classesDir, serverJar, fixtureWorld, game, multi, lockstep, arm, 60);
  }

  static WireServerHandle startGame(Path runDir, Path classesDir, Path serverJar,
      Path fixtureWorld, String game, boolean multi, boolean lockstep, WireMappedArm arm,
      int startupSeconds) throws Exception {
    int port = findFreePort();
    int stepPort = lockstep ? findFreePort() : 0;
    WireServerHandle handle = new WireServerHandle(runDir, port, stepPort);
    handle.mappedArm = arm;
    handle.prepareDir(fixtureWorld, game, multi);
    boolean is125 = "1.2.5".equals(game);
    String serverClasses = is125 ? "server125" : "server";
    String mainClass = is125 ? "OfficialWire125ServerMain" : "OfficialWireServerMain";
    String cp = classesDir.resolve(serverClasses) + java.io.File.pathSeparator
        + classesDir.resolve("sync") + java.io.File.pathSeparator
        + (arm == null ? serverJar : arm.mapped() + java.io.File.pathSeparator + arm.resources());
    List<String> cmd = new ArrayList<>(List.of(
        javaBin(),
        "-Djava.awt.headless=true",
        "-Xms64m", "-Xmx1g",
        "--add-exports", ASM + "=ALL-UNNAMED",
        "--add-exports", ASM + ".tree=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED"));
    if (arm != null) {
      if (is125 || !lockstep) throw new IllegalArgumentException("mapped wire needs Beta lockstep");
      cmd.add("-Dwire.mappedServer=true");
      cmd.addAll(arm.options());
    }
    if (is125) {
      cmd.addAll(WireServerHandle.compat125("1.2.5-server"));
    }
    cmd.addAll(List.of("-cp", classesDir.resolve("launcher").toString(),
        "WireLauncher", cp, mainClass));
    if (lockstep) {
      cmd.add("--step-port");
      cmd.add(Integer.toString(stepPort));
    }
    handle.launch(JvmThroughput.command(cmd), startupSeconds);
    return handle;
  }

  static WireServerHandle startExternal(Path runDir, String serverSpec, Path fixtureWorld,
      String game, boolean multi) throws Exception {
    return startExternal(runDir, serverSpec, fixtureWorld, game, multi, false);
  }

  static WireServerHandle startExternal(Path runDir, String serverSpec, Path fixtureWorld,
      String game, boolean multi, boolean stepped) throws Exception {
    int port = findFreePort();
    int stepPort = stepped ? findFreePort() : 0;
    WireServerHandle handle = new WireServerHandle(runDir, port, stepPort);
    handle.prepareDir(fixtureWorld, game, multi);
    List<String> cmd = new ArrayList<>(WireExternalCommand.server(serverSpec));
    if (stepped) cmd.addAll(List.of("--step-port", Integer.toString(stepPort)));
    handle.launch(cmd, 60);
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
        .append("level-seed=17320110707\n")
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
        if (mappedArm != null && line.startsWith("SENSITIVITY_"))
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
        Files.write(log, logLines, StandardCharsets.UTF_8);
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
  }

  private static int findFreePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
      return socket.getLocalPort();
    }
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

  /** Generates the fixture world once per game and mode under {@code outDir}. */
  static Path ensureFixtureWorld(Path outDir, Path classesDir, Path serverJar, String game,
      boolean multi) throws Exception {
    return ensureFixtureWorld(outDir, classesDir, serverJar, game, multi, false);
  }

  static Path ensureFixtureWorld(Path outDir, Path classesDir, Path serverJar, String game,
      boolean multi, boolean furnace) throws Exception {
    String name = furnace ? "fixture-furnace" : "b1.7.3".equals(game) && !multi ? "fixture"
        : "fixture-" + game + (multi ? "-multi" : "");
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
    List<String> cmd = new ArrayList<>(List.of(
        javaBin(), "-Xms64m", "-Xmx1g", "-Djava.awt.headless=true",
        "--add-exports", ASM + "=ALL-UNNAMED",
        "--add-exports", ASM + ".tree=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED"));
    if (is125) {
      cmd.addAll(compat125("1.2.5-server"));
    }
    cmd.addAll(List.of(
        "-cp", classesDir.resolve("launcher").toString(),
        "WireLauncher", cp, fixtureMain, fixtureDir.toString()));
    if (furnace) cmd.add("--furnace");
    if (multi) {
      cmd.add("--multi");
    }
    ProcessBuilder pb = new ProcessBuilder(JvmThroughput.command(cmd)).directory(fixtureDir.toFile()).inheritIO();
    pb.environment().remove("DISPLAY");
    pb.environment().remove("WAYLAND_DISPLAY");
    pb.environment().remove("XAUTHORITY");
    Process p = GameSlots.start(pb, "wire fixture");
    if (!p.waitFor(120, TimeUnit.SECONDS) || p.exitValue() != 0) {
      throw new IllegalStateException("fixture world generation failed for " + name);
    }
    return world;
  }

  static String javaBin() {
    return Path.of(System.getProperty("java.home"), "bin", "java").toString();
  }
}
