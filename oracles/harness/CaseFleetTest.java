import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Proves the fleet on a local store with fake case runners: run order, one claim per lease epoch, a preempted
 * worker that loses only its leased task, finished tasks never rerun, a key mismatch written as FAIL, collect
 * recording only current keys, and the spot VM plan's bounds. No game JVM or VM starts.
 */
public final class CaseFleetTest {
  private static final String A = "a".repeat(64), B = "b".repeat(64), C = "c".repeat(40);

  private CaseFleetTest() {
  }

  public static void main(String[] arguments) throws Exception {
    Path directory = Files.createTempDirectory("worldline-fleet-");
    try {
      CaseStore store = new CaseStore.Local(directory.resolve("store"));
      order(directory);
      leases(store);
      workers(store, directory);
      cloud(directory);
    } finally {
      SafeTreeDelete.delete(directory);
    }
    System.out.println("  case fleet self-test: passed");
  }

  /** Current passes and cached passes are not enqueued; the last failures come first, then the longest. */
  private static void order(Path directory) throws Exception {
    CaseLedger ledger = CaseLedger.load(directory.resolve("order/ledger.tsv"), "case", List.of());
    ledger.record(CaseLedgerTest.entry("done", "PASS", A, "PASS"));
    ledger.record(CaseLedgerTest.entry("broken", "FAIL", A, "FAIL"));
    CaseCache cache = new CaseCache(new CaseStore.Local(directory.resolve("order/cache")));
    cache.publish("vanilla-demo", CaseLedgerTest.entry("cached", "PASS", A.replace('a', 'd'), "PASS"));
    CaseDurations durations = CaseRun.durations(directory, "order");
    durations.record("long", 500);
    durations.record("short", 5);
    Map<String, String> keys = new LinkedHashMap<>();
    for (String id : List.of("short", "done", "cached", "long", "broken")) keys.put(id, id.equals("cached")
        ? A.replace('a', 'd') : A);
    List<CaseQueue.Task> tasks = CaseFleet.tasks("vanilla/demo", keys, ledger, cache, durations);
    CaseLedgerTest.require(tasks.stream().map(CaseQueue.Task::caseId).toList().equals(List.of("broken", "long",
        "short")) && tasks.get(1).estimate() == 500, "enqueue order drifted: " + tasks);
  }

  /** Each epoch is claimed once; a live lease blocks, an expired one is taken over and the old holder loses. */
  private static void leases(CaseStore store) throws Exception {
    CaseQueue queue = new CaseQueue(store, "leases");
    CaseQueue.Task task = new CaseQueue.Task("vanilla/demo/x", "vanilla/demo", "x", A, 0);
    queue.publish(List.of(task));
    queue.publish(List.of(task));
    CaseQueue.Lease first = queue.claim(task, "one", 0, 100);
    CaseLedgerTest.require(first != null && queue.claim(task, "two", 50, 100) == null, "a live lease was taken");
    CaseLedgerTest.require(queue.renew(first, 90, 100) && queue.claim(task, "two", 150, 100) == null,
        "a renewed lease expired");
    CaseQueue.Lease second = queue.claim(task, "two", 191, 100);
    CaseLedgerTest.require(second != null && second.epoch() == 2 && !queue.renew(first, 192, 100),
        "an expired lease was not taken over");
    CaseLedgerTest.require(queue.finish(task, "line") && !queue.finish(task, "other")
        && queue.claim(task, "three", 10_000, 100) == null, "a finished task was claimed again");
    try {
      queue.publish(List.of(task, task));
      throw new IllegalStateException("a run was published twice with other tasks");
    } catch (IllegalStateException expected) {
      CaseLedgerTest.require(expected.getMessage().contains("pick a new run name"), "wrong republish error");
    }
  }

