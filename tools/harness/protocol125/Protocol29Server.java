import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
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
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Manages a single untouched official Minecraft 1.2.5 dedicated-server JVM (with optional Forge
 * loader archive and first-party probe JAR overlay) in an isolated temp directory on an ephemeral
 * loopback port. Never runs more than one server process at once.
 */
final class Protocol29Server implements AutoCloseable {
  static final String SEED = "125290040";
  static final String MOTD = "Worldline Protocol 29 Smoke";
  static final int MAX_PLAYERS = 8;
  private static volatile Path defaultForgeZip;
  private static volatile Path defaultProbeModJar;

  private final Path runDir;
  private final int port;
  private final List<String> logLines = Collections.synchronizedList(new ArrayList<String>());
  private Process process;
  private Writer console;

  private Protocol29Server(Path runDir, int port) {
    this.runDir = runDir;
    this.port = port;
  }

  static final class Config {
    String levelType = "FLAT";
    int gameMode = 0;
    boolean spawnAnimals = false;
    boolean spawnMonsters = false;
    boolean spawnNpcs = false;
    boolean generateStructures = false;
    boolean allowNether = false;
    boolean allowFlight = true;
    int maxPlayers = MAX_PLAYERS;
    int difficulty = 1;
    boolean whiteList = false;
    boolean preSeedThunderFlat = false;
    String[] ops = new String[0];
    Path forgeZip = defaultForgeZip;
    Path probeModJar = defaultProbeModJar;
  }

  static void configureForge(Path root) throws IOException {
    defaultForgeZip = resolveDescriptorArchive(root,
        "artifacts/loaders/forge-3.3.8.152-server-1.2.5.properties");
    defaultProbeModJar = resolveDescriptorArchive(root,
        "artifacts/mods/worldline-probe-forge-125.properties");
    Protocol29CodecWorld.forge4096BlockChange = true;
  }

  static List<Path> activeExtraClassFiles() {
    List<Path> out = new ArrayList<Path>();
    if (defaultForgeZip != null) {
      out.add(defaultForgeZip);
    }
    if (defaultProbeModJar != null) {
      out.add(defaultProbeModJar);
    }
    return out;
  }

  private static Path resolveDescriptorArchive(Path root, String descriptorRel)
      throws IOException {
    Properties props = new Properties();
    try (InputStream in = Files.newInputStream(root.resolve(descriptorRel))) {
      props.load(in);
    }
    String expectedSha = props.getProperty("expected.sha256", "").trim();
    Path bucket = root.resolve("local/mods").resolve(expectedSha);
    if (!Files.isDirectory(bucket)) {
      throw new IllegalStateException("missing artifact cache dir: " + bucket);
    }
    List<Path> files;
    try (Stream<Path> stream = Files.list(bucket)) {
      files = stream.filter(Files::isRegularFile)
          .filter(p -> p.toString().endsWith(".zip") || p.toString().endsWith(".jar"))
          .sorted().collect(Collectors.toList());
    }
    if (files.size() != 1) {
      throw new IllegalStateException("expected 1 archive in " + bucket + ", found " + files.size());
    }
    Path archive = files.get(0);
    String actualSha = Protocol29Digest.sha256File(archive);
    if (!expectedSha.equals(actualSha)) {
      throw new IllegalStateException("SHA-256 mismatch for " + archive + ": " + actualSha);
    }
    return archive;
  }

  static Protocol29Server start(Path baseWorkDir, String tag, Path serverJar, String levelType,
      int gameMode, String[] ops) throws Exception {
    return start(baseWorkDir, tag, serverJar, levelType, gameMode, false, ops);
  }

  static Protocol29Server start(Path baseWorkDir, String tag, Path serverJar, String levelType,
      int gameMode, boolean spawnAnimals, String[] ops) throws Exception {
    Config cfg = new Config();
    cfg.levelType = levelType;
    cfg.gameMode = gameMode;
    cfg.spawnAnimals = spawnAnimals;
    cfg.ops = ops;
    return start(baseWorkDir, tag, serverJar, cfg);
  }

  static Protocol29Server start(Path baseWorkDir, String tag, Path serverJar, Config cfg)
      throws Exception {
    int port = findFreePort();
    Path runDir = Files.createTempDirectory(baseWorkDir, "srv-" + tag + "-");
    Protocol29Server srv = new Protocol29Server(runDir, port);
    srv.writeConfig(cfg);
    if (cfg.preSeedThunderFlat) {
      Protocol29WireExtra.writeThunderFlatLevelDat(runDir);
    }
    if (cfg.probeModJar != null) {
      Path modsDir = runDir.resolve("mods");
      Files.createDirectories(modsDir);
      Files.copy(cfg.probeModJar, modsDir.resolve(cfg.probeModJar.getFileName()));
    }
    srv.launch(serverJar, cfg, tag);
    return srv;
  }

  int port() {
    return port;
  }

  void command(String line) throws IOException {
    synchronized (this) {
      console.write(line);
      console.write('\n');
      console.flush();
    }
  }

  int logCount() {
    synchronized (logLines) {
      return logLines.size();
    }
  }

