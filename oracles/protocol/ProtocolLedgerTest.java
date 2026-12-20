import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

/** Proves the protocol ledger: input keys, the replay decision, flake classes, the seal and subset safety. */
public final class ProtocolLedgerTest {
  private static final String A = "a".repeat(64), B = "b".repeat(64);

  private ProtocolLedgerTest() {
  }

  public static void main(String[] arguments) throws Exception {
    keys();
    decisions();
    Path directory = Files.createTempDirectory("worldline-ledger-");
    try {
      ledgerFile(directory.resolve("ledger.tsv"));
      treeKeys(Files.createDirectories(directory.resolve("repository")));
      failedLog(Files.createDirectories(directory.resolve("failed")));
    } finally {
      SafeTreeDelete.delete(directory);
    }
    System.out.println("  protocol ledger self-test: passed");
  }

  /** Outside a capture a failed child's log moves to one kept file per smoke, which the detail names. */
  private static void failedLog(Path root) throws Exception {
    ProtocolCandidateRun run = new ProtocolCandidateRun(root);
    if (run.enabled) return;
    Path build = root.resolve("builds/m111-oak-log"), log = Files.writeString(root.resolve("child.tmp"), "first\n");
    require(run.kept(build).equals(" (child log: .worldline/failures/protocol/m111-oak-log.log)"),
        "the detail names another log: " + run.kept(build));
    run.keepFailed(log, build);
    run.keepFailed(Files.writeString(root.resolve("again.tmp"), "second\n"), build);
    require(!Files.exists(log) && Files.readString(run.failedLog(build)).equals("second\n"),
        "the last failed log was not kept");
    run.keepFailed(root.resolve("never-written.tmp"), build);
    require(Files.readString(run.failedLog(build)).equals("second\n"), "a missing log replaced the kept one");
  }

  private static void keys() throws Exception {
    SortedMap<String, String> files = new TreeMap<>(Map.of("smokes/x/smoke.properties", "1"));
    String base = ProtocolRowKeys.key("x", "s", A, "21", files);
    require(base.equals(ProtocolRowKeys.key("x", "s", A, "21", new TreeMap<>(files))), "key is not stable");
    require(!base.equals(ProtocolRowKeys.key("y", "s", A, "21", files)), "row id is not keyed");
    require(!base.equals(ProtocolRowKeys.key("x", "t", A, "21", files)), "shared inputs are not keyed");
    require(!base.equals(ProtocolRowKeys.key("x", "s", B, "21", files)), "server JAR is not keyed");
    require(!base.equals(ProtocolRowKeys.key("x", "s", A, "8", files)), "game JDK is not keyed");
    SortedMap<String, String> edited = new TreeMap<>(Map.of("smokes/x/smoke.properties", "2"));
    require(!base.equals(ProtocolRowKeys.key("x", "s", A, "21", edited)), "row files are not keyed");
    require(!ProtocolRowKeys.digest(files).equals(ProtocolRowKeys.digest(edited)), "digest ignores content");
  }

  private static void decisions() {
    require(CaseLedger.needsRun(null, A, false), "a missing row was skipped");
    require(!CaseLedger.needsRun(entry("x", "PASS", A, "PASS"), A, false), "a current pass was replayed");
    require(CaseLedger.needsRun(entry("x", "PASS", A, "PASS"), B, false), "a stale pass was skipped");
    require(CaseLedger.needsRun(entry("x", "PASS", A, "PASS"), A, true), "force skipped a row");
    require(CaseLedger.needsRun(entry("x", "FLAKY", A, "FAIL,PASS"), A, false), "a flaky row was skipped");
    require(CaseLedger.needsRun(entry("x", "FAIL", A, "FAIL"), A, false), "a failed row was skipped");
    require(CaseLedger.classify(List.of("PASS")).equals("PASS"), "first pass is not PASS");
    require(CaseLedger.classify(List.of("FAIL", "PASS")).equals("FLAKY"), "late pass is not FLAKY");
    require(CaseLedger.classify(List.of("FAIL", "FAIL", "PASS")).equals("FLAKY"), "last pass is not FLAKY");
    require(CaseLedger.classify(List.of("FAIL", "FAIL", "FAIL")).equals("FAIL"), "steady fail is not FAIL");
    List<String> suite = List.of("p", "f", "k", "s", "m", "n");
    Map<String, String> keys = Map.of("p", A, "f", A, "k", A, "s", A, "m", A);
    Map<String, CaseLedger.Entry> ledger = Map.of("p", entry("p", "PASS", A, "PASS"),
        "f", entry("f", "FLAKY", A, "FAIL,PASS"), "k", entry("k", "FAIL", A, "FAIL,FAIL,FAIL"),
        "s", entry("s", "PASS", B, "PASS"), "n", entry("n", "PASS", A, "PASS"));
    CaseLedger.Seal seal = ProtocolReceipt.derive(suite, keys, ledger);
    require(seal.equals(new CaseLedger.Seal(6, 1, 1, 1, 2, 1)) && seal.replayed() == 3 && !seal.sealed(),
        "seal counts drifted: " + seal);
    require(!ProtocolReceipt.derive(List.of("p", "f"), keys, ledger).sealed(), "a flaky row sealed the suite");
    require(ProtocolReceipt.derive(List.of("p"), keys, ledger).sealed(), "a passing suite is not sealed");
    require(!ProtocolReceipt.derive(List.of(), keys, ledger).sealed(), "an empty suite is sealed");
  }