  /** Three workers drain ten tasks while a preempted worker holds one lease that must expire first. */
  private static void workers(CaseStore store, Path directory) throws Exception {
    CaseQueue queue = new CaseQueue(store, "drain");
    List<CaseQueue.Task> tasks = new ArrayList<>();
    for (int index = 0; index < 10; index++)
      tasks.add(new CaseQueue.Task("vanilla/demo/c" + index, "vanilla/demo", "c" + index, A, 10 - index));
    queue.publish(tasks);
    // Only the abandoned lease should expire. Advancing once per concurrent batch
    // used to age live claims faster than their real-time renewal timer.
    AtomicLong clock = new AtomicLong(59_999);
    CaseLedgerTest.require(queue.claim(tasks.get(0), "preempted", 0, 60_000) != null, "no lease");
    Map<String, AtomicInteger> runs = new ConcurrentHashMap<>();
    Map<String, CaseLedger.Entry> results = new ConcurrentHashMap<>();
    CaseFleet.Executor executor = (entry, ids) -> {
      for (String id : ids) {
        runs.computeIfAbsent(id, name -> new AtomicInteger()).incrementAndGet();
        results.put(id, new CaseLedger.Entry(id, "PASS", id.equals("c9") ? B : A, C, "8", "t", "PASS", ""));
      }
      clock.compareAndSet(59_999, 60_000); // the first batch frees the abandoned task
      return 0;
    };
    List<Thread> threads = new ArrayList<>();
    AtomicInteger finished = new AtomicInteger();
    AtomicReference<Throwable> failure = new AtomicReference<>();
    for (int worker = 0; worker < 3; worker++) {
      String name = "w" + worker;
      threads.add(Thread.ofPlatform().start(() -> {
        try {
          finished.addAndGet(new CaseFleet(queue, name, clock::get, 60_000).work(executor,
              (entry, id) -> results.get(id), 2, 5, C, "8"));
        } catch (Throwable error) {
          failure.compareAndSet(null, error);
        }
      }));
    }
    for (Thread thread : threads) {
      thread.join(60_000);
      CaseLedgerTest.require(!thread.isAlive(), "fleet worker timed out");
    }
    if (failure.get() != null) throw new IllegalStateException("fleet worker failed", failure.get());
    Map<String, String> done = queue.done();
    CaseLedgerTest.require(done.size() == 10 && finished.get() == 10, "the queue did not drain: " + done.keySet());
    CaseLedgerTest.require(runs.values().stream().allMatch(count -> count.get() == 1) && runs.size() == 10,
        "a task ran twice or never: " + runs);
    CaseLedgerTest.require(done.get("vanilla/demo/c9").contains("\tFAIL\t" + A) && done.get("vanilla/demo/c9")
        .contains("not the task key"), "a key mismatch was not written as FAIL");
    CaseLedger ledger = CaseLedger.load(directory.resolve("collect/ledger.tsv"), "case", List.of());
    Map<String, String> keys = new LinkedHashMap<>();
    for (int index = 0; index < 10; index++) keys.put("c" + index, index == 3 ? B : A);
    int recorded = CaseFleet.collect("vanilla/demo", CaseFleet.doneOf(queue, "vanilla/demo"), keys, ledger);
    CaseLedgerTest.require(recorded == 9 && ledger.get("c3") == null && ledger.get("c9").result().equals("FAIL"),
        "collect recorded a stale key or dropped a case");
  }

  private static void cloud(Path directory) throws Exception {
    List<List<String>> plan = CaseFleetCloud.plan(directory, "r1", 3, 2, "us-central1-a", "c2d-highcpu-16", 4,
        "1.8.0_514-b01", "gs://bucket/fleet");
    List<String> create = plan.get(plan.size() - 1);
    CaseLedgerTest.require(plan.size() == 6 && create.contains("--provisioning-model=SPOT")
        && create.contains("--instance-termination-action=DELETE") && create.contains("--max-run-duration=7200s"),
        "the VM plan lost its spot or duration bounds: " + create);
    String script = CaseFleetCloud.startup();
    CaseLedgerTest.require(script.contains("trap done_vm EXIT") && script.contains("instances delete")
        && script.contains("--fleet work"), "the startup script does not delete its VM");
    try {
      CaseFleetCloud.plan(directory, "r1", 40, 2, "z", "m", 4, "8", "gs://b");
      throw new IllegalStateException("forty VMs were planned");
    } catch (IllegalArgumentException expected) {
      // refused
    }
  }
}
