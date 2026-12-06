import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Deterministic 4/4 lockstep replay of a recorded Beta 1.7.3 Protocol 14 single-client wire
 * session ({@code evidence/b1.7.3/vanilla/wire/session.trace}). Feeds the recorded C2S packets
 * directly into the lockstep server (2 official + 2 mapped processes, or 1 official in fast
 * verify mode) on the exact recorded tick schedule and verifies that both the outgoing S2C stream
 * and the stopped server's final saved world state match byte-for-byte.
 */
final class WireReplayRunner {
  private static final String STATE_FILE = "replay-world-state.txt";
  private static final String STATE_SHA = "replay-world-state.sha256";
  private static final String[] TWINS = {"official", "mapped"};

  @FunctionalInterface
  interface LiveReference {
    ReplayResult run(String tag, Path fixtureWorld) throws Exception;
  }

  record ReplayResult(String traceText, String worldState, List<String> proxyErrors) {
    String traceSha() throws Exception {
      return HexDigest.sha256Hex(traceText.getBytes(StandardCharsets.UTF_8));
    }

    String worldSha() throws Exception {
      return HexDigest.sha256Hex(worldState.getBytes(StandardCharsets.UTF_8));
    }
  }

  private WireReplayRunner() {
  }

  static void run(Path root, Path outDir, Path classesDir, Path serverJar, Path runServerJar,
      String game, String session, String serverSpec, String clientSpec, String mode,
      TwinJava twin, LiveReference liveRef) throws Exception {
    if (!"b1.7.3".equals(game) || !"base".equals(session) || serverSpec != null || clientSpec != null)
      throw new IllegalArgumentException(mode + " runs the single-client b1.7.3 session only");
    boolean freeze = "replay-freeze".equals(mode);
    VerifyMode.require(!freeze, mode);
    if (freeze && !twin.recordsEvidence()) throw new IllegalStateException(GameJdk.FREEZE);
    Path fixtureWorld = WireFixture.ensureFixtureWorld(outDir, classesDir, runServerJar, game, "base", twin);
    WireEvidence evidence = new WireEvidence(root, "b1.7.3", "base");
    WireEvidence.Frozen frozen = evidence.read();
    List<WireReplayCodec.Event> schedule = WireReplayCodec.parseC2S(frozen.trace());
    Path evDir = evidence.directory();
    String expectedWorld = freeze ? null : readFrozenWorldState(evDir);
    String expectedWorldSha = freeze ? null
        : HexDigest.sha256Hex(expectedWorld.getBytes(StandardCharsets.UTF_8));

    String[] twins = VerifyMode.twins(TWINS);
    int runs = VerifyMode.runs();
    Path mappedBin = null;
    Path mappedRes = null;
    for (String side : twins) {
      if ("mapped".equals(side)) {
        mappedBin = prepareMappedBin(root, outDir, classesDir, twin);
        mappedRes = WireMappedArm.extractResources(serverJar, outDir.resolve("replay-resources"));
      }
    }

    ReplayResult first = null;
    String firstLabel = null;
    for (String side : twins) {
      for (int r = 1; r <= runs; r++) {
        String label = side + "-" + r;
        WireMappedArm arm = "mapped".equals(side)
            ? WireMappedArm.forReplay(mappedBin, mappedRes) : null;
        ReplayResult res = executeOne(outDir, classesDir, runServerJar, fixtureWorld, twin, arm,
            "replay-" + label, schedule);
        if (!res.proxyErrors().isEmpty()) {
          throw new IllegalStateException("replay " + label + " proxy errors: " + res.proxyErrors());
        }
        checkMatches("trace", label, frozen.trace(), res.traceText(), outDir);
        if (first == null) {
          first = res;
          firstLabel = label;
        } else {
          checkMatches("world-state (" + firstLabel + " vs " + label + ")", label,
              first.worldState(), res.worldState(), outDir);
        }
        System.out.println("  wire replay " + label + ": trace MATCH, world_sha256=" + res.worldSha());
        System.out.flush();
      }
    }

    String traceSha = first.traceSha();
    String worldSha = first.worldSha();
    if (freeze) {
      ReplayResult live = liveRef.run("replay-live-ref", fixtureWorld);
      if (!live.proxyErrors().isEmpty()) {
        throw new IllegalStateException("live reference errors: " + live.proxyErrors());
      }
      checkMatches("live-ref trace", "live-ref", frozen.trace(), live.traceText(), outDir);
      checkMatches("live-ref vs replay world-state", "live-ref",
          live.worldState(), first.worldState(), outDir);
      Files.writeString(evDir.resolve(STATE_FILE), first.worldState(), StandardCharsets.UTF_8);
      Files.writeString(evDir.resolve(STATE_SHA), worldSha + "\n", StandardCharsets.UTF_8);
      ObservedHashes.write(root, "vanilla/wire", "replay-freeze", twin.version(),
          Map.of("session.trace", traceSha, STATE_FILE, worldSha), Map.of());
    } else {
      Map<String, String> differ = new TreeMap<>();
      if (!frozen.traceSha().equals(traceSha)) differ.put("session.trace", frozen.traceSha());
      if (!expectedWorldSha.equals(worldSha)) differ.put(STATE_FILE, expectedWorldSha);
      ObservedHashes.write(root, "vanilla/wire", "replay-verify", twin.version(),
          Map.of("session.trace", traceSha, STATE_FILE, worldSha), differ);
      checkMatches("frozen world-state", "replay", expectedWorld, first.worldState(), outDir);
    }
    if (twin.recordsEvidence()) {
      VerifyReceipt.write(root, "vanilla/wire", mode,
          VerifyMode.fast() ? "1/1 official MATCH (fast)" : "4/4 MATCH",
          Map.of("session.trace", traceSha, STATE_FILE, worldSha));
    }
    String tag = freeze ? "WIRE_REPLAY_FREEZE=PASS" : "WIRE_REPLAY_VERIFY=PASS";
    System.out.println(tag + " game=b1.7.3 runs=" + (twins.length * runs)
        + " twins=" + String.join(",", twins) + " trace_sha256=" + traceSha
        + " world_sha256=" + worldSha);
  }

