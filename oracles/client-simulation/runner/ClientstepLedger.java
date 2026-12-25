import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The case ledger of the client lockstep ({@link CaseSuiteRun}): {@code verify}, {@code connect-verify} and
 * {@code verify-VARIANT} record each script as it finishes in {@code ledger.tsv} beside the entry's PIN, skip
 * scripts that hold a PASS under their current key, and replay a failed script alone to tell FLAKY from FAIL.
 * The verify receipt is written only when the whole case list is sealed, and then lists every case's frozen
 * hash. Fast mode and coverage runs keep the plain loop.
 *
 * <p>A script's key covers its own files ({@code NAME.script}, {@code .sha256}, {@code .trace}, {@code .net}),
 * the entry's producers and PIN, the runner and the harness sources it reaches, the game JDK, and for a
 * variant its line of {@code traces.sha256}. Connect cases are named {@code connect/NAME}.
 */
final class ClientstepLedger {
  /** Runs one script; returns null when it passed, else why it failed. */
  interface Check {
    String run(String name, Path script) throws Exception;
  }

  /** What a Java 8 or 21 process prints when the host denies it a thread. */
  static final String REFUSED = "java.lang.OutOfMemoryError: unable to create";
  static final long RETRY_MILLIS = 20_000;
  /** How often each case started again after a refusal; the receipt names them ({@link #restarts}). */
  private static final Map<String, Integer> RESTARTS = new java.util.concurrent.ConcurrentSkipListMap<>();

  private ClientstepLedger() {
  }

  static boolean applies(ClientstepWorkspace w) {
    return !VerifyMode.fast() && !w.coverage;
  }

  /** The harness sources the client runner reaches, and the runner itself. */
  static List<String> closure(Path root) throws Exception {
    return CaseSelection.clientClosure(root);
  }

  /**
   * Verifies {@code scripts} of manifest entry {@code entry} through the ledger. {@code frozen} names each
   * case's frozen hash; with {@code keyed} it also enters each case's key (a variant's line of
   * {@code traces.sha256}, which is no file of the case). Returns the outcome; the caller fails the run unless
   * every selected case passed.
   */
  static CaseSuiteRun.Outcome verify(ClientstepWorkspace w, String entry, String prefix, Map<String, Path> scripts,
      Map<String, String> frozen, boolean keyed, Check check) throws Exception {
    Map<String, Path> byId = new LinkedHashMap<>();
    Map<String, String> names = new LinkedHashMap<>();
    List<ManifestCaseKeys.Case> cases = new ArrayList<>();
    Map<String, String> frozenById = new LinkedHashMap<>();
    for (Map.Entry<String, Path> item : scripts.entrySet()) {
      String name = item.getKey(), id = prefix + name;
      Path script = item.getValue();
      names.put(id, name);
      String relative = w.root.relativize(script).toString().replace('\\', '/');
      byId.put(id, script);
      Map<String, String> values = keyed && frozen.containsKey(name) ? Map.of("frozen", frozen.get(name)) : Map.of();
      cases.add(new ManifestCaseKeys.Case(id, List.of(relative.substring(0, relative.length() - 7)), values));
      if (frozen.containsKey(name)) frozenById.put(id, frozen.get(name));
    }
    CaseRun.Single single = id -> {
      String failure = check.run(names.get(id), byId.get(id));
      return new CaseRun.Attempt(id, failure == null ? CaseLedger.PASS : CaseLedger.FAIL,
          failure == null ? "" : failure, -1);
    };
    return CaseSuiteRun.run(w.root, entry, cases, closure(w.root), frozenById, w.twin.version(),
        w.twin.recordsEvidence(), parallel(), single);
  }

  /**
   * The scripts {@code WORLDLINE_CASE_ONLY} selects for a plain (fast) verify, by case id; every script when it
   * is unset. A freeze refuses it: a freeze rewrites the whole evidence list.
   */
  static List<Path> only(List<Path> scripts, String prefix, boolean freeze) {
    if (System.getenv("WORLDLINE_CASE_ONLY") == null)
      return scripts;
    ClientstepWorkspace.require(!freeze, "a freeze refuses WORLDLINE_CASE_ONLY");
    List<String> ids = new ArrayList<>();
    for (Path script : scripts)
      ids.add(prefix + ClientstepWorkspace.stem(script));
    List<String> selected = CaseSuiteRun.selected(ids);
    List<Path> kept = new ArrayList<>();
    for (Path script : scripts)
      if (selected.contains(prefix + ClientstepWorkspace.stem(script)))
        kept.add(script);
    return kept;
  }

  /** The cases run at once: {@link GameSlots#lockstepCases}. */
  static int parallel() {
    return GameSlots.lockstepCases(System.getenv("WORLDLINE_LOCKSTEP_PARALLEL"), GameSlots.slots());
  }

