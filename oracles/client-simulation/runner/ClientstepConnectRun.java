import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * One connect-mode run: the official dedicated server (ClientstepServer inside WireLauncher, in
 * {@code RUN_DIR/server}) is started with the script's level seed and Random seeds, then the client
 * twin joins it on loopback. The pair is two game processes and pairs run one at a time. Both twins
 * play against the same official server JAR: the subject is the client, the server is the oracle.
 * With {@code fixture wire} the server runs the wire oracle's fixture world (OfficialWireFixture,
 * built once with the wire's own seeds) with the wire's server.properties and op, so a script can
 * replay the start of a wire session with the client lockstep's client.
 */
final class ClientstepConnectRun {
  /** Starts the client twin once the server listens: its extra system properties and arguments. */
  interface Client {
    Process start(List<String> properties, List<String> arguments) throws IOException;
  }

  private final ClientstepWorkspace w;
  private final Path classes;

  ClientstepConnectRun(ClientstepWorkspace workspace, Path classes) {
    w = workspace;
    this.classes = classes;
  }

  static boolean connect(Path script) throws IOException {
    return header(script).getOrDefault("world", "").equals("connect");
  }

  /** Runs the server and the client to completion; the returned client process has exited. */
  Process run(String twin, Path script, Path directory, Client client) throws Exception {
    return run(twin, script, directory, client, null);
  }

  Process run(String twin, Path script, Path directory, Client client, Path candidate) throws Exception {
    Map<String, String> header = header(script);
    Path dir = directory.resolve("server");
    Files.createDirectories(dir);
    int port = freePort(), step = freePort();
    boolean mc125 = w.game.is125();
    boolean wire = header.getOrDefault("fixture", "").equals("wire");
    boolean nether = wire || header.getOrDefault("nether", "").equals("true");
    boolean monsters = header.getOrDefault("monsters", "").equals("true");
    if (wire)
      copy(wireFixture(), dir.resolve("world"));
    String props = "level-name=world\nlevel-seed=" + header.get("seed")
        + "\nserver-ip=127.0.0.1\nserver-port=" + port + "\nonline-mode=false\nview-distance=3\n"
        + "allow-nether=" + nether + "\nspawn-monsters=" + monsters + "\nspawn-animals=true\npvp=true\n"
        + "allow-flight=false\nmax-players=20\nwhite-list=false\n";
    if (mc125)
      props += "spawn-npcs=true\ngenerate-structures=false\ngamemode="
          + header.getOrDefault("gamemode", "0") + "\ndifficulty=" + header.get("difficulty")
          + "\nlevel-type=DEFAULT\n";
    Files.writeString(dir.resolve("server.properties"), props, StandardCharsets.UTF_8);
    Files.writeString(dir.resolve("ops.txt"), wire ? "WirePlayer\n" : "", StandardCharsets.UTF_8);
    String sep = File.pathSeparator, asm = ClientstepWorkspace.ASM;
    String mainClass = mc125 ? "ClientstepServer125" : "ClientstepServer";
    Path peerJar = mc125 ? w.officialJar() : w.workspace.resolve("jars/minecraft.jar");
    String seeds = String.join(",", header.get("seed"), header.get("rand-seed"), header.get("dist-seed"),
        header.get("math-seed"), header.get("entity-seed"), header.get("container-seed"));
    List<String> command;
    String peer;
    if (w.twin.isModular()) {
      command = new ArrayList<>(List.of(w.twin.executable(), "-Xmx1g",
          "-Djava.awt.headless=true", "--add-exports", asm + "=ALL-UNNAMED",
          "--add-exports", asm + ".tree=ALL-UNNAMED",
          "--add-opens", "java.base/java.lang=ALL-UNNAMED"));
      command.addAll(w.game.jvmOptions());
      if (mc125)
        command.add("-Dwire.compat=1.2.5-server");
      command.addAll(List.of("-Dwire.seeds=" + seeds, "-cp", classes.resolve("wire-launcher").toString(),
          "WireLauncher", classes.resolve("server") + sep + classes.resolve("wire-sync") + sep + w.serverJar(),
          mainClass, script.toString(), Integer.toString(step)));
      peer = classes.resolve("wire-launcher") + "|" + classes.resolve("wire-client") + sep
          + classes.resolve("wire-sync") + sep + classes.resolve("wire-headless") + sep + peerJar;
    } else {
      Path preSrv = preWireServer(mc125);
      Path preCli = preWireClient(mc125, peerJar);
      command = new ArrayList<>(List.of(w.twin.executable(), "-Xmx1g", "-Djava.awt.headless=true"));
      command.addAll(w.game.jvmOptions());
      command.addAll(List.of("-Dwire.seeds=" + seeds, "-cp",
          classes.resolve("server") + sep + classes.resolve("wire-sync") + sep + preSrv,
          mainClass, script.toString(), Integer.toString(step)));
      peer = "-|" + classes.resolve("wire-client") + sep + classes.resolve("wire-sync") + sep
          + classes.resolve("wire-headless") + sep + preCli;
    }
    Path log = dir.resolve("server.log");
    List<String> launch = candidate == null ? JvmThroughput.command(command)
        : List.of(candidate.toString(), "--step-port", Integer.toString(step),
            "--connect-script", script.toAbsolutePath().toString());
    ProcessBuilder builder = new ProcessBuilder(launch).directory(dir.toFile())
        .redirectErrorStream(true).redirectOutput(log.toFile());
    TwinJava.stripDisplay(builder);
    // the server and the client run together: one two-slot reservation that both draw on
    GameSlots.Reservation slots = GameSlots.reserve(2, "connect " + twin + " " + directory.getFileName());
    Process server;
    try {
      server = GameSlots.start(builder, "connect server");
    } catch (IOException | RuntimeException error) {
      slots.close();
      throw error;
    }
    try {
      awaitListening(server, log, candidate == null ? 180 : startupSeconds());
      List<String> clientProps = new ArrayList<>(List.of(
          "-Dclientstep.connect=" + names(twin), "-Dclientstep.peer=" + peer));
      if (mc125)
        clientProps.add("-Dwire.compat=1.2.5-client");
      Process process = client.start(clientProps, List.of(Integer.toString(port), Integer.toString(step)));
      if (!process.waitFor(3600, TimeUnit.SECONDS)) {
        process.destroyForcibly();
        throw new IllegalStateException("connect client timed out (" + twin + ")");
      }
      if (process.exitValue() == 0) // the client's QUIT stops the server
        ClientstepWorkspace.require(server.waitFor(120, TimeUnit.SECONDS) && server.exitValue() == 0,
            "the server did not stop cleanly: " + tail(log));
      return process;
    } finally {
      if (server.isAlive())
        server.destroyForcibly();
      slots.close();
    }
  }

