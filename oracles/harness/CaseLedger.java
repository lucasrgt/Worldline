import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * A per-case verification ledger: one TSV line per case with its latest result, written the moment the
 * case finishes. Every all-or-nothing oracle run (protocol qualify, client and server lockstep, the JDK
 * reseal) keeps one, so a stopped run keeps every finished case and the next run replays only the cases
 * that do not hold a PASS under their current input key ({@link CaseKeys}).
 *
 * <p>Columns: the case id (named by the ledger, {@code row} for protocol and {@code case} elsewhere),
 * {@code result} ({@code PASS}, {@code FLAKY} or {@code FAIL}), {@code key} (the case's input key),
 * {@code commit} (HEAD when it ran), {@code game.jdk}, {@code time} (UTC), {@code attempts} (each attempt's
 * result in order) and {@code detail} (the last failure, empty for a first-attempt pass).
 *
 * <p>Each write takes a host-wide OS lock named by the ledger's path, rereads the file, applies the change and
 * replaces the file atomically, so several processes may record cases of one ledger at once without losing any.
 */
final class CaseLedger {
  static final String PASS = "PASS", FLAKY = "FLAKY", FAIL = "FAIL";
  private static final String COLUMNS = "\tresult\tkey\tcommit\tgame.jdk\ttime\tattempts\tdetail";

  /** One case's latest result. */
  record Entry(String id, String result, String key, String commit, String gameJdk, String time,
      String attempts, String detail) {
    Entry {
      if (!List.of(PASS, FLAKY, FAIL).contains(result)) throw new IllegalArgumentException("bad result " + result);
      if (!key.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("bad key for " + id);
      if (id.isEmpty() || id.contains("\t") || id.contains("\n")) throw new IllegalArgumentException("bad id " + id);
      detail = detail.replace('\t', ' ').replace('\n', ' ');
    }

    String line() {
      return String.join("\t", id, result, key, commit, gameJdk, time, attempts, detail);
    }

    static Entry parse(String line) {
      String[] cells = line.split("\t", -1);
      if (cells.length != 8) throw new IllegalArgumentException("ledger line has " + cells.length + " cells");
      return new Entry(cells[0], cells[1], cells[2], cells[3], cells[4], cells[5], cells[6], cells[7]);
    }
  }

  /** The state of a case list against the ledger; sealed only when every case is PASS. */
  record Seal(int cases, int passed, int flaky, int failed, int stale, int missing) {
    int replayed() {
      return passed + flaky + failed;
    }

    boolean sealed() {
      return cases > 0 && passed == cases;
    }

    String summary() {
      return passed + "/" + cases + " pass under their current keys; " + flaky + " flaky, " + failed + " failed, "
          + stale + " stale, " + missing + " missing; " + (sealed() ? "sealed" : "not sealed");
    }
  }

  /** File locks are held per JVM, so threads of one JVM queue on a monitor first. */
  private static final java.util.concurrent.ConcurrentMap<String, Object> MONITORS =
      new java.util.concurrent.ConcurrentHashMap<>();
  private final Path file;
  private final String header;
  private final List<String> comments;
  private final Map<String, Entry> entries = new TreeMap<>();

  private CaseLedger(Path file, String idColumn, List<String> comments) {
    this.file = file;
    this.header = idColumn + COLUMNS;
    this.comments = List.copyOf(comments);
  }

  /** The ledger at {@code file}, whose first column is {@code idColumn}; an absent file is an empty ledger. */
  static CaseLedger load(Path file, String idColumn, List<String> comments) throws IOException {
    CaseLedger ledger = new CaseLedger(file, idColumn, comments);
    ledger.entries.putAll(ledger.read());
    return ledger;
  }

  Path file() {
    return file;
  }

  synchronized Entry get(String id) {
    return entries.get(id);
  }

  synchronized Map<String, Entry> entries() {
    return new TreeMap<>(entries);
  }

  /** Records one case's result: under the file lock, the file is reread and rewritten with this entry. */
  synchronized void record(Entry entry) throws IOException {
    locked(current -> current.put(entry.id(), entry));
  }

  /** Drops cases the suite no longer has; every other case keeps its entry. */
  synchronized void retain(Collection<String> ids) throws IOException {
    locked(current -> current.keySet().retainAll(ids));
  }

  private interface Change {
    void apply(Map<String, Entry> current);
  }

  private void locked(Change change) throws IOException {
    Files.createDirectories(file.toAbsolutePath().getParent());
    Path lockFile = lockFile();
    synchronized (MONITORS.computeIfAbsent(lockFile.toString(), name -> new Object())) { // one JVM: one holder
      lockedAcrossProcesses(lockFile, change);
    }
  }

  private void lockedAcrossProcesses(Path lockFile, Change change) throws IOException {
    try (FileChannel channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        FileLock lock = channel.lock()) {
      if (!lock.isValid()) throw new IOException("lost the lock of " + file);
      Map<String, Entry> current = read();
      Map<String, Entry> before = new TreeMap<>(current);
      change.apply(current);
      entries.clear();
      entries.putAll(current);
      if (!current.equals(before) || !Files.isRegularFile(file)) save(current);
    }
  }

  /** A host-wide lock file outside the tree, named by the ledger's absolute path, so git never sees it. */
  private Path lockFile() throws IOException {
    String name = HexDigest.hex(HexDigest.sha256().digest(file.toAbsolutePath().normalize().toString()
        .getBytes(StandardCharsets.UTF_8))).substring(0, 32);
    Path directory = Path.of(System.getProperty("java.io.tmpdir"), "worldline-ledger-locks");
    Files.createDirectories(directory);
    return directory.resolve(name + ".lock");
  }

  private Map<String, Entry> read() throws IOException {
    Map<String, Entry> found = new TreeMap<>();
    if (!Files.isRegularFile(file)) return found;
    boolean seen = false;
    for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
      if (line.startsWith("#") || line.isEmpty()) continue;
      if (!seen) {
        if (!line.equals(header)) throw new IllegalStateException(file + " has an unknown header");
        seen = true;
        continue;
      }
      Entry entry = Entry.parse(line);
      if (found.put(entry.id(), entry) != null) throw new IllegalStateException(file + " repeats row " + entry.id());
    }
    return found;
  }

  private void save(Map<String, Entry> current) throws IOException {
    List<String> lines = new ArrayList<>(comments);
    lines.add(header);
    for (Entry entry : current.values()) lines.add(entry.line());
    Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
    Files.writeString(temporary, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
  }

  /** Whether a run replays the case: anything but a pass under the case's current key. */
  static boolean needsRun(Entry entry, String key, boolean force) {
    return force || key == null || entry == null || !entry.result().equals(PASS) || !entry.key().equals(key);
  }

  /** A first-attempt pass is PASS; a pass after a failure is FLAKY; no pass at all is FAIL. */
  static String classify(List<String> attempts) {
    if (attempts.isEmpty()) throw new IllegalArgumentException("no attempts");
    if (attempts.get(0).equals(PASS)) return PASS;
    return attempts.contains(PASS) ? FLAKY : FAIL;
  }

  /**
   * Counts every case once against its current key: passed, flaky or failed when its entry has that key,
   * stale when the entry has another key (or the case has no key), missing when there is no entry.
   */
  static Seal seal(List<String> cases, Map<String, String> keys, Map<String, Entry> ledger) {
    int passed = 0, flaky = 0, failed = 0, stale = 0, missing = 0;
    for (String id : cases) {
      Entry entry = ledger.get(id);
      String key = keys.get(id);
      if (entry == null) missing++;
      else if (key == null || !entry.key().equals(key)) stale++;
      else if (entry.result().equals(PASS)) passed++;
      else if (entry.result().equals(FLAKY)) flaky++;
      else failed++;
    }
    return new Seal(cases.size(), passed, flaky, failed, stale, missing);
  }

  /** The current UTC time, to the second. */
  static String now() {
    return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
  }

  /** Full HEAD of the repository at {@code root}. */
  static String head(Path root) throws Exception {
    ProcessBuilder builder = new ProcessBuilder("git", "rev-parse", "HEAD").directory(root.toFile())
        .redirectError(ProcessBuilder.Redirect.DISCARD);
    builder.environment().keySet().removeIf(name -> name.startsWith("GIT_"));
    Process process = builder.start();
    String sha = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
    if (!process.waitFor(30, TimeUnit.SECONDS) || process.exitValue() != 0 || !sha.matches("[0-9a-f]{40}"))
      throw new IllegalStateException("no HEAD");
    return sha;
  }
}
