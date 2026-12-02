import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Helper routines for wire-session recording, determinism comparison, verification reporting,
 * and receipt writing. Keeps {@link WireRunner} focused on session orchestration.
 */
final class WireSessionSupport {
  private WireSessionSupport() {
  }

  static void requireIdenticalPair(Path outDir, WireRunner.SessionRun r1,
      WireRunner.SessionRun r2) throws Exception {
    if (!r1.proxyErrors().isEmpty() || !r2.proxyErrors().isEmpty()) {
      throw new IllegalStateException("proxy errors: r1=" + r1.proxyErrors()
          + " r2=" + r2.proxyErrors());
    }
    if (!r1.norm().traceText.equals(r2.norm().traceText)
        || !r1.clientState().equals(r2.clientState())) {
      WireDiff.Report diff = WireDiff.compare("run1-vs-run2", r1.norm().traceText,
          r2.norm().traceText, r1.clientState(), r2.clientState(), List.of());
      Path diffFile = outDir.resolve("nondeterminism-diff.txt");
      Files.writeString(diffFile, diff.text, StandardCharsets.UTF_8);
      System.err.print(diff.text);
      throw new IllegalStateException("repeated runs diverged; see " + diffFile);
    }
  }

  static void writeRecord(Path dir, WireRunner.SessionRun run) throws Exception {
    Files.createDirectories(dir);
    Files.writeString(dir.resolve("raw.trace"), run.norm().rawDumpText, StandardCharsets.UTF_8);
    Files.writeString(dir.resolve("session.trace"), run.norm().traceText, StandardCharsets.UTF_8);
    String sha = HexDigest.sha256Hex(run.norm().traceText.getBytes(StandardCharsets.UTF_8));
    Files.writeString(dir.resolve("session.sha256"), sha + "\n", StandardCharsets.UTF_8);
    Files.writeString(dir.resolve("client-state.txt"), run.clientState(), StandardCharsets.UTF_8);
  }

  static void writeReceipt(Path root, String game, String command, String session,
      WireRunner.SessionRun run) throws Exception {
    String suffix = "base".equals(session) ? "" : "-" + session;
    VerifyReceipt.write(root, ("1.2.5".equals(game) ? "1.2.5/" : "") + "vanilla/wire",
        command + suffix, "2/2 official MATCH", Map.of(
            "session.trace", HexDigest.sha256Hex(
                run.norm().traceText.getBytes(StandardCharsets.UTF_8)),
            "client-state.txt", HexDigest.sha256Hex(
                run.clientState().getBytes(StandardCharsets.UTF_8))));
  }

  static void compareCandidate(Path outDir, String label, WireEvidence.Frozen frozen,
      WireRunner.SessionRun cand) throws Exception {
    writeRecord(outDir.resolve("crossplay-record"), cand);
    WireDiff.Report report = WireDiff.compare(label, WireDiff.withoutTicks(frozen.trace()),
        WireDiff.withoutTicks(cand.norm().traceText),
        frozen.state(), cand.clientState(), cand.proxyErrors());
    Files.writeString(outDir.resolve("diff-report.txt"), report.text, StandardCharsets.UTF_8);
    System.out.print(report.text);
    if (!report.passed) {
      System.exit(1);
    }
  }

  static void compareFrozen(Path outDir, String game, String session, TwinJava twin,
      WireEvidence.Frozen frozen, WireRunner.SessionRun r1) throws Exception {
    WireDiff.Report report = WireDiff.compare("official-verify", frozen.trace(),
        r1.norm().traceText, frozen.state(), r1.clientState(), r1.proxyErrors());
    if (!report.passed) {
      String tSha = HexDigest.sha256Hex(r1.norm().traceText.getBytes(StandardCharsets.UTF_8));
      String sSha = HexDigest.sha256Hex(r1.clientState().getBytes(StandardCharsets.UTF_8));
      System.out.println("WIRE_VERIFY=DIFF game=" + game + " mode=" + session
          + " jdk=" + twin.major() + " trace_sha256=" + tSha
          + " frozen_trace=" + frozen.traceSha() + " state_sha256=" + sSha
          + " frozen_state=" + frozen.stateSha());
      writeRecord(outDir.resolve("last-diff-" + game + "-" + session), r1);
      System.err.print(report.text);
      throw new IllegalStateException("official run diverged from frozen evidence");
    }
  }
}