  /** Runs {@code check} on every script, up to {@link #parallel} at once; fails after the last one, naming each. */
  static void each(List<Path> scripts, Evidence check) throws Exception {
    var pool = java.util.concurrent.Executors.newFixedThreadPool(parallel());
    List<java.util.concurrent.Future<?>> running = new ArrayList<>();
    for (Path script : scripts)
      running.add(pool.submit(() -> { patient(script, check); return null; }));
    pool.shutdown();
    List<String> failures = new ArrayList<>();
    for (var result : running)
      try {
        result.get();
      } catch (java.util.concurrent.ExecutionException error) {
        failures.add(String.valueOf(error.getCause().getMessage()));
      }
    ClientstepWorkspace.require(failures.isEmpty(), String.join("; ", failures));
  }

  /**
   * Runs {@code check}; when the host refused a game process a thread, it plays the whole case again, twice at
   * most. The refusal comes from a crowded host and says nothing of the game; any other failure stands.
   */
  static void patient(Path script, Evidence check) throws Exception {
    for (int attempt = 1;; attempt++)
      try {
        check.run(script);
        return;
      } catch (IllegalStateException error) {
        if (attempt == 3 || !String.valueOf(error.getMessage()).contains(REFUSED)) throw error;
        RESTARTS.merge(ClientstepWorkspace.stem(script), 1, Integer::sum);
        System.out.println("client lockstep: the host refused a thread to " + script.getFileName()
            + "; playing the case again from the start (attempt " + (attempt + 1) + " of 3); " + host());
        BoundedSleep.millis(RETRY_MILLIS);
      }
  }

  /** The receipt's words for the cases that started again, or nothing when none did. */
  static String restarts() {
    return RESTARTS.isEmpty() ? "" : "; started again after a host thread refusal: " + RESTARTS;
  }

  /** The host's load, memory and process counts at a refusal, for whoever looks for its cause. */
  private static String host() {
    StringBuilder text = new StringBuilder(java.time.LocalTime.now().withNano(0).toString());
    for (String file : List.of("/proc/loadavg", "/proc/meminfo", "/proc/self/limits"))
      try {
        for (String line : Files.readAllLines(Path.of(file)))
          if (line.matches("[0-9].*|(MemFree|MemAvailable|SwapFree|Committed_AS|Max processes).*"))
            text.append(" | ").append(line.replaceAll("\\s+", " "));
      } catch (java.io.IOException absent) {
        text.append(" | no ").append(file);
      }
    return text.toString();
  }

  /** The scripts by name (their stem). */
  static Map<String, Path> byName(List<Path> scripts) {
    Map<String, Path> named = new LinkedHashMap<>();
    for (Path script : scripts)
      named.put(ClientstepWorkspace.stem(script), script);
    return named;
  }

  /** Each script's frozen hash from its {@code NAME.sha256}. */
  static Map<String, String> frozen(List<Path> scripts) throws Exception {
    Map<String, String> frozen = new LinkedHashMap<>();
    for (Path script : scripts) {
      Path file = script.resolveSibling(ClientstepWorkspace.stem(script) + ".sha256");
      if (Files.isRegularFile(file))
        frozen.put(ClientstepWorkspace.stem(script), Files.readString(file, StandardCharsets.UTF_8).trim());
    }
    return frozen;
  }

  /** Checks one evidence script; a divergence adds its name to the runner's differing list. */
  interface Evidence {
    void run(Path script) throws Exception;
  }

  /**
   * The ledger verify of a headless or connect evidence directory: each script runs through {@code check},
   * which reports a divergence by adding its name to {@code diffs}. Afterwards {@code diffs} lists the cases that did
   * not end PASS, a case that ended PASS leaves {@code differ}, and a sealed list adds every frozen hash to
   * {@code checked}. Returns whether the list is sealed.
   */
  static boolean evidence(ClientstepWorkspace w, String entry, String prefix, List<Path> scripts, Evidence check,
      List<String> diffs, Map<String, String> differ, Map<String, String> checked) throws Exception {
    Map<String, String> frozen = frozen(scripts);
    CaseSuiteRun.Outcome outcome = verify(w, entry, prefix, byName(scripts), frozen, false, (name, script) -> {
      diffs.remove(name); // a retry answers for itself
      check.run(script);
      return diffs.contains(name) ? "diverged from its frozen sha256" : null;
    });
    diffs.clear();
    outcome.results().forEach((id, result) -> {
      if (!result.equals(CaseLedger.PASS))
        diffs.add(id + " " + result);
      else
        differ.remove(id.substring(id.indexOf('/') + 1));
    });
    if (outcome.seal().sealed()) // every case passed under its key, so its trace hash is its frozen hash
      frozen.forEach(checked::putIfAbsent);
    return outcome.seal().sealed();
  }

  /** The failure message of an outcome's FLAKY and FAIL cases, or null when every selected case passed. */
  static String failures(String label, CaseSuiteRun.Outcome outcome) {
    List<String> bad = new ArrayList<>();
    outcome.results().forEach((id, result) -> {
      if (!result.equals(CaseLedger.PASS)) bad.add(id + " " + result);
    });
    return bad.isEmpty() ? null : label + ": " + bad.size() + " case(s) did not pass: " + bad
        + "; the ledger keeps every other case, rerun only these";
  }
}