  /** A subset run rewrites only its rows; the file survives a reload byte for byte. */
  private static void ledgerFile(Path file) throws Exception {
    CaseLedger ledger = ProtocolLedger.load(file);
    ledger.record(entry("a", "PASS", A, "PASS"));
    ledger.record(entry("b", "PASS", A, "PASS"));
    CaseLedger subset = ProtocolLedger.load(file);
    subset.record(entry("c", "FAIL", B, "FAIL,FAIL,FAIL"));
    subset.record(entry("b", "FLAKY", B, "FAIL,PASS"));
    Map<String, CaseLedger.Entry> reread = ProtocolLedger.load(file).entries();
    require(reread.keySet().equals(java.util.Set.of("a", "b", "c")), "a subset run dropped rows: " + reread);
    require(reread.get("a").equals(entry("a", "PASS", A, "PASS")), "a subset run rewrote another row");
    require(reread.get("b").result().equals("FLAKY") && reread.get("b").detail().equals("why it failed"),
        "a recorded row did not round-trip");
    require(!Files.exists(file.resolveSibling("ledger.tsv.tmp")), "the atomic write left its temporary file");
    subset.retain(List.of("a", "b"));
    require(!ProtocolLedger.load(file).entries().containsKey("c"), "a row the suite dropped was kept");
    Files.writeString(file, Files.readString(file) + "b\tPASS\t" + A + "\tc\tj\tt\tPASS\t\n");
    try {
      ProtocolLedger.load(file);
      throw new IllegalStateException("a repeated row was accepted");
    } catch (IllegalStateException expected) {
      require(expected.getMessage().contains("repeats row b"), "wrong repeated-row error");
    }
  }

  /** Working-tree keys equal a commit's keys for the same content; an edit moves only what it reaches. */
  private static void treeKeys(Path repository) throws Exception {
    write(repository, "evidence/manifest.properties", "vanilla/protocol.producers=lib/,"
        + ProtocolRowKeys.SUITE + "\n");
    write(repository, ProtocolRowKeys.SERVER, "expected.sha256=" + A + "\n");
    write(repository, ProtocolRowKeys.SUITE, "smoke\trunner\n");
    write(repository, "lib/Api.java", "class Api {}\n");
    write(repository, "oracles/protocol/ExternalConformance.java", "class ExternalConformance { Helper h; }\n");
    write(repository, "gate/Helper.java", "class Helper { /* Unused */ String s = \"Unused\"; }\n");
    write(repository, "oracles/harness/Unused.java", "class Unused {}\n");
    write(repository, "oracles/protocol/ProtocolLedger.java", "class ProtocolLedger {}\n");
    write(repository, ProtocolRowKeys.SMOKES + "x/smoke.properties", "id=x\n");
    write(repository, ProtocolRowKeys.SMOKES + "y/smoke.properties", "id=y\n");
    write(repository, ProtocolRowKeys.SCENARIOS + "y/src/Y.java", "class Y {}\n");
    git(repository, "init", "--quiet");
    git(repository, "add", ".");
    git(repository, "-c", "user.name=ledger", "-c", "user.email=ledger@invalid", "-c", "commit.gpgsign=false",
        "commit", "--quiet", "-m", "x");
    String head = git(repository, "rev-parse", "HEAD").trim();
    List<String> rows = List.of("x", "y");
    Map<String, String> base = new ProtocolRowKeys(repository, null).keys(rows, "21");
    require(base.equals(new ProtocolRowKeys(repository, head).keys(rows, "21")), "tree and commit keys differ");
    require(new ProtocolRowKeys(repository, null).harnessClosure().equals(List.of(
        "gate/Helper.java", "oracles/protocol/ExternalConformance.java")), "harness closure drifted");
    write(repository, "oracles/harness/Unused.java", "class Unused { int changed; }\n");
    write(repository, "oracles/protocol/ProtocolLedger.java", "class ProtocolLedger { int changed; }\n");
    require(base.equals(new ProtocolRowKeys(repository, null).keys(rows, "21")), "an unreached file moved keys");
    write(repository, ProtocolRowKeys.SMOKES + "x/smoke.properties", "id=x\nchanged=1\n");
    Map<String, String> edited = new ProtocolRowKeys(repository, null).keys(rows, "21");
    require(!edited.get("x").equals(base.get("x")) && edited.get("y").equals(base.get("y")),
        "a smoke edit did not move exactly its row");
    write(repository, ProtocolRowKeys.SCENARIOS + "y/src/Y.java", "class Y { int changed; }\n");
    Map<String, String> scenario = new ProtocolRowKeys(repository, null).keys(rows, "21");
    require(scenario.get("x").equals(edited.get("x")) && !scenario.get("y").equals(edited.get("y")),
        "a scenario source edit did not move exactly its row");
    write(repository, "gate/Helper.java", "class Helper { int changed; }\n");
    Map<String, String> shared = new ProtocolRowKeys(repository, null).keys(rows, "21");
    require(!shared.get("y").equals(base.get("y")), "a reached harness edit did not move every row");
    write(repository, "lib/Api.java", "class Api { int changed; }\n");
    require(!new ProtocolRowKeys(repository, null).keys(rows, "21").get("y").equals(shared.get("y")),
        "a producer edit did not move every row");
  }

  private static CaseLedger.Entry entry(String row, String result, String key, String attempts) {
    return new CaseLedger.Entry(row, result, key, "c".repeat(40), "21", "t", attempts,
        result.equals("PASS") ? "" : "why\tit failed".replace("\t", " "));
  }

  private static void write(Path root, String path, String text) throws Exception {
    Files.createDirectories(root.resolve(path).getParent());
    Files.writeString(root.resolve(path), text, StandardCharsets.UTF_8);
  }

  private static String git(Path repository, String... arguments) throws Exception {
    List<String> command = new java.util.ArrayList<>(List.of("git"));
    command.addAll(List.of(arguments));
    return ProcessCapture.require(repository, command, 60);
  }

  private static void require(boolean value, String message) {
    if (!value) throw new IllegalStateException(message);
  }
}
