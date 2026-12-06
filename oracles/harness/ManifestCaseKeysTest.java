import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Proves manifest case keys and a ledger-backed suite run in a throwaway git repository: an edit moves exactly
 * the keys that depend on it, the preflight lists every bad case, a run records each case and resumes, and a
 * retried case ends FLAKY. Fake case runners only; no game JVM starts.
 */
public final class ManifestCaseKeysTest {
  private static final String ENTRY = "vanilla/demo";

  private ManifestCaseKeysTest() {
  }

  public static void main(String[] arguments) throws Exception {
    Path root = Files.createTempDirectory("worldline-manifest-keys-");
    try {
      write(root, "evidence/manifest.properties", ENTRY + ".pin=evidence/b1.7.3/vanilla/demo/PIN\n"
          + ENTRY + ".producers=oracles/demo/,games/b1.7.3/artifacts/demo.properties,"
          + "games/b1.7.3/artifacts/retromcp-b1.7.3-version.json\n");
      write(root, "games/b1.7.3/artifacts/retromcp-b1.7.3-version.json", "{}\n");
      write(root, "evidence/b1.7.3/vanilla/demo/PIN", "evidence.sha256=x\n");
      write(root, "games/b1.7.3/artifacts/demo.properties", "expected.sha256=" + "a".repeat(64) + "\n");
      write(root, "oracles/demo/Runner.java", "class Runner { Helper h; }\n");
      write(root, "oracles/harness/Helper.java", "class Helper {}\n");
      write(root, "oracles/harness/Other.java", "class Other {}\n");
      for (String name : List.of("alpha", "beta", "gamma")) {
        write(root, "evidence/b1.7.3/vanilla/demo/" + name + ".script", "script " + name + "\n");
        write(root, "evidence/b1.7.3/vanilla/demo/" + name + ".sha256", "b".repeat(64) + "\n");
      }
      ProcessCapture.require(root, List.of("git", "init", "--quiet"), 60);
      List<String> closure = ManifestCaseKeys.runnerClosure(root, List.of("oracles/demo"),
          List.of("oracles/harness"));
      CaseLedgerTest.require(closure.equals(List.of("oracles/demo/Runner.java", "oracles/harness/Helper.java")),
          "runner closure drifted: " + closure);
      List<ManifestCaseKeys.Case> cases = new ArrayList<>();
      for (String name : List.of("alpha", "beta", "gamma"))
        cases.add(new ManifestCaseKeys.Case(name, List.of("evidence/b1.7.3/vanilla/demo/" + name), Map.of()));
      ManifestCaseKeys keys = new ManifestCaseKeys(root, ENTRY);
      Map<String, String> base = keys.keys(cases, closure, "8", null);
      write(root, "evidence/b1.7.3/vanilla/demo/alpha.sha256", "c".repeat(64) + "\n");
      Map<String, String> own = keys.keys(cases, closure, "8", null);
      CaseLedgerTest.require(!own.get("alpha").equals(base.get("alpha")) && own.get("beta").equals(base.get("beta")),
          "a case file edit did not move exactly its case");
      write(root, "oracles/harness/Other.java", "class Other { int x; }\n");
      CaseLedgerTest.require(keys.keys(cases, closure, "8", null).equals(own),
          "an unreached harness edit moved keys");
      write(root, "oracles/harness/Helper.java", "class Helper { int x; }\n");
      Map<String, String> helper = keys.keys(cases, closure, "8", null);
      CaseLedgerTest.require(!helper.get("beta").equals(own.get("beta")), "a reached harness edit kept keys");
      CaseLedgerTest.require(!keys.keys(cases, closure, "21", null).get("beta").equals(helper.get("beta")),
          "the game JDK is not keyed");
      List<ManifestCaseKeys.Case> valued = List.of(new ManifestCaseKeys.Case("beta",
          List.of("evidence/b1.7.3/vanilla/demo/beta"), Map.of("frozen", "d".repeat(64))));
      CaseLedgerTest.require(!keys.keys(valued, closure, "8", null).get("beta").equals(helper.get("beta")),
          "a variant's frozen line is not keyed");
      List<ManifestCaseKeys.Case> broken = new ArrayList<>(cases);
      broken.add(new ManifestCaseKeys.Case("delta", List.of("evidence/b1.7.3/vanilla/demo/delta"), Map.of()));
      List<String> problems = keys.preflight(broken, closure, Map.of("alpha", "x", "beta", "x", "gamma", "x"));
      CaseLedgerTest.require(problems.size() == 3 && problems.get(0).equals("delta: no evidence/b1.7.3/vanilla/demo/"
          + "delta.script") && problems.get(1).equals("delta: no frozen hash"), "preflight drifted: " + problems);
      sides(root, keys, cases, closure);
      suite(root, cases, closure);
    } finally {
      SafeTreeDelete.delete(root);
    }
    System.out.println("  manifest case keys self-test: passed");
  }

