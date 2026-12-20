import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Runs the cases of one suite against its {@link CaseLedger}: skips each case that holds a PASS under its
 * current key, takes a PASS from the shared {@link CaseCache} when one holds the same key, runs the rest
 * (last failures first, then longest first), records each case the moment it finishes, then replays each
 * failed case alone up to {@code retries} more times and records it PASS, FLAKY or FAIL.
 *
 * <p>The case work is the caller's: a {@link Single} runs one case alone and is used for retries; an
 * optional {@link Batch} runs the first pass (for an oracle that runs several cases at once). A case that
 * throws counts as a failed attempt with the exception's message. With {@code records} false nothing is
 * written (a compile-only run, or a game JDK that records no evidence).
 */
final class CaseRun {
  /** One attempt of one case: PASS or FAIL, the failure detail, and its wall time ({@code -1} unknown). */
  record Attempt(String id, String result, String detail, long millis) {
    Attempt {
      if (!result.equals(CaseLedger.PASS) && !result.equals(CaseLedger.FAIL))
        throw new IllegalArgumentException("an attempt is PASS or FAIL: " + result);
    }
  }

  interface Single {
    Attempt run(String id) throws Exception;
  }

  interface Batch {
    void run(List<String> ids, Consumer<Attempt> finished) throws Exception;
  }

  private final String suite;
  private final CaseLedger ledger;
  private final Map<String, String> keys;
  private final String commit, gameJdk;
  private final boolean records;
  private final CaseEvents events;
  private final CaseDurations durations;
  private final CaseCache cache;
  private final Map<String, String> rekeyed = new java.util.concurrent.ConcurrentHashMap<>();
  private Path root;
  private CaseDependencies dependencies;
  private List<String> inputPaths;
  private java.util.function.Function<String, String> rekey;
  private Map<String, String> sources;
  private CaseSides sides;

  CaseRun(String suite, CaseLedger ledger, Map<String, String> keys, String commit, String gameJdk,
      boolean records, CaseEvents events, CaseDurations durations, CaseCache cache) {
    this.suite = suite;
    this.ledger = ledger;
    this.keys = keys;
    this.commit = commit;
    this.gameJdk = gameJdk;
    this.records = records;
    this.events = events == null ? CaseEvents.NONE : events;
    this.durations = durations;
    this.cache = cache;
  }

  /**
   * Records the sources each passing attempt loads ({@link CaseDependencies}): every game JVM of the attempt
   * logs its class loading, the runner JVM's own log ({@code WORLDLINE_RUNNER_CLASS_LOG}) joins them, and the
   * case is recorded under its new, narrowed key from {@code rekey}. Without the runner log nothing is recorded.
   */
  void recordDependencies(Path root, CaseDependencies dependencies, List<String> inputPaths,
      java.util.function.Function<String, String> rekey) {
    this.root = root;
    this.dependencies = dependencies;
    this.inputPaths = inputPaths;
    this.rekey = rekey;
  }

  /** Runs the first attempt of a case on its side under test alone when only one twin's inputs changed. */
  void sides(CaseSides sides) {
    this.sides = sides;
  }

  /** The cases of {@code selected} a run replays: all with {@code force}, else those without a current PASS. */
  List<String> pending(List<String> selected, boolean force) {
    List<String> pending = new ArrayList<>();
    for (String id : selected) {
      if (CaseLedger.needsRun(ledger.get(id), keys.get(id), force)) pending.add(id);
      else events.emit("skip", "case", id, "reason", "current PASS");
    }
    return pending;
  }

  /** Fail-first order: cases whose last entry failed or was flaky, then the rest; longest first in each. */
  List<String> order(List<String> ids) {
    List<String> ordered = durations == null ? new ArrayList<>(ids)
        : durations.longestFirst(ids, id -> id, id -> 0L);
    ordered.sort(Comparator.comparingInt(id -> {
      CaseLedger.Entry entry = ledger.get(id);
      return entry != null && !entry.result().equals(CaseLedger.PASS) ? 0 : 1;
    }));
    return ordered;
  }

  /** Runs {@code pending} in fail-first order; returns each case's final result. */
  Map<String, String> run(List<String> pending, Batch batch, Single single, int retries) throws Exception {
    Map<String, String> results = new LinkedHashMap<>();
    List<String> toRun = new ArrayList<>();
    for (String id : order(pending)) {
      CaseLedger.Entry cached = cache == null || keys.get(id) == null ? null : cache.lookup(suite, keys.get(id), id);
      if (cached == null) {
        toRun.add(id);
        continue;
      }
      results.put(id, CaseLedger.PASS);
      if (records) ledger.record(cached);
      events.emit("cached", "case", id, "commit", cached.commit());
    }
    Map<String, List<String>> attempts = new LinkedHashMap<>();
    Map<String, String> details = new LinkedHashMap<>();
    Consumer<Attempt> finished = attempt -> {
      synchronized (attempts) {
        attempts.put(attempt.id(), new ArrayList<>(List.of(attempt.result())));
        details.put(attempt.id(), attempt.detail());
      }
      finish(attempt, List.of(attempt.result()), attempt.detail());
    };
    if (!toRun.isEmpty()) {
      if (batch != null) batch.run(toRun, finished);
      else for (String id : toRun) finished.accept(first(single, id));
    }
    for (String id : toRun) {
      List<String> tried = attempts.get(id);
      if (tried == null) throw new IllegalStateException(suite + ": the first pass never finished " + id);
      String last = details.get(id);
      while (!tried.contains(CaseLedger.PASS) && tried.size() <= retries) {
        events.emit("retry", "case", id, "attempt", tried.size() + 1);
        Attempt again = attempt(single, id);
        System.out.println(suite + ": retry " + tried.size() + " of " + id + " " + again.result());
        tried.add(again.result());
        events.emit("attempt", "case", id, "attempt", tried.size(), "result", again.result(), "millis",
            again.millis(), "detail", again.detail());
        if (!again.result().equals(CaseLedger.PASS)) last = again.detail();
        if (durations != null && again.millis() >= 0) durations.record(id, again.millis());
      }
      String result = CaseLedger.classify(tried);
      results.put(id, result);
      if (tried.size() > 1) record(id, tried, last);
      events.emit("classified", "case", id, "result", result, "attempts", String.join(",", tried));
    }
    return results;
  }

