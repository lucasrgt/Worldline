import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The protocol qualification ledger, {@code evidence/b1.7.3/vanilla/protocol/ledger.tsv}: the shared
 * {@link CaseLedger} with one line per suite row (first column {@code row}). A qualify run records each row
 * the moment it finishes, so a stopped run keeps every finished row, and the next run replays only the rows
 * the ledger does not hold as a current pass. Row keys come from {@link ProtocolRowKeys}.
 */
final class ProtocolLedger {
  static final String PATH = "evidence/b1.7.3/vanilla/protocol/ledger.tsv";
  private static final List<String> COMMENTS = List.of(
      "# Protocol qualification ledger (b1.7.3, vanilla): the latest result of each suite row.",
      "# Written by --qualify protocol row by row; see docs/reference/evidence.md#protocol-ledger.");

  private ProtocolLedger() {
  }

  /** The protocol ledger at {@code file}; an absent file is an empty ledger. */
  static CaseLedger load(Path file) throws IOException {
    return CaseLedger.load(file, "row", COMMENTS);
  }

  /** The smoke IDs of the suite's rows, in suite order. */
  static List<String> suiteRows(Path suite) throws IOException {
    List<String> rows = new ArrayList<>();
    for (String line : Files.readAllLines(suite, StandardCharsets.UTF_8))
      if (!line.startsWith("#") && !line.isEmpty() && !line.startsWith("smoke\t")) rows.add(line.split("\t", 2)[0]);
    return rows;
  }
}
