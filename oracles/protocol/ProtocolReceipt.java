import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * The b1.7.3 protocol receipt ({@code receipt.properties} beside the suite), derived from the whole ledger
 * after every qualify run or import. It states the ledger, never one run, so a subset run cannot shrink it.
 *
 * <p>Each suite row counts once against its current input key: {@code passed}, {@code flaky} or
 * {@code failed} when its ledger entry has that key, {@code stale} when the entry has another key, and
 * {@code missing} when the ledger has no entry. {@code replayed} is passed plus flaky plus failed. The suite
 * is sealed when every row is passed: a FLAKY row is not sealed-clean, so it keeps the seal open and is
 * replayed by the next run, while the other rows keep their results.
 */
final class ProtocolReceipt {
  static final String PATH = "evidence/b1.7.3/vanilla/protocol/receipt.properties";

  private ProtocolReceipt() {
  }

  /**
   * Counts every suite row ({@link CaseLedger#seal}). {@code keys} holds each replayable row's current key; a
   * row without one (its runner is not replayable) can never pass, so its entry counts as stale.
   */
  static CaseLedger.Seal derive(List<String> suiteRows, Map<String, String> keys,
      Map<String, CaseLedger.Entry> ledger) {
    return CaseLedger.seal(suiteRows, keys, ledger);
  }

  /** Writes the receipt for {@code seal}; {@code commit} is HEAD when it was derived. */
  static void write(Path root, CaseLedger.Seal seal, String gameJdk, String commit) throws Exception {
    String suite = HexDigest.sha256Hex(Files.readAllBytes(root.resolve(ProtocolRowKeys.SUITE)));
    Properties artifact = new Properties();
    DataDrivenSupport.load(root.resolve(ProtocolRowKeys.SERVER), artifact);
    String server = DataDrivenSupport.value(artifact, "expected.sha256");
    List<String> receipt = List.of("schema=1", "game=b1.7.3", "variant=vanilla", "domain=protocol",
        "suite.sha256=" + suite, "official.server.sha256=" + server,
        "jdk=" + System.getProperty("java.runtime.version"), "game.jdk=" + gameJdk, "rows=" + seal.cases(),
        "replayed=" + seal.replayed(), "passed=" + seal.passed(), "flaky=" + seal.flaky(),
        "failed=" + seal.failed(), "stale=" + seal.stale(), "missing=" + seal.missing(),
        "sealed=" + seal.sealed(), "subset=none", "commit=" + commit);
    Files.writeString(root.resolve(PATH), String.join("\n", receipt) + "\n", StandardCharsets.UTF_8);
    System.out.println("protocol receipt: " + seal.summary());
  }
}
