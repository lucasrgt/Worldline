import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Proves the shared case ledger with fake case runners: the replay decision, flake classes, results written
 * as each case finishes, isolated retries, fail-first order, the shared cache, concurrent writers, subset
 * safety, the seal, generic keys and the event format. No game JVM starts.
 */
public final class CaseLedgerTest {
  private static final String A = "a".repeat(64), B = "b".repeat(64);
  private static final List<String> COMMENTS = List.of("# test ledger");

  private CaseLedgerTest() {
  }

  public static void main(String[] arguments) throws Exception {
    Path directory = Files.createTempDirectory("worldline-case-ledger-");
    try {
      keys();
      events();
      run(directory.resolve("run"));
      writers(directory.resolve("writers.tsv"));
      store(new CaseStore.Local(directory.resolve("store")));
    } finally {
      SafeTreeDelete.delete(directory);
    }
    System.out.println("  case ledger self-test: passed");
  }

  private static void keys() throws Exception {
    TreeMap<String, String> files = new TreeMap<>(Map.of("e/x.script", "1"));
    Map<String, String> fields = new LinkedHashMap<>(Map.of("shared", "s"));
    String base = CaseKeys.key("client", "x", fields, files);
    require(base.equals(CaseKeys.key("client", "x", new LinkedHashMap<>(fields), new TreeMap<>(files))), "unstable");
    require(!base.equals(CaseKeys.key("server", "x", fields, files)), "scheme is not keyed");
    require(!base.equals(CaseKeys.key("client", "y", fields, files)), "case id is not keyed");
    require(!base.equals(CaseKeys.key("client", "x", Map.of("shared", "t"), files)), "fields are not keyed");
    require(!base.equals(CaseKeys.key("client", "x", fields, new TreeMap<>(Map.of("e/x.script", "2")))),
        "own files are not keyed");
    require(CaseKeys.names("class A { B b; /* C */ String s = \"D\"; }").equals(Set.of("A", "B", "String")),
        "names read comments or strings");
  }

  private static void events() {
    Map<String, Object> values = new LinkedHashMap<>();
    values.put("case", "a\"b\\c\nd\u0001");
    values.put("millis", 12L);
    values.put("ok", true);
    require(CaseEvents.json(values).equals("{\"case\":\"a\\\"b\\\\c\\nd\\u0001\",\"millis\":12,\"ok\":true}"),
        "event JSON drifted: " + CaseEvents.json(values));
    require(CaseEvents.runId("round-7").equals("round-7") && CaseEvents.runId(" ").matches("\\d+-\\d+")
        && CaseEvents.runId(null).matches("\\d+-\\d+"), "run id drifted");
  }

  /** The events of the fake suite: each names its run, and each retried attempt leaves its own result. */
  private static void attemptEvents(Path directory) throws Exception {
    String mode = System.getenv().getOrDefault(CaseEvents.ENV, "file");
    if (mode.equals("off")) return;
    List<String> lines = Files.readAllLines(directory.resolve(".worldline/events/suite.jsonl"),
        StandardCharsets.UTF_8);
    require(lines.stream().allMatch(line -> line.matches("\\{\"ts\":\"[^\"]+\",\"run\":\"[^\"]+\",.*")),
        "an event names no run: " + lines);
    require(lines.stream().anyMatch(line -> line.contains(
        "\"event\":\"attempt\",\"case\":\"flaky\",\"attempt\":2,\"result\":\"PASS\"")), "no passing retry event");
    require(lines.stream().anyMatch(line -> line.contains("\"event\":\"attempt\",\"case\":\"fail\",\"attempt\":3,"
        + "\"result\":\"FAIL\"") && line.endsWith("\"detail\":\"differs 3\"}")), "no failing retry event: " + lines);
    require(lines.stream().anyMatch(line -> line.contains(
        "\"event\":\"classified\",\"case\":\"flaky\",\"result\":\"FLAKY\",\"attempts\":\"FAIL,PASS\"")),
        "no classification event");
  }