  private Path preWireServer(boolean mc125) throws Exception {
    List<String> props = mc125 ? List.of("-Dwire.compat=1.2.5-server") : List.of();
    synchronized (ClientstepConnectRun.class) {
      return TwinJava.runPreRewrite(w.root, classes.resolve("wire-launcher"), props,
          "WireRewriter", "all", w.serverJar(), classes.resolve("pre-wire-server.jar"));
    }
  }

  private Path preWireClient(boolean mc125, Path peerJar) throws Exception {
    List<String> props = mc125 ? List.of("-Dwire.compat=1.2.5-client") : List.of();
    synchronized (ClientstepConnectRun.class) {
      return TwinJava.runPreRewrite(w.root, classes.resolve("wire-launcher"), props,
          "WireRewriter", "client", peerJar, classes.resolve("pre-wire-client.jar"));
    }
  }

  /** The wire oracle's single-client fixture world, built on first use (one game process). */
  private Path wireFixture() throws Exception {
    synchronized (ClientstepConnectRun.class) { // one case builds it, the others wait
      return builtWireFixture();
    }
  }

  private Path builtWireFixture() throws Exception {
    boolean mc125 = w.game.is125();
    String name = w.twin.isCustom() ? "fixture-wire-jdk" + w.twin.major() : "fixture-wire";
    Path fixture = w.out.resolve(name), world = fixture.resolve("world");
    if (Files.isRegularFile(world.resolve("level.dat")))
      return world;
    if (Files.exists(fixture))
      w.delete(fixture);
    Files.createDirectories(fixture);
    String asm = ClientstepWorkspace.ASM;
    String fixMain = mc125 ? "OfficialWire125Fixture" : "OfficialWireFixture";
    List<String> cmd;
    if (w.twin.isModular()) {
      cmd = new ArrayList<>(List.of(w.twin.executable(), "-Xmx1g", "-Djava.awt.headless=true",
          "--add-exports", asm + "=ALL-UNNAMED", "--add-exports", asm + ".tree=ALL-UNNAMED",
          "--add-opens", "java.base/java.lang=ALL-UNNAMED"));
      cmd.addAll(w.game.jvmOptions());
      if (mc125)
        cmd.add("-Dwire.compat=1.2.5-server");
      cmd.addAll(List.of("-cp", classes.resolve("wire-launcher").toString(), "WireLauncher",
          classes.resolve("server") + File.pathSeparator + classes.resolve("wire-sync") + File.pathSeparator
              + w.serverJar(), fixMain, fixture.toString()));
    } else {
      cmd = new ArrayList<>(List.of(w.twin.executable(), "-Xmx1g", "-Djava.awt.headless=true"));
      cmd.addAll(w.game.jvmOptions());
      cmd.addAll(List.of("-cp", classes.resolve("server") + File.pathSeparator + classes.resolve("wire-sync")
              + File.pathSeparator + preWireServer(mc125), fixMain, fixture.toString()));
    }
    ProcessBuilder builder = new ProcessBuilder(JvmThroughput.command(cmd))
        .directory(fixture.toFile()).redirectErrorStream(true)
        .redirectOutput(fixture.resolve("fixture.log").toFile());
    TwinJava.stripDisplay(builder);
    Process process = GameSlots.start(builder, "connect wire fixture");
    ClientstepWorkspace.require(process.waitFor(300, TimeUnit.SECONDS) && process.exitValue() == 0,
        "the wire fixture world was not built: " + tail(fixture.resolve("fixture.log")));
    return world;
  }

