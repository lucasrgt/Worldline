import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The protocol qualification ledger: {@code evidence/b1.7.3/vanilla/protocol/ledger.tsv}, one line per suite
 * row with its latest result. A qualify run records each row the moment it finishes, so a stopped run keeps
 * every finished row, and the next run replays only the rows the ledger does not hold as a current pass.
 *
 * <p>Columns: {@code row}, {@code result} ({@code PASS}, {@code FLAKY} or {@code FAIL}), {@code key} (the
 * row's input key, {@link ProtocolRowKeys}), {@code commit} (HEAD when the row ran), {@code game.jdk},
 * {@code time} (UTC), {@code attempts} (each attempt's result in order) and {@code detail} (the last
 * failure, empty for a first-attempt pass). The file is rewritten whole and atomically after every row.
 */
final class ProtocolLedger {
  static final String PATH = "evidence/b1.7.3/vanilla/protocol/ledger.tsv";
  static final String PASS = "PASS", FLAKY = "FLAKY", FAIL = "FAIL";
  private static final String HEADER = "row\tresult\tkey\tcommit\tgame.jdk\ttime\tattempts\tdetail";
  private static final List<String> COMMENTS = List.of(
      "# Protocol qualification ledger (b1.7.3, vanilla): the latest result of each suite row.",
      "# Written by --qualify protocol row by row; see docs/reference/evidence.md#protocol-ledger.");

  /** One row's latest result. */
  record Entry(String row, String result, String key, String commit, String gameJdk, String time,
      String attempts, String detail) {
    Entry {
      if (!List.of(PASS, FLAKY, FAIL).contains(result)) throw new IllegalArgumentException("bad result " + result);
      if (!key.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("bad key for " + row);
      detail = detail.replace('\t', ' ').replace('\n', ' ');
    }

    String line() {
      return String.join("\t", row, result, key, commit, gameJdk, time, attempts, detail);
    }

    static Entry parse(String line) {
      String[] cells = line.split("\t", -1);
      if (cells.length != 8) throw new IllegalArgumentException("ledger line has " + cells.length + " cells");
      return new Entry(cells[0], cells[1], cells[2], cells[3], cells[4], cells[5], cells[6], cells[7]);
    }
  }

  private final Path file;
  private final Map<String, Entry> entries = new TreeMap<>();

  private ProtocolLedger(Path file) {
    this.file = file;
  }

  /** The ledger at {@code file}; an absent file is an empty ledger. */
  static ProtocolLedger load(Path file) throws IOException {
    ProtocolLedger ledger = new ProtocolLedger(file);
    if (!Files.isRegularFile(file)) return ledger;
    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
    boolean header = false;
    for (String line : lines) {
      if (line.startsWith("#") || line.isEmpty()) continue;
      if (!header) {
        if (!line.equals(HEADER)) throw new IllegalStateException(file + " has an unknown header");
        header = true;
        continue;
      }
      Entry entry = Entry.parse(line);
      if (ledger.entries.put(entry.row(), entry) != null)
        throw new IllegalStateException(file + " repeats row " + entry.row());
    }
    return ledger;
  }

  synchronized Entry get(String row) {
    return entries.get(row);
  }

  synchronized Map<String, Entry> entries() {
    return new TreeMap<>(entries);
  }

  /** Records one row's result and rewrites the file at once. */
  synchronized void record(Entry entry) throws IOException {
    entries.put(entry.row(), entry);
    save();
  }

  /** Drops rows the suite no longer has; every other row keeps its entry. */
  synchronized void retain(Collection<String> rows) throws IOException {
    if (entries.keySet().retainAll(rows)) save();
  }

  private void save() throws IOException {
    List<String> lines = new ArrayList<>(COMMENTS);
    lines.add(HEADER);
    for (Entry entry : entries.values()) lines.add(entry.line());
    Files.createDirectories(file.getParent());
    Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
    Files.write(temporary, lines, StandardCharsets.UTF_8);
    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
  }

  /** Whether a qualify run replays the row: anything but a pass under the row's current key. */
  static boolean needsRun(Entry entry, String key, boolean force) {
    return force || entry == null || !entry.result().equals(PASS) || !entry.key().equals(key);
  }

  /** A first-attempt pass is PASS; a pass after a failure is FLAKY; no pass at all is FAIL. */
  static String classify(List<String> attempts) {
    if (attempts.isEmpty()) throw new IllegalArgumentException("no attempts");
    if (attempts.get(0).equals(PASS)) return PASS;
    return attempts.contains(PASS) ? FLAKY : FAIL;
  }

  /** The current UTC time, to the second. */
  static String now() {
    return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
  }

  /** The smoke IDs of the suite's rows, in suite order. */
  static List<String> suiteRows(Path suite) throws IOException {
    List<String> rows = new ArrayList<>();
    for (String line : Files.readAllLines(suite, StandardCharsets.UTF_8))
      if (!line.startsWith("#") && !line.isEmpty() && !line.startsWith("smoke\t")) rows.add(line.split("\t", 2)[0]);
    return rows;
  }

  /** Full HEAD of the repository at {@code root}. */
  static String head(Path root) throws Exception {
    String sha = ProcessCapture.require(root, List.of("git", "rev-parse", "HEAD"), 30).trim();
    if (!sha.matches("[0-9a-f]{40}")) throw new IllegalStateException("no HEAD");
    return sha;
  }
}
