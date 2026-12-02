import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Structured diff engine comparing a candidate run's normalized {@code wire-trace 2} transcript
 * and client-observed state checkpoints against the frozen official Beta 1.7.3 baseline.
 */
public final class WireDiff {
  private static final int MAX_REPORTED_DIFFS = 40;

  private WireDiff() {
  }

  public static final class Report {
    public final boolean passed;
    public final boolean traceExactMatch;
    public final boolean stateExactMatch;
    public final int semanticDiffs;
    public final int rawHashOnlyDiffs;
    public final int stateDiffs;
    public final String text;

    Report(boolean passed, boolean traceExactMatch, boolean stateExactMatch,
        int semanticDiffs, int rawHashOnlyDiffs, int stateDiffs, String text) {
      this.passed = passed;
      this.traceExactMatch = traceExactMatch;
      this.stateExactMatch = stateExactMatch;
      this.semanticDiffs = semanticDiffs;
      this.rawHashOnlyDiffs = rawHashOnlyDiffs;
      this.stateDiffs = stateDiffs;
      this.text = text;
    }
  }

  /**
   * A crossplay candidate runs free (no step port), so it has no lockstep tick axis: drop the
   * t= ticks of both traces and compare content and order. WireFreeCompare reports the timing.
   */
  public static String withoutTicks(String trace) {
    return trace.replaceAll(" t=\\d+ raw_sha256=", " raw_sha256=");
  }

  static boolean candidate(String label, Path out, String tag, WireEvidence.Frozen frozen,
      WireRunner.SessionRun run, boolean stepped) throws Exception {
    Path record = out.resolve(tag + "-record");
    WireEvidence.writeRecord(record, run);
    Report report = candidateReport(label, frozen, run, stepped);
    Files.writeString((stepped ? record : out).resolve("diff-report.txt"), report.text, StandardCharsets.UTF_8);
    System.out.print(report.text);
    return report.passed;
  }

  static Report candidateReport(String label, WireEvidence.Frozen frozen, WireRunner.SessionRun run,
      boolean stepped) {
    String trace = run.norm().traceText;
    return compare(label, stepped ? frozen.trace() : withoutTicks(frozen.trace()),
        stepped ? trace : withoutTicks(trace), frozen.state(), run.clientState(), run.proxyErrors());
  }

  public static Report compare(String label, String expectedTrace, String actualTrace,
      String expectedState, String actualState, List<String> proxyErrors) {
    List<String> expT = lines(expectedTrace);
    List<String> actT = lines(actualTrace);
    List<String> expS = lines(expectedState);
    List<String> actS = lines(actualState);

    int semanticDiffs = 0;
    int rawHashOnlyDiffs = 0;
    List<String> traceDetails = new ArrayList<>();
    int maxT = Math.max(expT.size(), actT.size());
    for (int i = 0; i < maxT; i++) {
      String e = i < expT.size() ? expT.get(i) : "<EOF>";
      String a = i < actT.size() ? actT.get(i) : "<EOF>";
      if (e.equals(a)) {
        continue;
      }
      boolean hashOnly = stripRawHash(e).equals(stripRawHash(a));
      if (hashOnly) {
        rawHashOnlyDiffs++;
        if (traceDetails.size() < MAX_REPORTED_DIFFS) {
          traceDetails.add("  [RAW_HASH_ONLY line " + (i + 1) + "] " + stripRawHash(e)
              + "\n    expected=" + rawHashOf(e) + "\n    actual  =" + rawHashOf(a));
        }
      } else {
        semanticDiffs++;
        if (traceDetails.size() < MAX_REPORTED_DIFFS) {
          traceDetails.add("  [SEMANTIC_DIFF line " + (i + 1) + "]\n"
              + "    expected: " + e + "\n    actual  : " + a);
        }
      }
    }

    int stateDiffs = 0;
    List<String> stateDetails = new ArrayList<>();
    int maxS = Math.max(expS.size(), actS.size());
    for (int i = 0; i < maxS; i++) {
      String e = i < expS.size() ? expS.get(i) : "<EOF>";
      String a = i < actS.size() ? actS.get(i) : "<EOF>";
      if (!e.equals(a)) {
        stateDiffs++;
        stateDetails.add("  [STATE_DIFF line " + (i + 1) + "]\n"
            + "    expected: " + e + "\n    actual  : " + a);
      }
    }

    boolean traceExact = expectedTrace.equals(actualTrace);
    boolean stateExact = expectedState.equals(actualState);
    boolean passed = traceExact && stateExact && proxyErrors.isEmpty();

    StringBuilder sb = new StringBuilder();
    sb.append("wire-diff 1\n");
    sb.append("target ").append(label).append('\n');
    sb.append("status ").append(passed ? "PASS" : "FAIL").append('\n');
    sb.append("trace_exact_match ").append(traceExact).append('\n');
    sb.append("state_exact_match ").append(stateExact).append('\n');
    sb.append("expected_trace_lines ").append(expT.size()).append('\n');
    sb.append("actual_trace_lines ").append(actT.size()).append('\n');
    sb.append("semantic_diffs ").append(semanticDiffs).append('\n');
    sb.append("raw_hash_only_diffs ").append(rawHashOnlyDiffs).append('\n');
    sb.append("state_diffs ").append(stateDiffs).append('\n');
    sb.append("proxy_errors ").append(proxyErrors.size()).append('\n');
    if (!proxyErrors.isEmpty()) {
      sb.append("errors:\n");
      for (String err : proxyErrors) {
        sb.append("  ").append(err).append('\n');
      }
    }
    if (!stateDetails.isEmpty()) {
      sb.append("client_state_diffs:\n");
      for (String d : stateDetails) {
        sb.append(d).append('\n');
      }
    }
    if (!traceDetails.isEmpty()) {
      sb.append("trace_diffs (showing up to ").append(MAX_REPORTED_DIFFS).append("):\n");
      for (String d : traceDetails) {
        sb.append(d).append('\n');
      }
    }
    return new Report(passed, traceExact, stateExact, semanticDiffs, rawHashOnlyDiffs,
        stateDiffs, sb.toString());
  }

  private static List<String> lines(String text) {
    if (text == null || text.isEmpty()) {
      return List.of();
    }
    return text.lines().toList();
  }

  private static String stripRawHash(String line) {
    int idx = line.indexOf(" raw_sha256=");
    return idx >= 0 ? line.substring(0, idx) : line;
  }

  private static String rawHashOf(String line) {
    int idx = line.indexOf(" raw_sha256=");
    return idx >= 0 ? line.substring(idx + " raw_sha256=".length()) : "-";
  }
  static void requireIdenticalPair(Path outDir, WireRunner.SessionRun r1, WireRunner.SessionRun r2) throws Exception {
    if (!r1.proxyErrors().isEmpty() || !r2.proxyErrors().isEmpty()) {
      throw new IllegalStateException("proxy errors: r1=" + r1.proxyErrors()
          + " r2=" + r2.proxyErrors());
    }
    if (!r1.norm().traceText.equals(r2.norm().traceText) || !r1.clientState().equals(r2.clientState())) {
      WireDiff.Report diff = WireDiff.compare("run1-vs-run2", r1.norm().traceText,
          r2.norm().traceText, r1.clientState(), r2.clientState(), List.of());
      Path diffFile = outDir.resolve("nondeterminism-diff.txt");
      Files.writeString(diffFile, diff.text, StandardCharsets.UTF_8);
      System.err.print(diff.text);
      throw new IllegalStateException("repeated runs diverged; see " + diffFile);
    }
  }

}