  private static void copy(Path from, Path to) throws IOException {
    for (Path source : SafeTreeDelete.paths(from)) {
      Path target = to.resolve(from.relativize(source).toString());
      if (Files.isDirectory(source))
        Files.createDirectories(target);
      else {
        Files.createDirectories(target.getParent());
        Files.copy(source, target);
      }
    }
  }

  /** GuiConnecting and NetworkManager in the twin's names, for ClientstepRewriter. */
  String names(String twin) throws IOException {
    if (twin.equals("mapped"))
      return "net/minecraft/src/GuiConnecting,net/minecraft/src/NetworkManager";
    Map<String, String> official = new TreeMap<>();
    for (String line : Files.readAllLines(w.workspace.resolve("conf/mappings.tiny"))) {
      String[] column = line.split("\t", -1);
      if (column[0].equals("c") && column.length >= 3)
        official.put(column[1], column[2]);
    }
    return official.get("net/minecraft/src/GuiConnecting") + "," + official.get("net/minecraft/src/NetworkManager");
  }

  /** A candidate's startup budget: {@code WORLDLINE_CANDIDATE_STARTUP_SECONDS} (180 to 3600), else 180. */
  private static int startupSeconds() {
    String raw = System.getenv("WORLDLINE_CANDIDATE_STARTUP_SECONDS");
    int seconds = raw == null || raw.isBlank() ? 180 : Integer.parseInt(raw.trim());
    ClientstepWorkspace.require(seconds >= 180 && seconds <= 3600,
        "WORLDLINE_CANDIDATE_STARTUP_SECONDS must be between 180 and 3600 for connect candidates");
    return seconds;
  }

  private static void awaitListening(Process server, Path log, int seconds) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
    while (System.nanoTime() < deadline) {
      if (Files.isRegularFile(log) && Files.readString(log, StandardCharsets.UTF_8).contains("Done ("))
        return;
      ClientstepWorkspace.require(server.isAlive(), "the server exited before listening: " + tail(log));
      BoundedSleep.millis(50);
    }
    throw new IllegalStateException("the server did not start: " + tail(log));
  }

  private static int freePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
      return socket.getLocalPort();
    }
  }

  /** The script's {@code key value} header lines. */
  private static Map<String, String> header(Path script) throws IOException {
    Map<String, String> header = new TreeMap<>();
    for (String raw : Files.readAllLines(script, StandardCharsets.UTF_8)) {
      int hash = raw.indexOf('#');
      String[] part = (hash >= 0 ? raw.substring(0, hash) : raw).trim().split("\\s+");
      if (part.length == 2 && !part[0].equals("@"))
        header.put(part[0], part[1]);
    }
    return header;
  }

  static String tail(Path log) throws IOException {
    if (!Files.isRegularFile(log))
      return log + " (absent)";
    List<String> lines = Files.readAllLines(log);
    return log + "\n" + String.join("\n", lines.subList(Math.max(0, lines.size() - 20), lines.size()));
  }

  /**
   * "# clientstep: publish-net": the packet sequence of a connect-mode trace, one {@code TICK DIR ID
   * SIZE} line per {@code net} line (DIR {@code <} server to client, {@code >} client to server).
   */
  static String packets(Path trace) throws java.io.IOException {
    StringBuilder text = new StringBuilder("client-net 1\n");
    String tick = "0";
    for (String line : Files.readAllLines(trace, java.nio.charset.StandardCharsets.UTF_8)) {
      if (line.startsWith("t "))
        tick = line.substring(2, line.indexOf(' ', 2));
      else if (line.startsWith("net "))
        text.append(tick).append(' ').append(line.substring(4)).append('\n');
    }
    return text.toString();
  }
}