  String awaitLogSince(int fromIndex, String needle, int timeoutSeconds) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
    while (System.nanoTime() < deadline) {
      synchronized (logLines) {
        for (int i = fromIndex; i < logLines.size(); i++) {
          String line = logLines.get(i);
          if (line.contains(needle)) {
            return line;
          }
        }
      }
      if (!process.isAlive()) {
        throw new IllegalStateException(
            "official 1.2.5 server exited early (" + process.exitValue() + ")\n" + tail());
      }
      BoundedSleep.millis(15L);
    }
    throw new IllegalStateException(
        "server log did not emit '" + needle + "' in " + timeoutSeconds + "s\n" + tail());
  }

  String tail() {
    synchronized (logLines) {
      int start = Math.max(0, logLines.size() - 30);
      StringBuilder sb = new StringBuilder();
      for (int i = start; i < logLines.size(); i++) {
        sb.append(logLines.get(i)).append('\n');
      }
      return sb.toString();
    }
  }

  private void writeConfig(Config cfg) throws IOException {
    StringBuilder props = new StringBuilder();
    props.append("level-name=world\n")
        .append("level-seed=").append(SEED).append('\n')
        .append("level-type=").append(cfg.levelType).append('\n')
        .append("server-ip=127.0.0.1\n")
        .append("server-port=").append(port).append('\n')
        .append("online-mode=false\n")
        .append("view-distance=3\n")
        .append("allow-nether=").append(cfg.allowNether).append('\n')
        .append("spawn-monsters=").append(cfg.spawnMonsters).append('\n')
        .append("spawn-animals=").append(cfg.spawnAnimals).append('\n')
        .append("spawn-npcs=").append(cfg.spawnNpcs).append('\n')
        .append("generate-structures=").append(cfg.generateStructures).append('\n')
        .append("pvp=true\n")
        .append("allow-flight=").append(cfg.allowFlight).append('\n')
        .append("gamemode=").append(cfg.gameMode).append('\n')
        .append("difficulty=").append(cfg.difficulty).append('\n')
        .append("max-players=").append(cfg.maxPlayers).append('\n')
        .append("white-list=").append(cfg.whiteList).append('\n')
        .append("motd=").append(MOTD).append('\n');
    Files.write(runDir.resolve("server.properties"),
        props.toString().getBytes(StandardCharsets.UTF_8));
    StringBuilder opBuf = new StringBuilder();
    for (String op : cfg.ops) {
      opBuf.append(op).append('\n');
    }
    Files.write(runDir.resolve("ops.txt"), opBuf.toString().getBytes(StandardCharsets.UTF_8));
  }

  private void launch(Path serverJar, Config cfg, String tag) throws Exception {
    List<String> cmd = new ArrayList<String>();
    cmd.add(Protocol29Digest.twinExecutable());
    cmd.add("-Djava.awt.headless=true");
    cmd.add("-XX:+UnlockExperimentalVMOptions");
    cmd.add("-XX:hashCode=2");
    cmd.add("-Xms64m");
    cmd.add("-Xmx1g");
    String jacoco = Protocol29Coverage.agentArg();
    if (jacoco != null) {
      cmd.add(jacoco);
    }
    if (cfg.forgeZip != null) {
      cmd.add("-cp");
      cmd.add(cfg.forgeZip.toString() + File.pathSeparator + serverJar.toString());
      cmd.add("net.minecraft.server.MinecraftServer");
    } else {
      cmd.add("-jar");
      cmd.add(serverJar.toString());
    }
    cmd.add("nogui");
    ProcessBuilder pb = new ProcessBuilder(Protocol29Digest.jvmCommand(cmd))
        .directory(runDir.toFile())
        .redirectErrorStream(true);
    pb.environment().remove("DISPLAY");
    pb.environment().remove("WAYLAND_DISPLAY");
    pb.environment().remove("XAUTHORITY");
    process = Protocol29Digest.startGameSlot(pb, "protocol125 " + tag);
    console = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8);
    Thread pump = new Thread(this::pumpOutput, "p29-server-log");
    pump.setDaemon(true);
    pump.start();
    if (cfg.probeModJar != null) {
      awaitLogSince(0, "WORLDLINE_FORGE_PROTO_PROBE_LOADED", 60);
    }
    awaitLogSince(0, "Done (", cfg.forgeZip != null ? 90 : 60);
  }

  private void pumpOutput() {
    try (BufferedReader br = new BufferedReader(
        new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      String line;
      while ((line = br.readLine()) != null) {
        logLines.add(line);
      }
    } catch (IOException ignored) {
    }
  }

  @Override
  public void close() {
    if (process != null) {
      try {
        if (process.isAlive()) {
          command("stop");
          process.waitFor(20, TimeUnit.SECONDS);
        }
      } catch (Exception ignored) {
      } finally {
        if (process.isAlive()) {
          process.destroyForcibly();
          try {
            process.waitFor(5, TimeUnit.SECONDS);
          } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
          }
        }
      }
    }
    try {
      Protocol29Digest.deleteTree(runDir);
    } catch (IOException ignored) {
    }
  }

  private static int findFreePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
      return socket.getLocalPort();
    }
  }
}
