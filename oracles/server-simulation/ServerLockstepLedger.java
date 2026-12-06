import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The case ledger of the server lockstep ({@link CaseSuiteRun}): {@code verify} and {@code verify-VARIANT}
 * record each script as it finishes in {@code ledger.tsv} beside the entry's PIN, skip scripts that hold a PASS
 * under their current key, keep running after a mismatch, and replay a failed script alone to tell FLAKY from
 * FAIL. The verify receipt is written only when the whole case list is sealed. Fast mode and coverage runs keep
 * the plain loop.
 *
 * <p>A script's key covers its own files, the entry's producers and PIN, the lockstep sources and the harness
 * sources they reach, the game JDK, and for a variant its line of {@code traces.sha256}.
 */
final class ServerLockstepLedger {
  /** Runs one script; returns null when it passed, else why it failed (an exception fails it too). */
  interface Check {
    String run(String name, Path script) throws Exception;
  }

  /** A ledger verify's result: the run, every case's frozen hash, and the failure message or null. */
  record Outcome(CaseSuiteRun.Outcome run, Map<String, String> frozen, String failure) {
    boolean sealed() {
      return run.seal().sealed();
    }

    /** The receipt's cases: the hashes this run checked, and the frozen hash of every case it skipped. */
    Map<String, String> withFrozen(Map<String, String> checked) {
      Map<String, String> cases = new TreeMap<>(frozen);
      cases.putAll(checked);
      return cases;
    }

    /** The cases that ended PASS or FLAKY: their last attempt matched. */
    List<String> matched() {
      List<String> ids = new ArrayList<>();
      run.results().forEach((id, result) -> { if (!result.equals(CaseLedger.FAIL)) ids.add(id); });
      return ids;
    }
  }

  private ServerLockstepLedger() {
  }

  static boolean applies() {
    return !VerifyMode.fast() && !ServerLockstepCoverage.enabled();
  }

  /** The lockstep's own sources and the harness sources they reach. */
  static List<String> closure(Path root) throws Exception {
    return ManifestCaseKeys.serverClosure(root);
  }

  /**
   * Verifies the cases of manifest entry {@code entry}, by case name. With {@code keyed}, {@code variantFrozen}
   * holds a variant's frozen hashes by case name, which also enter each case's key; otherwise each case's
   * hash is its own {@code NAME.sha256}.
   */
  static Outcome verify(Path root, String entry, Map<String, Path> byId, Map<String, String> variantFrozen,
      boolean keyed, TwinJava twin, int threads, Check check) throws Exception {
    Map<String, String> frozen = new LinkedHashMap<>(variantFrozen);
    List<ManifestCaseKeys.Case> cases = new ArrayList<>();
    for (Map.Entry<String, Path> item : byId.entrySet()) {
      String id = item.getKey();
      Path script = item.getValue();
      String relative = root.relativize(script).toString().replace('\\', '/');
      Path sha = script.resolveSibling(ServerLockstep.stem(script) + ".sha256");
      if (!keyed && Files.isRegularFile(sha)) frozen.put(id, Files.readString(sha, StandardCharsets.UTF_8).trim());
      cases.add(new ManifestCaseKeys.Case(id, List.of(relative.substring(0, relative.length() - 7)),
          keyed && frozen.containsKey(id) ? Map.of("frozen", frozen.get(id)) : Map.of()));
    }
    CaseSuiteRun.Outcome run = CaseSuiteRun.run(root, entry, cases, closure(root), frozen, twin.version(),
        twin.recordsEvidence(), threads, id -> {
          String failure = check.run(id, byId.get(id));
          return new CaseRun.Attempt(id, failure == null ? CaseLedger.PASS : CaseLedger.FAIL,
              failure == null ? "" : failure, -1);
        });
    List<String> bad = new ArrayList<>();
    run.results().forEach((id, result) -> { if (!result.equals(CaseLedger.PASS)) bad.add(id + " " + result); });
    return new Outcome(run, frozen, bad.isEmpty() ? null : entry + ": " + bad.size() + " case(s) did not pass: "
        + bad + "; the ledger keeps every other case, rerun only these");
  }
}
