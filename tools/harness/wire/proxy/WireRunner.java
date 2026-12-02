import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Orchestrates the Worldline Wire-Transcript Oracle for Beta 1.7.3 (Protocol 14) and Minecraft
 * 1.2.5 (Protocol 29), supporting single-client, 2-client multi-client, and crossplay modes.
 */
public final class WireRunner {
  private final Path root;
  private final Path outDir;
  private final Path classesDir;
  private final Path clientJar;
  private final Path serverJar;
  private final String game;
  private final int protocol;
  private TwinJava twin;
  private Path runClientJar;
  private Path runServerJar;
  /** record --free: the official server on its own run loop, the clients on a 20 TPS clock. */
  private boolean freeRunning;

  private WireRunner(Path root, Path outDir, Path classesDir, Path clientJar, Path serverJar,
      String game) {
    this.root = root;
    this.outDir = outDir;
    this.classesDir = classesDir;
    this.clientJar = clientJar;
    this.serverJar = serverJar;
    this.game = game;
    this.protocol = "1.2.5".equals(game) ? 29 : 14;
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 7) {
      throw new IllegalArgumentException("internal runner requires 7+ args");
    }
    String game = arguments[5];
    WireRunner runner = new WireRunner(
        Path.of(arguments[0]), Path.of(arguments[1]), Path.of(arguments[2]),
        Path.of(arguments[3]), Path.of(arguments[4]), game);
    String mode = arguments[6];
    if ("compare".equals(mode) && arguments.length == 9) {
      WireFreeCompare.run(Path.of(arguments[7]), Path.of(arguments[8]));
      return;
    }
    String serverSpec = null;
    String clientSpec = null;
    String session = "base";
    boolean sessionSet = false;
    boolean all = false;
    boolean free = false;
    Path recordOut = runner.outDir.resolve("last-record");
    for (int i = 7; i < arguments.length; i++) {
      if ("--server".equals(arguments[i]) && i + 1 < arguments.length) {
        serverSpec = arguments[++i];
      } else if ("--client".equals(arguments[i]) && i + 1 < arguments.length) {
        clientSpec = arguments[++i];
      } else if ("--out".equals(arguments[i]) && i + 1 < arguments.length) {
        recordOut = Path.of(arguments[++i]).toAbsolutePath().normalize();
      } else if ("--multi".equals(arguments[i])) {
        session = "multi";
        sessionSet = true;
      } else if ("--session".equals(arguments[i]) && i + 1 < arguments.length) {
        session = validateSession(arguments[++i]);
        sessionSet = true;
      } else if ("--all".equals(arguments[i])) {
        all = true;
      } else if ("--free".equals(arguments[i])) {
        free = true;
      } else if ("--game".equals(arguments[i]) && i + 1 < arguments.length) {
        i++;
      } else {
        throw new IllegalArgumentException("unrecognized argument: " + arguments[i]);
      }
    }
    if (all && (sessionSet || free || serverSpec != null || clientSpec != null
        || (!"verify".equals(mode) && !"freeze".equals(mode)))) {
      throw new IllegalArgumentException("--all supports verify/freeze of official sessions only");
    }
    if (free && !"record".equals(mode)) {
      throw new IllegalArgumentException("--free records a free-running session only");
    }
    VerifyMode.require("verify".equals(mode) && serverSpec == null && clientSpec == null, mode);
    runner.freeRunning = free;
    runner.run(mode, all ? null : session, serverSpec, clientSpec, recordOut);
  }

  private static String validateSession(String s) {
    if (!List.of("base", "multi", "rare", "rare-multi").contains(s)) {
      throw new IllegalArgumentException("unsupported --session: " + s);
    }
    return s;
  }

  private void run(String mode, String session, String serverSpec, String clientSpec,
      Path recordOut) throws Exception {
    WireCodecSelfTest.run();
    WireCodec29SelfTest.run();
    if ("selftest".equals(mode)) {
      return;
    }
    WireEvidence.verifyOfficialJar(root, "artifacts/minecraft-" + game + "-client.properties",
        clientJar);
    WireEvidence.verifyOfficialJar(root, "artifacts/minecraft-" + game + "-server.properties",
        serverJar);
    twin = TwinJava.resolve();
    if ("freeze".equals(mode) && twin.isCustom()) {
      throw new IllegalStateException("freeze requires default JDK 21");
    }
    Path[] jars = WireServerHandle.prepareJars(
        root, outDir, classesDir, serverJar, clientJar, game, twin);
    runServerJar = jars[0];
    runClientJar = jars[1];
    List<String> sessions = session == null
        ? List.of("base", "multi", "rare", "rare-multi") : List.of(session);
    for (String target : sessions) {
      Path fixtureWorld = WireServerHandle.ensureFixtureWorld(
          outDir, classesDir, runServerJar, game, target, twin);
      runSession(mode, target, serverSpec, clientSpec, recordOut, fixtureWorld);
    }
  }

  private void runSession(String mode, String session, String serverSpec, String clientSpec,
      Path recordOut, Path fixtureWorld) throws Exception {
    if ("freeze".equals(mode)) {
      if (serverSpec != null || clientSpec != null) {
        throw new IllegalArgumentException("freeze refuses external --server or --client");
      }
      SessionRun r1 = execute("freeze-1-" + session, session, null, null, fixtureWorld);
      SessionRun r2 = execute("freeze-2-" + session, session, null, null, fixtureWorld);
      WireSessionSupport.requireIdenticalPair(outDir, r1, r2);
      new WireEvidence(root, game, session).write(r1.norm.traceText, r1.clientState);
      WireSessionSupport.writeReceipt(root, game, "freeze", session, r1);
      String sha = HexDigest.sha256Hex(r1.norm.traceText.getBytes(StandardCharsets.UTF_8));
      String stSha = HexDigest.sha256Hex(r1.clientState.getBytes(StandardCharsets.UTF_8));
      System.out.println("WIRE_FREEZE=PASS game=" + game + " mode=" + session
          + " packets=" + r1.norm.normalizedCount + " entities=" + r1.norm.entityCount
          + " chunks=" + r1.norm.chunkCount + " trace_sha256=" + sha + " state_sha256=" + stSha);
      return;
    }
    if ("record".equals(mode)) {
      SessionRun run = execute("record-" + session, session, serverSpec, clientSpec, fixtureWorld);
      WireSessionSupport.writeRecord(recordOut, run);
      String sha = HexDigest.sha256Hex(run.norm.traceText.getBytes(StandardCharsets.UTF_8));
      System.out.println("WIRE_RECORD=OK game=" + game + " mode=" + session
          + " out=" + recordOut + " packets=" + run.norm.normalizedCount
          + " raw_packets=" + run.rawPackets.size() + " unknown=" + run.norm.unknownCount
          + " trace_sha256=" + sha);
      return;
    }
    if ("verify".equals(mode)) {
      runVerify(session, serverSpec, clientSpec, fixtureWorld);
      return;
    }
    throw new IllegalArgumentException("unknown mode: " + mode);
  }

  private void runVerify(String session, String serverSpec, String clientSpec,
      Path fixtureWorld) throws Exception {
    WireEvidence.Frozen frozen = new WireEvidence(root, game, session).read();
    if (serverSpec != null || clientSpec != null) {
      String label = serverSpec != null ? "server:" + serverSpec : "client:" + clientSpec;
      SessionRun cand = execute("crossplay", session, serverSpec, clientSpec, fixtureWorld);
      WireSessionSupport.compareCandidate(outDir, label, frozen, cand);
      return;
    }
    SessionRun r1 = execute("verify-1-" + session, session, null, null, fixtureWorld);
    WireSessionSupport.requireIdenticalPair(outDir, r1, VerifyMode.fast() ? r1
        : execute("verify-2-" + session, session, null, null, fixtureWorld));
    WireSessionSupport.compareFrozen(outDir, game, session, twin, frozen, r1);
    if (!twin.isCustom()) WireSessionSupport.writeReceipt(root, game, "verify", session, r1);
    if (VerifyMode.fast()) System.out.println("wire oracle: " + VerifyMode.MARK
        + ", 1 official session, frozen evidence MATCH");
    System.out.println("WIRE_VERIFY=PASS game=" + game + " mode=" + session
        + " runs=" + VerifyMode.runs() + " packets=" + r1.norm.normalizedCount
        + " entities=" + r1.norm.entityCount + " chunks=" + r1.norm.chunkCount
        + " trace_sha256=" + frozen.traceSha() + " state_sha256=" + frozen.stateSha());
  }

  private SessionRun execute(String tag, String session, String serverSpec, String clientSpec,
      Path fixtureWorld) throws Exception {
    if (WireServerHandle.isMulti(session)) {
      if (clientSpec != null)
        throw new IllegalArgumentException("--client is only supported in single-client mode");
      return WireMultiRunner.execute(outDir, classesDir, runClientJar, runServerJar, game, protocol,
          tag, session, serverSpec, fixtureWorld, freeRunning, twin);
    }
    Path runDir = outDir.resolve("runs").resolve(tag);
    WireEvidence.deleteTree(runDir);
    Files.createDirectories(runDir);
    Path serverDir = runDir.resolve("server");
    Path stateOut = runDir.resolve("client-state.txt");
    String clientErr = "";
    List<WirePacket> captured;
    List<String> proxyErrors;
    boolean lockstep = serverSpec == null && clientSpec == null && !freeRunning;
    boolean needsPing = "1.2.5".equals(game) && "rare".equals(session) && lockstep;
    GameSlots.Reservation slots = GameSlots.reserve(2, "wire session " + tag); // server and client
    try (WireServerHandle server = serverSpec == null
        ? WireServerHandle.startOfficial(serverDir, classesDir, runServerJar, fixtureWorld, game,
            session, lockstep, twin)
        : WireServerHandle.startExternal(serverDir, serverSpec, fixtureWorld, game, false);
        WireRecorder recorder = new WireRecorder("127.0.0.1", server.port(), protocol,
            needsPing ? 2 : 1, false);
        WireStepRelay relay = lockstep ? new WireStepRelay(server.stepPort()) : null) {
      recorder.start();
      int exit = runClient(session, clientSpec, "127.0.0.1", recorder.listenPort(),
          relay == null ? 0 : relay.port(), stateOut, runDir);
      recorder.awaitFinished(exit == 0 ? 15 : 1);
      captured = lockstep ? WireStepRelay.tag(recorder.packets(), relay)
          : recorder.packetsWithArrivalTicks();
      if (freeRunning) {
        recorder.writeArrivals(outDir.resolve("free-arrivals.txt"));
      }
      proxyErrors = new ArrayList<>(recorder.errors());
      if (exit != 0) {
        clientErr = "client exited with status " + exit;
        proxyErrors.add(clientErr);
        if (serverSpec == null && clientSpec == null) {
          throw new IllegalStateException(clientErr + "\nserver tail:\n" + server.tail());
        }
      }
    } finally {
      slots.close();
    }
    String stateText = Files.isRegularFile(stateOut)
        ? Files.readString(stateOut, StandardCharsets.UTF_8) : "client_error=" + clientErr + "\n";
    WireEvidence.deleteTree(runDir);
    WireNormalizer.Result norm = WireNormalizer.normalize(captured, protocol, game);
    return new SessionRun(captured, norm, stateText, proxyErrors);
  }

  private int runClient(String session, String clientSpec, String host, int port, int stepPort,
      Path stateOut, Path runDir) throws Exception {
    List<String> cmd;
    if (clientSpec == null) {
      boolean is125 = "1.2.5".equals(game);
      String clientClasses = is125 ? "client125" : "client";
      String mainClass = is125 ? "OfficialWire125ClientMain" : "OfficialWireClientMain";
      String cp = classesDir.resolve(clientClasses) + java.io.File.pathSeparator
          + classesDir.resolve("sync") + java.io.File.pathSeparator
          + classesDir.resolve("headless") + java.io.File.pathSeparator + runClientJar;
      List<String> extra = new ArrayList<>();
      if (freeRunning) {
        extra.add("-Dwire.tickLog=" + outDir.resolve("free-client-ticks.txt"));
      }
      if ("rare".equals(session)) {
        extra.add("-Dwire.session=rare");
      }
      List<String> built = WireServerHandle.launchCmd(
          twin, classesDir, cp, mainClass, is125, "1.2.5-client", extra);
      built.addAll(List.of(host, Integer.toString(port), stateOut.toString()));
      if (stepPort > 0) {
        built.add(Integer.toString(stepPort));
      }
      cmd = JvmThroughput.command(built);
    } else {
      cmd = expandClientCommand(root, clientSpec, host, port, stateOut);
    }
    ProcessBuilder pb = new ProcessBuilder(cmd).directory(runDir.toFile()).inheritIO();
    pb.environment().remove("DISPLAY");
    pb.environment().remove("WAYLAND_DISPLAY");
    pb.environment().remove("XAUTHORITY");
    pb.environment().put("WORLDLINE_WIRE_HOST", host);
    pb.environment().put("WORLDLINE_WIRE_PORT", Integer.toString(port));
    pb.environment().put("WORLDLINE_WIRE_USERNAME", "WirePlayer");
    pb.environment().put("WORLDLINE_WIRE_GAME", game);
    pb.environment().put("WORLDLINE_WIRE_STATE_OUT", stateOut.toString());
    Process proc = GameSlots.start(pb, "wire client");
    if (!proc.waitFor(120, TimeUnit.SECONDS)) {
      proc.destroyForcibly();
      return 124;
    }
    return proc.exitValue();
  }

  private static List<String> expandClientCommand(Path root, String spec, String host, int port,
      Path stateOut) {
    List<String> out = new ArrayList<>();
    for (String token : spec.trim().split("\\s+")) {
      if (!token.isEmpty()) {
        out.add(token.replace("{host}", host)
            .replace("{port}", Integer.toString(port))
            .replace("{state}", stateOut.toString()));
      }
    }
    if (!out.isEmpty() && Files.isRegularFile(root.resolve(out.get(0)))) {
      out.set(0, root.resolve(out.get(0)).toAbsolutePath().normalize().toString());
    }
    return out;
  }

  record SessionRun(List<WirePacket> rawPackets, WireNormalizer.Result norm,
      String clientState, List<String> proxyErrors) {
  }
}