  private void finish(Attempt attempt, List<String> tried, String detail) {
    events.emit("finish", "case", attempt.id(), "result", attempt.result(), "millis", attempt.millis(),
        "detail", detail);
    try {
      if (durations != null && attempt.millis() >= 0) durations.record(attempt.id(), attempt.millis());
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
    record(attempt.id(), tried, detail);
  }

  private void record(String id, List<String> tried, String detail) {
    String result = CaseLedger.classify(tried);
    CaseLedger.Entry entry = new CaseLedger.Entry(id, result, rekeyed.getOrDefault(id, keys.get(id)), commit,
        gameJdk, CaseLedger.now(),
        String.join(",", tried), result.equals(CaseLedger.PASS) ? "" : detail);
    try {
      if (records) ledger.record(entry);
      if (records && cache != null && result.equals(CaseLedger.PASS)) cache.publish(suite, entry);
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  /** A first attempt: on the side under test alone when {@link CaseSides} plans one; both twins otherwise. */
  Attempt first(Single single, String id) {
    String side = sides == null ? null : sides.plan(id);
    if (side != null) {
      events.emit("side", "case", id, "side", side);
      VerifyMode.sides(side);
    }
    try {
      Attempt attempt = attempt(single, id);
      if (sides != null && attempt.result().equals(CaseLedger.PASS)) sides.passed(id, side);
      return attempt;
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    } finally {
      if (side != null) VerifyMode.sides();
    }
  }

  /** One isolated attempt; an exception is a failed attempt. */
  Attempt attempt(Single single, String id) {
    events.emit("start", "case", id);
    long started = System.nanoTime();
    Path logs = null;
    try {
      if (dependencies != null) {
        logs = root.resolve(".worldline/class-logs").resolve(suite).resolve(id.replaceAll("[^A-Za-z0-9.+-]", "-"));
        if (java.nio.file.Files.exists(logs)) SafeTreeDelete.delete(logs);
        java.nio.file.Files.createDirectories(logs);
        JvmThroughput.classLogs(logs);
      }
      Attempt attempt = single.run(id);
      if (!attempt.id().equals(id)) throw new IllegalStateException("attempt of " + id + " reports " + attempt.id());
      if (logs != null && attempt.result().equals(CaseLedger.PASS)) dependencies(id, logs);
      return attempt.millis() >= 0 ? attempt
          : new Attempt(id, attempt.result(), attempt.detail(), (System.nanoTime() - started) / 1_000_000);
    } catch (Exception error) {
      String message = error.getMessage() == null ? error.toString() : error.getMessage();
      System.out.println(suite + ": " + id + " FAIL: " + message);
      return new Attempt(id, CaseLedger.FAIL, message, (System.nanoTime() - started) / 1_000_000);
    } finally {
      if (logs != null) JvmThroughput.classLogs(null);
    }
  }

  /** Records the case's loaded sources and its narrowed key; skipped (with a note) without the runner log. */
  private void dependencies(String id, Path logs) throws Exception {
    String runnerLog = System.getenv("WORLDLINE_RUNNER_CLASS_LOG");
    List<Path> files = new ArrayList<>();
    try (var list = java.nio.file.Files.list(logs)) {
      list.filter(java.nio.file.Files::isRegularFile).sorted().forEach(files::add);
    }
    if (runnerLog == null || !java.nio.file.Files.isRegularFile(Path.of(runnerLog)) || files.isEmpty()) {
      System.out.println(suite + ": " + id + " dependencies not recorded: no runner or game class-load log");
      return;
    }
    files.add(Path.of(runnerLog));
    synchronized (dependencies) {
      if (sources == null) {
        sources = new java.util.TreeMap<>();
        for (String path : new CaseKeys(root, null).list(inputPaths, true))
          if (path.endsWith(".java") && java.nio.file.Files.isRegularFile(root.resolve(path)))
            sources.put(path, java.nio.file.Files.readString(root.resolve(path)));
      }
      dependencies.record(id, files, sources);
    }
    rekeyed.put(id, rekey.apply(id));
    events.emit("dependencies", "case", id, "sources", dependencies.of(id).size());
  }

  /** A first pass that runs up to {@code threads} isolated attempts at once, each on its own pool thread. */
  Batch parallel(Single single, int threads) {
    return (ids, finished) -> {
      java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(threads);
      try {
        List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
        for (String id : ids) futures.add(pool.submit(() -> finished.accept(first(single, id))));
        for (java.util.concurrent.Future<?> future : futures) future.get();
      } finally {
        pool.shutdownNow();
      }
    };
  }

  /** {@code WORLDLINE_CASE_RETRIES}, 0 to 5, default 2: how often a failed case is replayed alone. */
  static int retries(String variable) {
    String raw = System.getenv(variable);
    int value = raw == null || raw.isBlank() ? 2 : Integer.parseInt(raw.trim());
    if (value < 0 || value > 5) throw new IllegalArgumentException(variable + " must be 0 to 5");
    return value;
  }

  /** The suite's durations file; harmless when absent. */
  static CaseDurations durations(Path root, String suite) throws IOException {
    return new CaseDurations(root, suite.replaceAll("[^A-Za-z0-9.+-]", "-"));
  }
}
