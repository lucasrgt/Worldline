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

  /** One vanilla evidence script: its result line, or an exception. */
  interface Evidence {
    String run(Path script) throws Exception;
  }

  /** The scripts {@code WORLDLINE_CASE_ONLY} selects for a plain (fast) verify; all of them otherwise. */
  static List<Path> only(List<Path> scripts, String selector) {
    if (System.getenv("WORLDLINE_CASE_ONLY") == null || applies())
      return scripts;
    if (!selector.equals("verify")) throw new IllegalStateException("a freeze refuses WORLDLINE_CASE_ONLY");
    List<String> keep = CaseSuiteRun.selected(scripts.stream().map(ServerLockstep::stem).toList());
    return scripts.stream().filter(script -> keep.contains(ServerLockstep.stem(script))).toList();
  }

  /** {@code WORLDLINE_LOCKSTEP_PARALLEL}, 1 to 4 (coverage runs one script at a time). */
  static int parallel() {
    int parallel = Integer.parseInt(System.getenv().getOrDefault("WORLDLINE_LOCKSTEP_PARALLEL", "1"));
    if (parallel < 1 || parallel > 4) throw new IllegalStateException("WORLDLINE_LOCKSTEP_PARALLEL must be 1..4");
    if (parallel > 1 && ServerLockstepCoverage.enabled())
      throw new IllegalStateException("coverage runs one script at a time");
    return parallel;
  }

  /**
   * The ledger verify of the vanilla scripts, when it applies ({@code verify} in full mode; returns false
   * otherwise): up to {@code parallel} at once, each line printed as it finishes; a retry that matched clears
   * the first attempt's difference; the receipt only when sealed.
   */
  static boolean vanilla(ServerLockstep lockstep, Path root, String entry, String selector, List<Path> scripts,
      int parallel, Evidence evidence) throws Exception {
    if (!selector.equals("verify") || !applies())
      return false;
    Map<String, Path> byName = new LinkedHashMap<>();
    scripts.forEach(script -> byName.put(ServerLockstep.stem(script), script));
    Outcome outcome = verify(root, entry, byName, Map.of(), false, lockstep.twin(), parallel, (name, script) -> {
      System.out.print(evidence.run(script));
      return null;
    });
    outcome.matched().forEach(lockstep.differ::remove);
    ObservedHashes.write(root, entry, "verify", lockstep.twin().version(), lockstep.checked, lockstep.differ);
    if (outcome.failure() != null) throw new IllegalStateException(outcome.failure());
    if (lockstep.twin().recordsEvidence() && outcome.sealed())
      VerifyReceipt.write(root, entry, "verify", "4/4 MATCH", outcome.withFrozen(lockstep.checked));
    return true;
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
