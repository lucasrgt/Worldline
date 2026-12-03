import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;

/**
 * Per-session verification reporting and receipt writing. Keeps {@link WireRunner} focused on
 * session orchestration; the run-pair and candidate comparisons live in {@link WireDiff}.
 */
final class WireSessionSupport {
  private WireSessionSupport() {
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

  /** ObservedHashes of one session, before it is compared, so a differing run still records both hashes. */
  static void observe(Path root, String game, String command, String session, WireRunner.SessionRun run,
      WireEvidence.Frozen frozen, TwinJava twin) throws Exception {
    String trace = HexDigest.sha256Hex(run.norm().traceText.getBytes(StandardCharsets.UTF_8));
    String state = HexDigest.sha256Hex(run.clientState().getBytes(StandardCharsets.UTF_8));
    Map<String, String> differ = new java.util.TreeMap<>();
    if (frozen != null && !frozen.traceSha().equals(trace)) differ.put("session.trace", frozen.traceSha());
    if (frozen != null && !frozen.stateSha().equals(state)) differ.put("client-state.txt", frozen.stateSha());
    ObservedHashes.write(root, ("1.2.5".equals(game) ? "1.2.5/" : "") + "vanilla/wire",
        command + ("base".equals(session) ? "" : "-" + session), twin.version(),
        Map.of("session.trace", trace, "client-state.txt", state), differ);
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
      WireEvidence.writeRecord(outDir.resolve("last-diff-" + game + "-" + session), r1);
      System.err.print(report.text);
      throw new IllegalStateException("official run diverged from frozen evidence");
    }
  }
}