  private static ReplayResult executeOne(Path outDir, Path classesDir, Path runServerJar,
      Path fixtureWorld, TwinJava twin, WireMappedArm arm, String tag,
      List<WireReplayCodec.Event> schedule) throws Exception {
    Path runDir = outDir.resolve("runs").resolve(tag);
    WireEvidence.deleteTree(runDir);
    Files.createDirectories(runDir);
    Path serverDir = runDir.resolve("server");
    List<WirePacket> captured;
    List<String> proxyErrors;
    String worldState;
    GameSlots.Reservation slots = GameSlots.reserve(1, "wire replay " + tag);
    try (WireServerHandle server = WireServerHandle.startOfficial(serverDir, classesDir,
            runServerJar, fixtureWorld, "b1.7.3", "base", true, 60, twin, arm);
        WireRecorder recorder = new WireRecorder("127.0.0.1", server.port(), 14, 1, false, false);
        WireStepRelay relay = new WireStepRelay(server.stepPort())) {
      recorder.start();
      WireReplayClient.drive(recorder.listenPort(), relay.port(), schedule);
      recorder.awaitFinished(15);
      server.finishSave(runDir.resolve("server.log"));
      captured = WireStepRelay.tag(recorder.packets(), relay);
      proxyErrors = new ArrayList<>(recorder.errors());
      worldState = WireReplayWorldState.snapshot(serverDir.resolve("world"));
    } finally {
      slots.close();
    }
    WireEvidence.deleteTree(runDir);
    WireNormalizer.Result norm = WireNormalizer.normalize(captured, 14, "b1.7.3");
    return new ReplayResult(norm.traceText, worldState, proxyErrors);
  }

  private static Path prepareMappedBin(Path root, Path outDir, Path classesDir, TwinJava twin)
      throws Exception {
    if (twin.isModular()) {
      return root.resolve("local/workspaces/b1.7.3/minecraft_server/bin").toRealPath();
    }
    Path r8 = TwinJava.compileMappedRelease8(root, "b1.7.3", outDir.resolve("mapped-r8"), false);
    return TwinJava.runPreRewrite(root, classesDir.resolve("launcher"), List.of(),
        "WireRewriter", "all", r8, outDir.resolve("prerewritten/b1.7.3/mapped-server"));
  }

  private static String readFrozenWorldState(Path evDir) throws Exception {
    Path file = evDir.resolve(STATE_FILE);
    Path shaFile = evDir.resolve(STATE_SHA);
    if (!Files.isRegularFile(file) || !Files.isRegularFile(shaFile)) {
      throw new IOException("missing frozen " + file + " (run replay-freeze first)");
    }
    String text = Files.readString(file, StandardCharsets.UTF_8);
    String expected = Files.readString(shaFile, StandardCharsets.UTF_8).trim();
    String actual = HexDigest.sha256Hex(text.getBytes(StandardCharsets.UTF_8));
    if (!expected.equals(actual)) {
      throw new IllegalStateException("frozen " + STATE_FILE + " SHA-256 mismatch: "
          + actual + " != " + expected);
    }
    return text;
  }

  private static void checkMatches(String what, String label, String expected, String actual,
      Path outDir) throws IOException {
    if (expected.equals(actual)) return;
    Path diag = outDir.resolve("last-replay-diff");
    Files.createDirectories(diag);
    Files.writeString(diag.resolve("expected.txt"), expected, StandardCharsets.UTF_8);
    Files.writeString(diag.resolve("actual-" + label + ".txt"), actual, StandardCharsets.UTF_8);
    String[] eLines = expected.split("\n", -1);
    String[] aLines = actual.split("\n", -1);
    int limit = Math.min(eLines.length, aLines.length);
    for (int i = 0; i < limit; i++) {
      if (!eLines[i].equals(aLines[i])) {
        throw new IllegalStateException(what + " mismatch at line " + (i + 1) + "\n  expected: "
            + eLines[i] + "\n  actual:   " + aLines[i]);
      }
    }
    throw new IllegalStateException(what + " length mismatch: expected " + eLines.length
        + " lines, got " + aLines.length);
  }
}