  /** A mapped-only edit moves the mapped side key and keeps the official one; the plan follows the ledger. */
  private static void sides(Path root, ManifestCaseKeys keys, List<ManifestCaseKeys.Case> cases, List<String> closure)
      throws Exception {
    Map<String, String> official = keys.sideKeys(cases, closure, "8", null, "official");
    Map<String, String> mapped = keys.sideKeys(cases, closure, "8", null, "mapped");
    Map<String, String> full = keys.keys(cases, closure, "8", null);
    CaseSides sides = new CaseSides(root.resolve("sides/ledger.tsv"), official, mapped, "c".repeat(40), "8");
    CaseLedgerTest.require(sides.plan("alpha") == null, "a case without side passes ran one side");
    sides.passed("alpha", null);
    write(root, "games/b1.7.3/artifacts/retromcp-b1.7.3-version.json", "{\"changed\": 1}\n");
    Map<String, String> official2 = keys.sideKeys(cases, closure, "8", null, "official");
    Map<String, String> mapped2 = keys.sideKeys(cases, closure, "8", null, "mapped");
    CaseLedgerTest.require(official2.equals(official) && !mapped2.get("alpha").equals(mapped.get("alpha"))
        && !keys.keys(cases, closure, "8", null).get("alpha").equals(full.get("alpha")),
        "a RetroMCP edit did not move exactly the mapped side and the full key");
    CaseSides after = new CaseSides(root.resolve("sides/ledger.tsv"), official2, mapped2, "c".repeat(40), "8");
    CaseLedgerTest.require("mapped".equals(after.plan("alpha")) && after.plan("beta") == null,
        "the side plan drifted");
    after.passed("alpha", "mapped");
    CaseLedgerTest.require(after.plan("alpha") == null, "a side pass did not record its key");
    VerifyMode.sides("mapped");
    try {
      CaseLedgerTest.require(List.of(VerifyMode.twins("mapped", "official")).equals(List.of("mapped"))
          && List.of(VerifyMode.twins("official")).equals(List.of("official")), "VerifyMode ignored the side");
    } finally {
      VerifyMode.sides();
    }
    CaseLedgerTest.require(VerifyMode.twins("mapped", "official").length == 2, "the side outlived its thread");
    write(root, "games/b1.7.3/artifacts/retromcp-b1.7.3-version.json", "{}\n");
  }

  /** Two runs: the first records alpha PASS, beta FLAKY and gamma FAIL; the second replays only beta and gamma. */
  private static void suite(Path root, List<ManifestCaseKeys.Case> cases, List<String> closure) throws Exception {
    ProcessCapture.require(root, List.of("git", "add", "."), 60);
    ProcessCapture.require(root, List.of("git", "-c", "user.name=t", "-c", "user.email=t@invalid", "-c",
        "commit.gpgsign=false", "commit", "--quiet", "-m", "x"), 60);
    Map<String, AtomicInteger> calls = new ConcurrentHashMap<>();
    CaseRun.Single single = id -> {
      int call = calls.computeIfAbsent(id, key -> new AtomicInteger()).incrementAndGet();
      boolean pass = id.equals("alpha") || id.equals("beta") && call % 2 == 0;
      return new CaseRun.Attempt(id, pass ? "PASS" : "FAIL", pass ? "" : "differs", -1);
    };
    CaseSuiteRun.Outcome first = CaseSuiteRun.run(root, ENTRY, cases, closure, null, "8", true, 2, single);
    CaseLedgerTest.require(first.results().equals(Map.of("alpha", "PASS", "beta", "FLAKY", "gamma", "FAIL"))
        && first.seal().equals(new CaseLedger.Seal(3, 1, 1, 1, 0, 0)), "first run drifted: " + first);
    CaseLedgerTest.require(Files.readString(root.resolve("evidence/b1.7.3/vanilla/demo/ledger.tsv"))
        .contains("\nbeta\tFLAKY\t"), "the ledger beside the PIN lacks beta");
    calls.clear();
    CaseSuiteRun.Outcome second = CaseSuiteRun.run(root, ENTRY, cases, closure, null, "8", true, 1, single);
    CaseLedgerTest.require(second.skipped().equals(List.of("alpha")) && !calls.containsKey("alpha")
        && calls.get("gamma").get() == 3, "the resume replayed a current pass: " + calls);
    String head = ProcessCapture.require(root, List.of("git", "rev-parse", "HEAD"), 60).trim();
    CaseLedgerTest.require(CaseSelection.changed(root, ENTRY, head).isEmpty(), "an unchanged tree selects cases");
    write(root, "evidence/b1.7.3/vanilla/demo/beta.script", "script beta changed\n");
    write(root, "evidence/b1.7.3/vanilla/demo/delta.script", "script delta\n");
    CaseLedgerTest.require(CaseSelection.changed(root, ENTRY, head).equals(List.of("beta", "delta")),
        "--changed did not select exactly the edited and new cases");
    CaseLedgerTest.require(CaseSelection.regex(List.of("a.b", "c")).equals("(\\Qa.b\\E|\\Qc\\E)"), "regex drifted");
    CaseSuiteRun.Outcome unrecorded = CaseSuiteRun.run(root, ENTRY, cases, closure, null, "11", false, 1, single);
    CaseLedgerTest.require(unrecorded.skipped().isEmpty() && unrecorded.seal().stale() == 3,
        "a record-less run skipped cases or a JDK change kept keys");
  }

  private static void write(Path root, String path, String text) throws Exception {
    Files.createDirectories(root.resolve(path).getParent());
    Files.writeString(root.resolve(path), text, StandardCharsets.UTF_8);
  }
}
