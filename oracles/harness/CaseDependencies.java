import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Per-case dependency tracking: the Java sources each case really loaded, recorded from the class-load logs
 * of its JVMs ({@link JvmThroughput} adds the log flags while {@link #ENV}{@code =record}). A case's key then
 * covers only those sources, so a harness edit moves only the keys of the cases that load the edited code.
 *
 * <p>Sound by construction: the recorded set is closed over class names ({@link CaseKeys#names}), so a source
 * whose compile-time constants a loaded class inlines is in the set, and any edit that makes a case load new
 * code edits a source already in its set, which moves its key and records the set again. Non-Java inputs are
 * never narrowed. A case without a recorded set keys on every source, as before.
 *
 * <p>The sets live in {@code dependencies.tsv} beside the case ledger, committed with it so every host
 * computes the same keys: {@code set ID PATHS} lines (an ID is the first 16 hex digits of the set's digest)
 * and {@code case NAME ID} lines.
 */
final class CaseDependencies {
  static final String ENV = "WORLDLINE_CASE_DEPENDENCIES";
  private static final Pattern MODERN = Pattern.compile("\\[class,load\\s*\\]\\s+(\\S+)\\s+source:");
  private static final Pattern LEGACY = Pattern.compile("\\[Loaded (\\S+) from");
  private static final Pattern PACKAGE = Pattern.compile("(?m)^\\s*package\\s+([A-Za-z0-9_.]+)\\s*;");
  private final Path file;
  private final Map<String, String> cases = new TreeMap<>();
  private final Map<String, List<String>> sets = new TreeMap<>();

  private CaseDependencies(Path file) {
    this.file = file;
  }

  /** The sets beside a ledger; an absent file holds none. */
  static CaseDependencies load(Path ledger) throws IOException {
    CaseDependencies dependencies = new CaseDependencies(ledger.resolveSibling("dependencies.tsv"));
    if (!Files.isRegularFile(dependencies.file)) return dependencies;
    for (String line : Files.readAllLines(dependencies.file, StandardCharsets.UTF_8)) {
      String[] cell = line.split("\t", -1);
      if (line.startsWith("#") || line.isEmpty()) continue;
      if (cell[0].equals("set") && cell.length == 3) dependencies.sets.put(cell[1], List.of(cell[2].split(",")));
      else if (cell[0].equals("case") && cell.length == 3) dependencies.cases.put(cell[1], cell[2]);
      else throw new IllegalStateException(dependencies.file + " has a bad line: " + line);
    }
    return dependencies;
  }

  static boolean recording() {
    String mode = System.getenv().getOrDefault(ENV, "use");
    if (!mode.equals("use") && !mode.equals("record") && !mode.equals("off"))
      throw new IllegalArgumentException(ENV + " must be use, record or off: " + mode);
    return mode.equals("record");
  }

  static boolean used() {
    return !"off".equals(System.getenv().getOrDefault(ENV, "use"));
  }

  /** The recorded source set of a case, or null. */
  List<String> of(String id) {
    String set = cases.get(id);
    return set == null ? null : sets.get(set);
  }

  /**
   * The digest of {@code files} as one case sees them: every non-Java file, and only the Java sources of the
   * case's recorded set; all files when no set is recorded or {@link #used} is false.
   */
  String digest(String id, SortedMap<String, String> files) throws Exception {
    List<String> set = used() ? of(id) : null;
    if (set == null) return CaseKeys.digest(files);
    Set<String> keep = new TreeSet<>(set);
    SortedMap<String, String> narrowed = new TreeMap<>();
    files.forEach((path, blob) -> {
      if (!path.endsWith(".java") || keep.contains(path)) narrowed.put(path, blob);
    });
    return "narrowed:" + CaseKeys.digest(narrowed);
  }

  /** Records a case's set from its class-load logs, over the candidate sources (path to text). */
  void record(String id, Collection<Path> logs, Map<String, String> sources) throws Exception {
    List<String> set = closure(loaded(logs), sources);
    String digest = HexDigest.sha256Hex(String.join(",", set).getBytes(StandardCharsets.UTF_8)).substring(0, 16);
    sets.put(digest, set);
    cases.put(id, digest);
    sets.keySet().retainAll(cases.values());
    List<String> lines = new ArrayList<>(List.of("# Sources each case loaded; see docs/reference/evidence.md"
        + "#case-ledgers."));
    sets.forEach((name, paths) -> lines.add("set\t" + name + "\t" + String.join(",", paths)));
    cases.forEach((name, setId) -> lines.add("case\t" + name + "\t" + setId));
    Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
    Files.writeString(temporary, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
  }

  /** Binary class names in class-load logs (JDK 9+ unified logging and JDK 8 TraceClassLoading). */
  static Set<String> loaded(Collection<Path> logs) throws IOException {
    Set<String> names = new TreeSet<>();
    for (Path log : logs)
      for (String line : Files.readAllLines(log, StandardCharsets.ISO_8859_1)) {
        Matcher modern = MODERN.matcher(line), legacy = LEGACY.matcher(line);
        if (modern.find()) names.add(modern.group(1));
        else if (legacy.find()) names.add(legacy.group(1));
      }
    return names;
  }

  /**
   * The sources of the loaded classes (an inner, anonymous or lambda class counts as its outer class), closed
   * over the class names they use; a simple name maps to every candidate source of that name.
   */
  static List<String> closure(Set<String> loaded, Map<String, String> sources) {
    Map<String, String> byBinary = new TreeMap<>();
    Map<String, List<String>> bySimple = new TreeMap<>();
    sources.forEach((path, text) -> {
      if (!path.endsWith(".java")) return;
      String simple = path.substring(path.lastIndexOf('/') + 1, path.length() - 5);
      Matcher matcher = PACKAGE.matcher(text);
      byBinary.put(matcher.find() ? matcher.group(1) + "." + simple : simple, path);
      bySimple.computeIfAbsent(simple, name -> new ArrayList<>()).add(path);
    });
    Deque<String> todo = new ArrayDeque<>();
    for (String name : loaded) {
      int cut = name.indexOf('$');
      String path = byBinary.get(cut < 0 ? name : name.substring(0, cut));
      if (path != null) todo.add(path);
    }
    TreeSet<String> reached = new TreeSet<>();
    while (!todo.isEmpty()) {
      String path = todo.pop();
      if (!reached.add(path)) continue;
      for (String name : CaseKeys.names(sources.get(path)))
        todo.addAll(bySimple.getOrDefault(name, List.of()));
    }
    return List.copyOf(reached);
  }
}
