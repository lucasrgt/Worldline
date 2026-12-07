import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/**
 * {@code --qualify=vanilla/protocol}: replays the suite rows the ledger does not hold as a current pass, and
 * {@code --qualify-import}: records the passes of an earlier run's report.
 *
 * <p>A qualify run selects the replayable rows ({@code WORLDLINE_QUALIFY_ONLY} narrows them by a regex over
 * smoke IDs) and skips each one whose ledger entry is PASS under its current input key;
 * {@code WORLDLINE_QUALIFY_FORCE=1} replays them anyway. Each row is recorded in the ledger when it
 * finishes. A row that fails is then replayed alone up to {@code WORLDLINE_QUALIFY_RETRIES} more times
 * (default 2) and ends FLAKY when one of those passes, FAIL otherwise. The receipt is derived from the
 * whole ledger at the end. A compile-only run or a game JDK that records no evidence writes neither.
 */
final class ProtocolQualify {
  private ProtocolQualify() {
  }

  public static void main(String[] arguments) {
    try {
      if (arguments.length != 4 || !arguments[0].equals("--import"))
        throw new IllegalArgumentException("usage: ProtocolQualify --import REPORT COMMIT GAME-JDK");
      VerifyMode.require(false, "--qualify-import");
      importReport(Path.of("").toAbsolutePath().normalize(), Path.of(arguments[1]), arguments[2], arguments[3]);
    } catch (Exception error) {
      System.err.println("protocol import failed: " + error.getMessage());
      System.exit(2);
    }
  }

  /** Exit 0 when every selected row ends PASS under its current key, else 1. */
  static int qualify(ExternalConformance host) throws Exception {
    Path root = host.root, suite = root.resolve(ProtocolRowKeys.SUITE);
    List<String> suiteRows = ProtocolLedger.suiteRows(suite), replayable = new ArrayList<>(),
        selected = new ArrayList<>();
    host.qualifyRunner.collectQualifyIds(suite, ".*", replayable);
    host.qualifyRunner.collectQualifyIds(suite, System.getenv().getOrDefault("WORLDLINE_QUALIFY_ONLY", ".*"),
        selected);
    if (selected.isEmpty()) throw new IllegalStateException("WORLDLINE_QUALIFY_ONLY selects no rows");
    ProtocolPreflight.require(host, selected);
    boolean compileOnly = "1".equals(System.getenv("WORLDLINE_QUALIFY_COMPILE_ONLY"));
    boolean force = compileOnly || "1".equals(System.getenv("WORLDLINE_QUALIFY_FORCE"));
    int retries = compileOnly ? 0 : CaseRun.retries("WORLDLINE_QUALIFY_RETRIES");
    TwinJava twin = TwinJava.resolve();
    boolean records = !compileOnly && twin.recordsEvidence();
    if (!compileOnly) requireServerJar(root);
    Map<String, String> keys = new ProtocolRowKeys(root, null).keys(replayable, twin.version());
    CaseLedger ledger = ProtocolLedger.load(root.resolve(ProtocolLedger.PATH));
    if (records) ledger.retain(suiteRows);
    String commit = CaseLedger.head(root), jdk = twin.version();
    CaseRun run = new CaseRun("protocol-b1.7.3", ledger, keys, commit, jdk, records,
        CaseEvents.of(root, "protocol-b1.7.3"), CaseRun.durations(root, "protocol-b1.7.3"),
        records ? CaseCache.configured(root) : null);
    List<String> pending = run.pending(selected, force);
    System.out.println("protocol qualify: " + selected.size() + " rows selected, "
        + (selected.size() - pending.size()) + " already pass under their current key, " + pending.size()
        + " to replay");
    Map<String, String> results = new TreeMap<>(), failed = new TreeMap<>();
    if (!pending.isEmpty()) {
      host.beginQualify(twin, compileOnly, run.order(pending));
      results.putAll(run.run(pending, (ids, finished) -> host.execute(ids, line -> finished.accept(attempt(line))),
          id -> attempt(host.result(id)), retries));
    }
    results.forEach((id, result) -> { if (!result.equals(CaseLedger.PASS)) failed.put(id, "PASS"); });
    ObservedHashes.write(root, "vanilla/protocol", "qualify", jdk, results, failed);
    if (!records) return failed.isEmpty() ? 0 : 1;
    ProtocolReceipt.write(root, ProtocolReceipt.derive(suiteRows, keys, ledger.entries()), jdk, commit);
    for (String row : selected)
      if (CaseLedger.needsRun(ledger.get(row), keys.get(row), false)) return 1;
    return 0;
  }

