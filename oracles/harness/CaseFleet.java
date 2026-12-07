import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * The fleet: cases of many entries spread over workers through a {@link CaseQueue} and the shared
 * {@link CaseCache}, on the store {@link CaseStore#ENV} names (a directory, or a GCS prefix for spot VMs).
 *
 * <pre>
 * java gate/Gate.java --fleet enqueue RUN ENTRY...   # coordinator: tasks not yet passing, fail-first, longest first
 * java gate/Gate.java --fleet work RUN               # worker: claim, run, record, until every task is done
 * java gate/Gate.java --fleet status RUN             # done, leased and waiting tasks
 * java gate/Gate.java --fleet collect RUN            # coordinator: record every done task in the local ledgers
 * </pre>
 *
 * <p>A worker runs each claimed batch (up to {@code WORLDLINE_FLEET_BATCH} cases of one entry, default 4)
 * through the entry's own qualify command with {@code WORLDLINE_CASE_ONLY} (or {@code WORLDLINE_QUALIFY_ONLY}
 * for protocol), so the oracle's ledger, isolated retries and cache publication apply unchanged. It then
 * writes each case's ledger line to the queue; a line whose key is not the task's key is written as a FAIL,
 * so a worker on another tree or JDK can never pass a case. {@code collect} records a line only when its key
 * is the case's current key here.
 */
final class CaseFleet {
  static final String PROTOCOL = "vanilla/protocol";

  /** Runs one batch of cases of one entry; returns the command's exit. */
  interface Executor {
    int run(String entry, List<String> caseIds) throws Exception;
  }

  /** The ledger entry a batch left for a case, or null. */
  interface Results {
    CaseLedger.Entry get(String entry, String caseId) throws Exception;
  }

  private final CaseQueue queue;
  private final String worker;
  private final LongSupplier clock;
  private final long ttl;

  CaseFleet(CaseQueue queue, String worker, LongSupplier clock, long ttlMillis) {
    this.queue = queue;
    this.worker = worker;
    this.clock = clock;
    this.ttl = ttlMillis;
  }

  /**
   * Works until every task is done: claims up to {@code batch} tasks of one entry in run order, runs them while
   * renewing their leases, and finishes each with its ledger line. Waits {@code pollMillis} when every open
   * task is leased by a live worker. Returns the number of tasks this worker finished.
   */
  int work(Executor executor, Results results, int batch, long pollMillis, String commit, String gameJdk)
      throws Exception {
    int finished = 0;
    while (true) {
      List<CaseQueue.Task> tasks = queue.tasks();
      Map<String, String> done = queue.done();
      if (done.keySet().containsAll(tasks.stream().map(CaseQueue.Task::id).toList())) return finished;
      List<CaseQueue.Lease> held = new ArrayList<>();
      for (CaseQueue.Task task : tasks) {
        if (held.size() >= batch || done.containsKey(task.id())) continue;
        if (!held.isEmpty() && !held.get(0).task().entry().equals(task.entry())) continue;
        CaseQueue.Lease lease = queue.claim(task, worker, clock.getAsLong(), ttl);
        if (lease != null) held.add(lease);
      }
      if (held.isEmpty()) {
        BoundedSleep.millis(pollMillis);
        continue;
      }
      finished += run(held, executor, results, commit, gameJdk);
    }
  }

  private int run(List<CaseQueue.Lease> held, Executor executor, Results results, String commit, String gameJdk)
      throws Exception {
    String entry = held.get(0).task().entry();
    ScheduledExecutorService renew = Executors.newSingleThreadScheduledExecutor();
    renew.scheduleAtFixedRate(() -> {
      for (CaseQueue.Lease lease : held)
        try {
          queue.renew(lease, clock.getAsLong(), ttl);
        } catch (Exception error) {
          System.err.println("fleet: renewing " + lease.task().id() + " failed: " + error.getMessage());
        }
    }, ttl / 3, ttl / 3, TimeUnit.MILLISECONDS);
    int exit;
    try {
      exit = executor.run(entry, held.stream().map(lease -> lease.task().caseId()).toList());
    } finally {
      renew.shutdownNow();
    }
    int finished = 0;
    for (CaseQueue.Lease lease : held) {
      CaseQueue.Task task = lease.task();
      CaseLedger.Entry entryLine = results.get(entry, task.caseId());
      if (entryLine == null || !entryLine.key().equals(task.key()))
        entryLine = new CaseLedger.Entry(task.caseId(), CaseLedger.FAIL, task.key(), commit, gameJdk,
            CaseLedger.now(), CaseLedger.FAIL, entryLine == null ? "no ledger entry; exit " + exit
                : "ran under key " + entryLine.key() + ", not the task key");
      if (queue.finish(task, entryLine.line())) finished++;
    }
    return finished;
  }

  /** The tasks of {@code cases} (case id to key) not yet passing here: last failures first, then longest. */
  static List<CaseQueue.Task> tasks(String entry, Map<String, String> keys, CaseLedger ledger, CaseCache cache,
      CaseDurations durations) {
    String suite = suite(entry);
    List<String> open = new ArrayList<>();
    keys.forEach((id, key) -> {
      if (CaseLedger.needsRun(ledger.get(id), key, false) && (cache == null || cache.lookup(suite, key, id) == null))
        open.add(id);
    });
    List<String> ordered = new CaseRun(suite, ledger, keys, "-", "-", false, null, durations, null).order(open);
    List<CaseQueue.Task> tasks = new ArrayList<>();
    for (String id : ordered)
      tasks.add(new CaseQueue.Task(CaseQueue.Task.id(entry, id), entry, id, keys.get(id),
          durations == null ? 0 : durations.millis(id, 0)));
    return tasks;
  }

  /** The cache suite of an entry: the name CaseSuiteRun and ProtocolQualify publish under. */
  static String suite(String entry) {
    return entry.equals(PROTOCOL) ? "protocol-b1.7.3" : entry.replace('/', '-');
  }

  /**
   * Records each done line in {@code ledger} when its key is the case's current key; returns how many were
   * recorded, and lists the others.
   */
  static int collect(String entry, Map<String, String> done, Map<String, String> keys, CaseLedger ledger)
      throws Exception {
    int recorded = 0;
    for (String line : done.values()) {
      CaseLedger.Entry result = CaseLedger.Entry.parse(line.endsWith("\n") ? line.substring(0, line.length() - 1)
          : line);
      if (!keys.containsKey(result.id())) continue;
      if (!result.key().equals(keys.get(result.id()))) {
        System.out.println("fleet: " + entry + " " + result.id() + " ran under another key; not recorded");
        continue;
      }
      ledger.record(result);
      recorded++;
    }
    return recorded;
  }

  /** The done lines of one entry, by task id. */
  static Map<String, String> doneOf(CaseQueue queue, String entry) throws Exception {
    Map<String, String> done = new LinkedHashMap<>();
    Map<String, String> all = queue.done();
    for (CaseQueue.Task task : queue.tasks())
      if (task.entry().equals(entry) && all.containsKey(task.id())) done.put(task.id(), all.get(task.id()));
    return done;
  }

  static String hostName() {
    try {
      return new String(new ProcessBuilder("hostname").start().getInputStream().readAllBytes(),
          StandardCharsets.UTF_8).strip() + "-" + ProcessHandle.current().pid();
    } catch (Exception error) {
      return "worker-" + ProcessHandle.current().pid();
    }
  }

  static Path root() {
    return Path.of("").toAbsolutePath().normalize();
  }
}
