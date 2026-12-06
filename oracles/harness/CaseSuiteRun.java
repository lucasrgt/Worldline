import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One ledger-backed verify of a manifest entry's cases ({@link ManifestCaseKeys}, {@link CaseRun}): the static
 * preflight, the case keys, the skip of current passes, the run with isolated retries, and the seal of every
 * case of the suite against the ledger.
 *
 * <p>{@code WORLDLINE_CASE_ONLY} (a regex over case ids) narrows the cases a run may replay; only their
 * ledger entries change, and the seal still states every case. {@code WORLDLINE_CASE_FORCE=1} replays
 * current passes too. {@code WORLDLINE_CASE_RETRIES} (0 to 5, default 2) sets the isolated retries.
 */
final class CaseSuiteRun {
  /** The run's final results by case, the cases skipped as current passes, and the suite's seal. */
  record Outcome(Map<String, String> results, List<String> skipped, CaseLedger.Seal seal, Map<String, String> keys) {
    /** True when every selected case holds a current PASS: none ran into FLAKY or FAIL. */
    boolean selectedPass() {
      return results.values().stream().allMatch(CaseLedger.PASS::equals);
    }
  }

  private CaseSuiteRun() {
  }

  /** The case ids {@code WORLDLINE_CASE_ONLY} selects from {@code all}; throws when it selects none. */
  static List<String> selected(List<String> all) {
    String only = System.getenv().getOrDefault("WORLDLINE_CASE_ONLY", ".*");
    List<String> selected = all.stream().filter(id -> id.matches(only)).toList();
    if (selected.isEmpty()) throw new IllegalStateException("WORLDLINE_CASE_ONLY selects no cases: " + only);
    return selected;
  }

  /**
   * Runs the selected cases of {@code cases}, up to {@code threads} at once in the first pass; {@code frozen}
   * (case to frozen hash, or null) feeds the preflight. A run with {@code records} false replays every
   * selected case and writes nothing.
   */
  static Outcome run(Path root, String entry, List<ManifestCaseKeys.Case> cases, List<String> closure,
      Map<String, String> frozen, String gameJdk, boolean records, int threads, CaseRun.Single single)
      throws Exception {
    ManifestCaseKeys manifest = new ManifestCaseKeys(root, entry);
    manifest.requirePreflight(cases, closure, frozen);
    CaseLedger ledger = manifest.ledger();
    CaseDependencies dependencies = CaseDependencies.load(ledger.file());
    Map<String, String> keys = manifest.keys(cases, closure, gameJdk, dependencies);
    List<String> all = new ArrayList<>(keys.keySet()), selected = selected(all);
    String suite = entry.replace('/', '-');
    CaseEvents events = CaseEvents.of(root, suite);
    CaseRun run = new CaseRun(suite, ledger, keys, CaseLedger.head(root), gameJdk, records, events,
        CaseRun.durations(root, suite), records ? CaseCache.configured(root) : null);
    if (records && CaseDependencies.recording()) {
      Map<String, ManifestCaseKeys.Case> byId = new LinkedHashMap<>();
      cases.forEach(item -> byId.put(item.id(), item));
      run.recordDependencies(root, dependencies, manifest.inputs(closure), id -> {
        try {
          return manifest.keys(List.of(byId.get(id)), closure, gameJdk, dependencies).get(id);
        } catch (Exception error) {
          throw new IllegalStateException(error);
        }
      });
    }
    boolean twins = entry.startsWith("vanilla/") || entry.contains("/vanilla/"); // a variant runs one twin
    if (records && twins && CaseSides.enabled() && !CaseDependencies.recording())
      run.sides(new CaseSides(ledger.file(), manifest.sideKeys(cases, closure, gameJdk, dependencies, "official"),
          manifest.sideKeys(cases, closure, gameJdk, dependencies, "mapped"), CaseLedger.head(root), gameJdk));
    boolean force = !records || "1".equals(System.getenv("WORLDLINE_CASE_FORCE"));
    List<String> pending = run.pending(selected, force);
    List<String> skipped = selected.stream().filter(id -> !pending.contains(id)).toList();
    System.out.println(entry + ": " + selected.size() + " of " + all.size() + " cases selected, " + skipped.size()
        + " already pass under their current key, " + pending.size() + " to run");
    Map<String, String> results = new LinkedHashMap<>();
    if (!pending.isEmpty())
      results.putAll(run.run(pending, threads > 1 ? run.parallel(single, threads) : null, single,
          CaseRun.retries("WORLDLINE_CASE_RETRIES")));
    CaseLedger.Seal seal = CaseLedger.seal(all, keys, ledger.entries());
    events.emit("seal", "cases", seal.cases(), "passed", seal.passed(), "flaky", seal.flaky(), "failed",
        seal.failed(), "stale", seal.stale(), "missing", seal.missing(), "sealed", seal.sealed());
    if (records) System.out.println(entry + " ledger: " + seal.summary());
    return new Outcome(results, skipped, seal, keys);
  }
}