  /** One ExternalConformance report line ({@code id}, PASS or FAIL, detail) as a case attempt. */
  private static CaseRun.Attempt attempt(String line) {
    String[] cell = line.split("\t", 3);
    return new CaseRun.Attempt(cell[0], cell[1].equals(CaseLedger.PASS) ? CaseLedger.PASS : CaseLedger.FAIL,
        cell.length > 2 ? cell[2] : "", -1);
  }

  /**
   * Records each PASS row of {@code report} (an ExternalConformance report.tsv) as run at {@code commit} on
   * {@code gameJdk}, under the row's input key at that commit. A row whose key there differs from its key
   * now is recorded all the same and counts as stale. An entry that already holds the current key is kept.
   */
  static void importReport(Path root, Path report, String commit, String gameJdk) throws Exception {
    String full = ProcessCapture.require(root, List.of("git", "rev-parse", "--verify", commit + "^{commit}"), 30)
        .trim();
    if (!full.matches("[0-9a-f]{40}")) throw new IllegalArgumentException("not a commit: " + commit);
    List<String> suiteRows = ProtocolLedger.suiteRows(root.resolve(ProtocolRowKeys.SUITE));
    List<String> lines = Files.readAllLines(report, StandardCharsets.UTF_8);
    if (lines.isEmpty() || !lines.get(0).equals("smoke\tresult\tdetail"))
      throw new IllegalArgumentException(report + " is not an ExternalConformance report.tsv");
    List<String> passes = new ArrayList<>();
    for (String line : lines.subList(1, lines.size())) {
      String[] cell = line.split("\t", 3);
      if (cell.length >= 2 && cell[1].equals(CaseLedger.PASS) && suiteRows.contains(cell[0]))
        passes.add(cell[0]);
    }
    Map<String, String> now = new ProtocolRowKeys(root, null).keys(suiteRows, gameJdk);
    Map<String, String> then = new ProtocolRowKeys(root, full).keys(passes, gameJdk);
    String time = Instant.ofEpochMilli(Files.getLastModifiedTime(report).toMillis())
        .truncatedTo(ChronoUnit.SECONDS).toString();
    CaseLedger ledger = ProtocolLedger.load(root.resolve(ProtocolLedger.PATH));
    int current = 0, stale = 0, kept = 0;
    for (String row : passes) {
      CaseLedger.Entry entry = ledger.get(row);
      if (entry != null && entry.key().equals(now.get(row))) { kept++; continue; }
      ledger.record(new CaseLedger.Entry(row, CaseLedger.PASS, then.get(row), full, gameJdk, time,
          CaseLedger.PASS, ""));
      if (then.get(row).equals(now.get(row))) current++;
      else stale++;
    }
    System.out.println("protocol import: " + passes.size() + " PASS rows from " + report + " at " + full + "; "
        + current + " current, " + stale + " stale (inputs changed since), " + kept + " kept (ledger is newer)");
    ProtocolReceipt.write(root, ProtocolReceipt.derive(suiteRows, now, ledger.entries()), gameJdk,
        CaseLedger.head(root));
  }

  /** The local official server JAR must be the one the descriptor, and so every row key, names. */
  private static void requireServerJar(Path root) throws Exception {
    Properties artifact = new Properties();
    DataDrivenSupport.load(root.resolve(ProtocolRowKeys.SERVER), artifact);
    DataDrivenSupport.verifyArtifact(root.resolve(DataDrivenSupport.value(artifact, "local.path")).normalize(),
        artifact);
  }
}
