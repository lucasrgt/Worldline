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
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private final Path root;
  private final Path outDir;
  private final Path classesDir;
  private final Path clientJar;
  private final Path serverJar;
  private final String game;
  private final int protocol;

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
    String serverSpec = null;
    String clientSpec = null;
    boolean multi = false;
    Path recordOut = runner.outDir.resolve("last-record");
    for (int i = 7; i < arguments.length; i++) {
      if ("--server".equals(arguments[i]) && i + 1 < arguments.length) {
        serverSpec = arguments[++i];
      } else if ("--client".equals(arguments[i]) && i + 1 < arguments.length) {
        clientSpec = arguments[++i];
      } else if ("--out".equals(arguments[i]) && i + 1 < arguments.length) {
        recordOut = Path.of(arguments[++i]).toAbsolutePath().normalize();
      } else if ("--multi".equals(arguments[i])) {
        multi = true;
      } else if ("--game".equals(arguments[i]) && i + 1 < arguments.length) {
        i++;
      } else {
        throw new IllegalArgumentException("unrecognized argument: " + arguments[i]);
      }
    }
    runner.run(mode, multi, serverSpec, clientSpec, recordOut);
  }

  private void run(String mode, boolean multi, String serverSpec, String clientSpec,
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
    Path fixtureWorld = ensureFixtureWorld(multi);
    if ("freeze".equals(mode)) {
      if (serverSpec != null || clientSpec != null) {
        throw new IllegalArgumentException("freeze refuses external --server or --client");
      }
      SessionRun r1 = execute("freeze-1", multi, null, null, fixtureWorld);
      SessionRun r2 = execute("freeze-2", multi, null, null, fixtureWorld);
      requireIdenticalPair(r1, r2);
      new WireEvidence(root, game, multi).write(r1.norm.traceText, r1.clientState);
      String sha = HexDigest.sha256Hex(r1.norm.traceText.getBytes(StandardCharsets.UTF_8));
      String stSha = HexDigest.sha256Hex(r1.clientState.getBytes(StandardCharsets.UTF_8));
      System.out.println("WIRE_FREEZE=PASS game=" + game + " mode=" + (multi ? "multi" : "single")
          + " packets=" + r1.norm.normalizedCount + " entities=" + r1.norm.entityCount
          + " chunks=" + r1.norm.chunkCount + " trace_sha256=" + sha + " state_sha256=" + stSha);
      return;
    }
    if ("record".equals(mode)) {
      SessionRun run = execute("record", multi, serverSpec, clientSpec, fixtureWorld);
      writeRecord(recordOut, run);
      String sha = HexDigest.sha256Hex(run.norm.traceText.getBytes(StandardCharsets.UTF_8));
      System.out.println("WIRE_RECORD=OK game=" + game + " mode=" + (multi ? "multi" : "single")
          + " out=" + recordOut + " packets=" + run.norm.normalizedCount
          + " raw_packets=" + run.rawPackets.size() + " unknown=" + run.norm.unknownCount
          + " trace_sha256=" + sha);
      return;
    }
    if ("verify".equals(mode)) {
      runVerify(multi, serverSpec, clientSpec, fixtureWorld);
      return;
    }
    throw new IllegalArgumentException("unknown mode: " + mode);
  }

  private void runVerify(boolean multi, String serverSpec, String clientSpec,
      Path fixtureWorld) throws Exception {
    WireEvidence.Frozen frozen = new WireEvidence(root, game, multi).read();
    if (serverSpec != null || clientSpec != null) {
      String label = serverSpec != null ? "server:" + serverSpec : "client:" + clientSpec;
      SessionRun cand = execute("crossplay", multi, serverSpec, clientSpec, fixtureWorld);
      writeRecord(outDir.resolve("crossplay-record"), cand);
      WireDiff.Report report = WireDiff.compare(label, frozen.trace(), cand.norm.traceText,
          frozen.state(), cand.clientState, cand.proxyErrors);
      Files.writeString(outDir.resolve("diff-report.txt"), report.text, StandardCharsets.UTF_8);
      System.out.print(report.text);
      if (!report.passed) {
        System.exit(1);
      }
      return;
    }
    SessionRun r1 = execute("verify-1", multi, null, null, fixtureWorld);
    SessionRun r2 = execute("verify-2", multi, null, null, fixtureWorld);
    requireIdenticalPair(r1, r2);
    WireDiff.Report report = WireDiff.compare("official-verify", frozen.trace(),
        r1.norm.traceText, frozen.state(), r1.clientState, r1.proxyErrors);
    if (!report.passed) {
      System.err.print(report.text);
      throw new IllegalStateException("official run diverged from frozen evidence");
    }
    System.out.println("WIRE_VERIFY=PASS game=" + game + " mode=" + (multi ? "multi" : "single")
        + " runs=2 packets=" + r1.norm.normalizedCount + " entities=" + r1.norm.entityCount
        + " chunks=" + r1.norm.chunkCount + " trace_sha256=" + frozen.traceSha()
        + " state_sha256=" + frozen.stateSha());
  }

  private SessionRun execute(String tag, boolean multi, String serverSpec, String clientSpec,
      Path fixtureWorld) throws Exception {
    if (multi) {
      if (clientSpec != null) {
        throw new IllegalArgumentException("--client is only supported in single-client mode");
      }
      return WireMultiRunner.execute(outDir, classesDir, clientJar, serverJar, game, protocol,
          tag, serverSpec, fixtureWorld);
    }
    Path runDir = outDir.resolve("runs").resolve(tag);
    WireEvidence.deleteTree(runDir);
    Files.createDirectories(runDir);
    Path serverDir = runDir.resolve("server");
    Path stateOut = runDir.resolve("client-state.txt");
    String clientErr = "";
    List<WirePacket> captured;
    List<String> proxyErrors;
    boolean lockstep = serverSpec == null && clientSpec == null;
    try (WireServerHandle server = serverSpec == null
        ? WireServerHandle.startOfficial(serverDir, classesDir, serverJar, fixtureWorld, game,
            false, lockstep)
        : WireServerHandle.startExternal(serverDir, serverSpec, fixtureWorld, game, false);
        WireRecorder recorder = new WireRecorder("127.0.0.1", server.port(), protocol, 1)) {
      recorder.start();
      int exit = runClient(clientSpec, "127.0.0.1", recorder.listenPort(), server.stepPort(),
          stateOut, runDir);
      recorder.awaitFinished(exit == 0 ? 15 : 1);
      captured = recorder.packets();
      proxyErrors = new ArrayList<>(recorder.errors());
      if (exit != 0) {
        clientErr = "client exited with status " + exit;
        proxyErrors.add(clientErr);
        if (serverSpec == null && clientSpec == null) {
          throw new IllegalStateException(clientErr + "\nserver tail:\n" + server.tail());
        }
      }
    }
    String stateText = Files.isRegularFile(stateOut)
        ? Files.readString(stateOut, StandardCharsets.UTF_8) : "client_error=" + clientErr + "\n";
    WireEvidence.deleteTree(runDir);
    WireNormalizer.Result norm = WireNormalizer.normalize(captured, protocol, game);
    return new SessionRun(captured, norm, stateText, proxyErrors);
  }

  private int runClient(String clientSpec, String host, int port, int stepPort, Path stateOut,
      Path runDir) throws Exception {
    List<String> cmd;
    if (clientSpec == null) {
      boolean is125 = "1.2.5".equals(game);
      String clientClasses = is125 ? "client125" : "client";
      String mainClass = is125 ? "OfficialWire125ClientMain" : "OfficialWireClientMain";
      String cp = classesDir.resolve(clientClasses) + java.io.File.pathSeparator
          + classesDir.resolve("sync") + java.io.File.pathSeparator
          + classesDir.resolve("headless") + java.io.File.pathSeparator + clientJar;
      List<String> built = new ArrayList<>(List.of(
          WireServerHandle.javaBin(), "-Djava.awt.headless=true",
          "-Xms64m", "-Xmx1g",
          "--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED",
          "--add-opens", "java.base/java.lang=ALL-UNNAMED"));
      if (is125) {
        built.add("-Dwire.compat=1.2.5-client");
      }
      built.addAll(List.of(
          "-cp", classesDir.resolve("launcher").toString(),
          "WireLauncher", cp, mainClass, host, Integer.toString(port), stateOut.toString()));
      if (stepPort > 0) {
        built.add(Integer.toString(stepPort));
      }
      cmd = built;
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
    Process proc = pb.start();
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

  private Path ensureFixtureWorld(boolean multi) throws Exception {
    String name = "b1.7.3".equals(game) && !multi ? "fixture"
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
        WireServerHandle.javaBin(), "-Xms64m", "-Xmx1g", "-Djava.awt.headless=true",
        "--add-exports", ASM + "=ALL-UNNAMED",
        "--add-exports", ASM + ".tree=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED"));
    if (is125) {
      cmd.add("-Dwire.compat=1.2.5-server");
    }
    cmd.addAll(List.of(
        "-cp", classesDir.resolve("launcher").toString(),
        "WireLauncher", cp, fixtureMain, fixtureDir.toString()));
    if (multi) {
      cmd.add("--multi");
    }
    ProcessBuilder pb = new ProcessBuilder(cmd).directory(fixtureDir.toFile()).inheritIO();
    pb.environment().remove("DISPLAY");
    pb.environment().remove("WAYLAND_DISPLAY");
    pb.environment().remove("XAUTHORITY");
    Process p = pb.start();
    if (!p.waitFor(120, TimeUnit.SECONDS) || p.exitValue() != 0) {
      throw new IllegalStateException("fixture world generation failed for " + name);
    }
    return world;
  }

  private void requireIdenticalPair(SessionRun r1, SessionRun r2) throws Exception {
    if (!r1.proxyErrors.isEmpty() || !r2.proxyErrors.isEmpty()) {
      throw new IllegalStateException("proxy errors: r1=" + r1.proxyErrors
          + " r2=" + r2.proxyErrors);
    }
    if (!r1.norm.traceText.equals(r2.norm.traceText) || !r1.clientState.equals(r2.clientState)) {
      WireDiff.Report diff = WireDiff.compare("run1-vs-run2", r1.norm.traceText,
          r2.norm.traceText, r1.clientState, r2.clientState, List.of());
      Path diffFile = outDir.resolve("nondeterminism-diff.txt");
      Files.writeString(diffFile, diff.text, StandardCharsets.UTF_8);
      System.err.print(diff.text);
      throw new IllegalStateException("repeated runs diverged; see " + diffFile);
    }
  }

  private void writeRecord(Path dir, SessionRun run) throws Exception {
    Files.createDirectories(dir);
    Files.writeString(dir.resolve("raw.trace"), run.norm.rawDumpText, StandardCharsets.UTF_8);
    Files.writeString(dir.resolve("session.trace"), run.norm.traceText, StandardCharsets.UTF_8);
    String sha = HexDigest.sha256Hex(run.norm.traceText.getBytes(StandardCharsets.UTF_8));
    Files.writeString(dir.resolve("session.sha256"), sha + "\n", StandardCharsets.UTF_8);
    Files.writeString(dir.resolve("client-state.txt"), run.clientState, StandardCharsets.UTF_8);
  }

  record SessionRun(List<WirePacket> rawPackets, WireNormalizer.Result norm,
      String clientState, List<String> proxyErrors) {
  }
}
