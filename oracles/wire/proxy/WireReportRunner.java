import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Replays a Lazuli playtest report against the untouched official Beta 1.7.3 server JAR under
 * lockstep, judges Lazuli against the official oracle, optionally freezes a self-contained
 * regression case, and verifies frozen regression cases against either the official JAR or a
 * stepped candidate server.
 */
public final class WireReportRunner {
  private WireReportRunner() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 8) {
      throw new IllegalArgumentException(
          "usage: WireOracle <replay-report REPORT_DIR [--out DIR] [--promote CASE_DIR]"
              + " | replay-case CASE_DIR [--stepped-server EXE] [--out DIR]>");
    }
    Path root = Path.of(arguments[0]);
    Path outDir = Path.of(arguments[1]);
    Path classesDir = Path.of(arguments[2]);
    Path clientJar = Path.of(arguments[3]);
    Path serverJar = Path.of(arguments[4]);
    String game = arguments[5];
    String mode = arguments[6];
    if (!"b1.7.3".equals(game)) {
      throw new IllegalArgumentException(mode + " supports Beta 1.7.3 (Protocol 14) only");
    }
    WireCodecSelfTest.run();
    WireEvidence.verifyOfficialJar(root, "games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties", clientJar);
    WireEvidence.verifyOfficialJar(root, "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties", serverJar);
    TwinJava twin = TwinJava.resolve();
    Path[] jars = WireFixture.prepareJars(root, outDir, classesDir, serverJar, clientJar,
        game, twin);
    Path runServerJar = jars[0];

    Path targetDir = null;
    Path artifactOut = null;
    Path promoteDir = null;
    String serverSpec = null;
    for (int i = 7; i < arguments.length; i++) {
      String a = arguments[i];
      if ("--out".equals(a) && i + 1 < arguments.length) {
        artifactOut = Path.of(arguments[++i]).toAbsolutePath().normalize();
      } else if ("--promote".equals(a) && i + 1 < arguments.length) {
        promoteDir = Path.of(arguments[++i]).toAbsolutePath().normalize();
      } else if ("--stepped-server".equals(a) && i + 1 < arguments.length) {
        serverSpec = arguments[++i];
      } else if ("--game".equals(a) && i + 1 < arguments.length) {
        i++;
      } else if (!a.startsWith("--") && targetDir == null) {
        targetDir = Path.of(a).toAbsolutePath().normalize();
      } else {
        throw new IllegalArgumentException("unrecognized argument: " + a);
      }
    }
    if (targetDir == null) {
      throw new IllegalArgumentException(mode + " requires a report or case directory path");
    }
    if ("replay-report".equals(mode)) {
      if (serverSpec != null) {
        throw new IllegalArgumentException("replay-report runs the official server only");
      }
      runReplayReport(outDir, classesDir, runServerJar, twin, targetDir, artifactOut, promoteDir);
    } else if ("replay-case".equals(mode)) {
      if (promoteDir != null) {
        throw new IllegalArgumentException("replay-case does not accept --promote");
      }
      runReplayCase(outDir, classesDir, runServerJar, twin, targetDir, serverSpec, artifactOut);
    } else {
      throw new IllegalArgumentException("unsupported report mode: " + mode);
    }
  }

  private static void runReplayReport(Path outDir, Path classesDir, Path runServerJar,
      TwinJava twin, Path reportDir, Path artifactOut, Path promoteDir) throws Exception {
    WireReportBundle.Bundle bundle = WireReportBundle.loadReport(reportDir);
    WireReplayRunner.ReplayResult official = executeOne(outDir, classesDir, runServerJar, twin,
        bundle, null, "report-official-1");
    if (!official.proxyErrors().isEmpty()) {
      throw new IllegalStateException("official replay proxy errors: " + official.proxyErrors());
    }
    if (promoteDir != null) {
      WireReplayRunner.ReplayResult second = executeOne(outDir, classesDir, runServerJar, twin,
          bundle, null, "report-official-2");
      if (!second.proxyErrors().isEmpty()) {
        throw new IllegalStateException("second official replay errors: " + second.proxyErrors());
      }
      if (!official.traceText().equals(second.traceText())
          || !official.worldState().equals(second.worldState())) {
        throw new IllegalStateException(
            "official Beta 1.7.3 replay was not deterministic across 2 runs; refusing to freeze");
      }
    }
    WireDiff.Report diff = WireDiff.compare("lazuli-report:" + bundle.sessionId(),
        official.traceText(), bundle.recordedTrace(), "", "", official.proxyErrors());
    Path out = artifactOut != null ? artifactOut
        : outDir.resolve("report-replay").resolve(bundle.sessionId());
    Files.createDirectories(out);
    Files.writeString(out.resolve("official-session.trace"), official.traceText(),
        StandardCharsets.UTF_8);
    Files.writeString(out.resolve("official-world-state.txt"), official.worldState(),
        StandardCharsets.UTF_8);
    Files.writeString(out.resolve("judgement.txt"), diff.text, StandardCharsets.UTF_8);
    System.out.print(diff.text);
    String officialSha = official.traceSha();
    String worldSha = official.worldSha();
    String recordedSha = HexDigest.sha256Hex(
        bundle.recordedTrace().getBytes(StandardCharsets.UTF_8));
    String verdict = diff.passed ? "MATCH" : "DIVERGED";
    System.out.println("WIRE_REPORT_REPLAY=" + verdict + " session=" + bundle.sessionId()
        + " idle_ticks=" + bundle.idleTicks() + " end_tick=" + bundle.endTick()
        + " official_trace_sha256=" + officialSha + " recorded_trace_sha256=" + recordedSha
        + " semantic_diffs=" + diff.semanticDiffs
        + " raw_hash_only_diffs=" + diff.rawHashOnlyDiffs
        + " official_world_sha256=" + worldSha);
    if (promoteDir != null) {
      WireReportCase.writeFrozenCase(promoteDir, bundle, official.traceText(),
          official.worldState(), diff.text, !diff.passed);
      System.out.println("WIRE_CASE_FROZEN=PASS case=" + promoteDir + " verdict=" + verdict
          + " official_trace_sha256=" + officialSha + " official_world_sha256=" + worldSha);
    }
  }

  private static void runReplayCase(Path outDir, Path classesDir, Path runServerJar,
      TwinJava twin, Path caseDir, String serverSpec, Path artifactOut) throws Exception {
    WireReportBundle.Bundle bundle = WireReportCase.loadCase(caseDir);
    String target = serverSpec == null ? "official-b1.7.3" : "stepped-server:" + serverSpec;
    WireReplayRunner.ReplayResult actual = executeOne(outDir, classesDir, runServerJar, twin,
        bundle, serverSpec, serverSpec == null ? "case-official" : "case-candidate");
    WireDiff.Report diff = WireDiff.compare(target, bundle.expectedOfficialTrace(),
        actual.traceText(), bundle.expectedOfficialWorld(), actual.worldState(),
        actual.proxyErrors());
    Path out = artifactOut != null ? artifactOut
        : outDir.resolve("case-replay").resolve(caseDir.getFileName().toString());
    Files.createDirectories(out);
    Files.writeString(out.resolve("actual-session.trace"), actual.traceText(),
        StandardCharsets.UTF_8);
    Files.writeString(out.resolve("actual-world-state.txt"), actual.worldState(),
        StandardCharsets.UTF_8);
    Files.writeString(out.resolve("diff-report.txt"), diff.text, StandardCharsets.UTF_8);
    System.out.print(diff.text);
    if (diff.passed) {
      System.out.println("WIRE_CASE_VERIFY=PASS target=" + target
          + " trace_sha256=" + actual.traceSha() + " world_sha256=" + actual.worldSha());
    } else {
      System.out.println("WIRE_CASE_VERIFY=FAIL target=" + target
          + " semantic_diffs=" + diff.semanticDiffs
          + " raw_hash_only_diffs=" + diff.rawHashOnlyDiffs
          + " state_diffs=" + diff.stateDiffs
          + " proxy_errors=" + actual.proxyErrors().size());
      System.exit(1);
    }
  }

  private static WireReplayRunner.ReplayResult executeOne(Path outDir, Path classesDir,
      Path runServerJar, TwinJava twin, WireReportBundle.Bundle bundle, String serverSpec,
      String tag) throws Exception {
    Path runDir = outDir.resolve("runs").resolve(tag);
    WireEvidence.deleteTree(runDir);
    Files.createDirectories(runDir);
    Path serverDir = runDir.resolve("server");
    int port = WireServerHandle.findFreePort();
    WireReportCase.prepareRunDir(bundle.startDir(), serverDir, bundle.levelName(), port,
        serverSpec != null);
    List<WirePacket> captured;
    List<String> proxyErrors;
    String worldState;
    GameSlots.Reservation slots = GameSlots.reserve(1, "wire report " + tag);
    try (WireServerHandle server = serverSpec == null
            ? WireServerHandle.startOfficialPrepared(serverDir, port, classesDir, runServerJar,
                bundle.wireSeeds(), 120, twin, null)
            : WireServerHandle.startExternalPrepared(serverDir, port, serverSpec,
                bundle.wireSeeds());
        WireRecorder recorder = new WireRecorder("127.0.0.1", server.port(), 14,
            bundle.connectionCount(), bundle.multi(), false);
        WireStepRelay relay = new WireStepRelay(server.stepPort())) {
      recorder.start();
      WireReportClient.drive(recorder.listenPort(), relay.port(), bundle);
      recorder.awaitFinished(15);
      server.finishSave(runDir.resolve("server.log"));
      captured = filterEndTick(WireStepRelay.tag(recorder.packets(), relay), bundle.endTick());
      proxyErrors = new ArrayList<>(recorder.errors());
      Path worldDir = serverDir.resolve(bundle.levelName());
      worldState = Files.isRegularFile(worldDir.resolve("level.dat"))
          ? WireReplayWorldState.snapshot(worldDir) : "wire-replay-world-state 1\nempty\n";
    } finally {
      slots.close();
    }
    WireEvidence.deleteTree(runDir);
    WireNormalizer.Result norm = bundle.multi()
        ? WireMultiNormalizer.normalize(captured, 14, "b1.7.3")
        : WireNormalizer.normalize(captured, 14, "b1.7.3");
    return new WireReplayRunner.ReplayResult(norm.traceText, worldState, proxyErrors);
  }

  private static List<WirePacket> filterEndTick(List<WirePacket> packets, int endTick) {
    List<WirePacket> kept = new ArrayList<>(packets.size());
    for (WirePacket p : packets) {
      if (p.tick() <= endTick) {
        kept.add(p);
      }
    }
    return kept;
  }
}