  /** A suite of six fake cases: pass, flaky, fail, throws, stale and a current pass that is skipped. */
  private static void run(Path directory) throws Exception {
    Path file = directory.resolve("ledger.tsv");
    CaseLedger ledger = CaseLedger.load(file, "case", COMMENTS);
    Map<String, String> keys = Map.of("pass", A, "flaky", A, "fail", A, "throws", A, "stale", B, "done", A);
    ledger.record(entry("done", "PASS", A, "PASS"));
    ledger.record(entry("stale", "PASS", A, "PASS"));
    ledger.record(entry("fail", "FAIL", A, "FAIL,FAIL,FAIL"));
    CaseCache cache = new CaseCache(new CaseStore.Local(directory.resolve("cache")));
    CaseDurations durations = CaseRun.durations(directory, "suite");
    durations.record("pass", 10);
    durations.record("stale", 99);
    CaseRun run = new CaseRun("suite", ledger, keys, "c".repeat(40), "21", true, CaseEvents.of(directory, "suite"),
        durations, cache);
    List<String> all = List.of("pass", "flaky", "fail", "throws", "stale", "done");
    List<String> pending = run.pending(all, false);
    require(pending.equals(List.of("pass", "flaky", "fail", "throws", "stale")), "skip drifted: " + pending);
    require(run.order(pending).equals(List.of("fail", "stale", "pass", "flaky", "throws")),
        "fail-first order drifted: " + run.order(pending));
    Map<String, AtomicInteger> calls = new ConcurrentHashMap<>();
    List<String> seenWhileRunning = new ArrayList<>();
    CaseRun.Single single = id -> {
      int call = calls.computeIfAbsent(id, key -> new AtomicInteger()).incrementAndGet();
      seenWhileRunning.add(id + ":" + CaseLedger.load(file, "case", COMMENTS).entries().size());
      if (id.equals("throws")) throw new IllegalStateException("boom");
      boolean pass = id.equals("pass") || id.equals("stale") || id.equals("flaky") && call == 2;
      return new CaseRun.Attempt(id, pass ? "PASS" : "FAIL", pass ? "" : "differs " + call, -1);
    };
    Map<String, String> results = run.run(pending, null, single, 2);
    require(results.equals(Map.of("pass", "PASS", "flaky", "FLAKY", "fail", "FAIL", "throws", "FAIL",
        "stale", "PASS")), "results drifted: " + results);
    attemptEvents(directory);
    require(calls.get("pass").get() == 1 && calls.get("flaky").get() == 2 && calls.get("fail").get() == 3
        && calls.get("throws").get() == 3 && !calls.containsKey("done"), "attempt counts drifted: " + calls);
    require(seenWhileRunning.get(3).equals("flaky:4"), "a finished case was not recorded at once: "
        + seenWhileRunning);
    Map<String, CaseLedger.Entry> stored = CaseLedger.load(file, "case", COMMENTS).entries();
    require(stored.get("flaky").attempts().equals("FAIL,PASS") && stored.get("flaky").detail().equals("differs 1"),
        "flaky entry drifted: " + stored.get("flaky"));
    require(stored.get("throws").detail().equals("boom") && stored.get("stale").key().equals(B),
        "fail or stale entry drifted");
    require(CaseLedger.seal(all, keys, stored).equals(new CaseLedger.Seal(6, 3, 1, 2, 0, 0)), "seal drifted");
    require(cache.lookup("suite", A, "pass") != null && cache.lookup("suite", A, "flaky") == null,
        "the cache holds something other than first-attempt passes");
    // a fresh host with an empty ledger takes the cached PASS without running the case
    CaseLedger other = CaseLedger.load(directory.resolve("other.tsv"), "case", COMMENTS);
    CaseRun second = new CaseRun("suite", other, keys, "d".repeat(40), "21", true, CaseEvents.NONE, null, cache);
    Map<String, String> taken = second.run(List.of("pass"), null,
        id -> { throw new IllegalStateException("ran"); }, 0);
    require(taken.equals(Map.of("pass", "PASS")) && other.get("pass").commit().equals("c".repeat(40)),
        "a cached PASS was not taken: " + other.entries());
    // a subset run rewrites only its cases; a record-less run writes nothing
    CaseRun subset = new CaseRun("suite", ledger, keys, "e".repeat(40), "21", false, CaseEvents.NONE, null, null);
    subset.run(List.of("fail"), null, id -> new CaseRun.Attempt(id, "PASS", "", 1), 0);
    require(CaseLedger.load(file, "case", COMMENTS).entries().equals(stored), "a record-less run wrote");
    require(CaseLedger.needsRun(null, A, false) && CaseLedger.needsRun(entry("x", "PASS", A, "PASS"), null, false)
        && !CaseLedger.needsRun(entry("x", "PASS", A, "PASS"), A, false)
        && CaseLedger.needsRun(entry("x", "PASS", A, "PASS"), A, true), "replay decision drifted");
  }

  /** Four threads and a second ledger object on one file never lose an entry. */
  private static void writers(Path file) throws Exception {
    List<Thread> threads = new ArrayList<>();
    for (int writer = 0; writer < 4; writer++) {
      int id = writer;
      threads.add(Thread.ofPlatform().start(() -> {
        try {
          CaseLedger ledger = CaseLedger.load(file, "case", COMMENTS);
          for (int index = 0; index < 25; index++) ledger.record(entry(id + "-" + index, "PASS", A, "PASS"));
        } catch (Exception error) {
          throw new IllegalStateException(error);
        }
      }));
    }
    for (Thread thread : threads) thread.join();
    require(CaseLedger.load(file, "case", COMMENTS).entries().size() == 100, "concurrent writers lost entries");
    require(Files.readAllLines(file, StandardCharsets.UTF_8).get(1).equals(
        "case\tresult\tkey\tcommit\tgame.jdk\ttime\tattempts\tdetail"), "ledger header drifted");
  }

  private static void store(CaseStore store) throws Exception {
    require(store.get("q/a") == null && store.create("q/a", "1") && !store.create("q/a", "2"), "create is not once");
    require(store.get("q/a").equals("1"), "create replaced an object");
    store.put("q/a", "3");
    store.put("q/b/c", "4");
    require(store.get("q/a").equals("3") && store.list("q/").equals(List.of("q/a", "q/b/c")), "list drifted");
    try {
      store.get("../x");
      throw new IllegalStateException("a path outside the store was read");
    } catch (IllegalArgumentException expected) {
      // refused
    }
  }

  static CaseLedger.Entry entry(String id, String result, String key, String attempts) {
    return new CaseLedger.Entry(id, result, key, "c".repeat(40), "21", "t", attempts,
        result.equals("PASS") ? "" : "why");
  }

  static void require(boolean value, String message) {
    if (!value) throw new IllegalStateException(message);
  }
}
