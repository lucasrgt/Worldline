import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Case input keys of an evidence entry of {@code evidence/manifest.properties} ({@code variant/domain}, or
 * {@code game/variant/domain}), and the ledger beside its PIN.
 *
 * <p>A case key ({@link CaseKeys#key}, scheme {@code entry}) covers: the inputs, which are the entry's
 * {@code producers}, its PIN file, and the given runner closure (the harness sources the oracle's runner
 * reaches); the case's own files, which are every file whose path starts with one of the case's stems
 * followed by '.' or '/'; the case's own values (such as its line of a variant's {@code traces.sha256}); and
 * the game JDK. The official JAR hashes enter through the artifact descriptors the producers name. With a
 * {@link CaseDependencies} set recorded for a case, its key covers only the Java sources of the inputs that
 * the case loaded (and every non-Java input).
 */
final class ManifestCaseKeys {
  /** One case: its id, its stems (repository paths without extension) and its own values. */
  record Case(String id, List<String> stems, Map<String, String> values) { }

  /** Bookkeeping classes that record results and never produce them: they stay out of every closure. */
  static final Set<String> BOOKKEEPING = Set.of("CaseLedger", "CaseKeys", "CaseRun", "CaseEvents", "CaseCache",
      "CaseStore", "CaseLedgerTest", "ManifestCaseKeys", "CaseDependencies", "ObservedHashes", "VerifyReceipt",
      "CaseFleet", "CaseQueue");

  private final Path root;
  private final String entry;
  private final String commit;
  private final Properties manifest;

  ManifestCaseKeys(Path root, String entry) throws IOException {
    this(root, entry, null);
  }

  /** The keys of the working tree when {@code commit} is null, else of that commit's tree. */
  ManifestCaseKeys(Path root, String entry, String commit) throws IOException {
    this.root = root;
    this.entry = entry;
    this.commit = commit;
    if (commit == null) {
      this.manifest = new Properties();
      try (InputStream in = Files.newInputStream(root.resolve("evidence/manifest.properties"))) {
        manifest.load(in);
      }
    } else {
      try {
        this.manifest = new CaseKeys(root, commit).properties("evidence/manifest.properties");
      } catch (Exception error) {
        throw new IOException("no manifest at " + commit, error);
      }
    }
    if (manifest.getProperty(entry + ".pin", "").isBlank())
      throw new IllegalStateException("no manifest entry " + entry);
  }

  String pin() {
    return manifest.getProperty(entry + ".pin").trim();
  }

  /** The entry's ledger, {@code ledger.tsv} beside its PIN. */
  CaseLedger ledger() throws IOException {
    return CaseLedger.load(root.resolve(pin()).resolveSibling("ledger.tsv"), "case", List.of(
        "# Case ledger of " + entry + ": the latest result of each case under its input key.",
        "# Written case by case; see docs/reference/evidence.md#case-ledgers."));
  }

  List<String> producers() {
    List<String> list = new ArrayList<>();
    for (String value : manifest.getProperty(entry + ".producers", "").split(","))
      if (!value.isBlank()) list.add(value.trim());
    return list;
  }

  /** The stem of a vanilla case named by {@code entry.case.NAME}, or null. */
  String caseStem(String entryKey, String name) {
    String value = manifest.getProperty(entryKey + ".case." + name);
    return value == null ? null : value.trim();
  }

  /** The input paths every case keys on: the producers, the PIN and the runner closure. */
  List<String> inputs(List<String> closure) {
    List<String> paths = new ArrayList<>(producers());
    paths.add(pin());
    paths.addAll(closure);
    return paths;
  }

  /** The keys of {@code cases}; {@code closure} lists the runner's harness sources. */
  Map<String, String> keys(List<Case> cases, List<String> closure, String gameJdk,
      CaseDependencies dependencies) throws Exception {
    return keys(cases, closure, gameJdk, dependencies, true);
  }

  /** As above; when not {@code strict}, a case without files (absent in this tree) is left out. */
  Map<String, String> keys(List<Case> cases, List<String> closure, String gameJdk,
      CaseDependencies dependencies, boolean strict) throws Exception {
    return keys(cases, closure, gameJdk, dependencies, strict, null, List.of());
  }

  /** The keys of one twin ({@link CaseSides}): without the paths only the other twin reads. */
  Map<String, String> sideKeys(List<Case> cases, List<String> closure, String gameJdk,
      CaseDependencies dependencies, String side) throws Exception {
    return keys(cases, closure, gameJdk, dependencies, true, side,
        side.equals("official") ? CaseSides.mappedOnly(entry) : CaseSides.officialOnly(entry));
  }

  private Map<String, String> keys(List<Case> cases, List<String> closure, String gameJdk,
      CaseDependencies dependencies, boolean strict, String side, List<String> excluded) throws Exception {
    CaseKeys tree = new CaseKeys(root, commit);
    List<String> shared = new ArrayList<>(producers());
    shared.add(pin());
    List<String> paths = new ArrayList<>(shared);
    paths.addAll(closure);
    for (Case item : cases)
      for (String stem : item.stems())
        paths.add(stem.contains("/") ? stem.substring(0, stem.lastIndexOf('/') + 1) : stem);
    SortedMap<String, String> blobs = tree.blobs(new ArrayList<>(new TreeSet<>(paths)));
    List<String> inputPaths = new ArrayList<>(shared);
    inputPaths.addAll(closure);
    SortedMap<String, String> inputs = CaseKeys.under(blobs, inputPaths);
    inputs.keySet().removeAll(CaseKeys.under(inputs, excluded).keySet());
    String whole = CaseKeys.digest(inputs);
    Map<String, String> keys = new LinkedHashMap<>();
    for (Case item : cases) {
      SortedMap<String, String> own = new TreeMap<>();
      for (String stem : item.stems()) {
        own.putAll(CaseKeys.prefixed(blobs, stem + "."));
        own.putAll(CaseKeys.prefixed(blobs, stem + "/"));
      }
      if (own.isEmpty() && !strict) continue;
      if (own.isEmpty()) throw new IllegalStateException(entry + " case " + item.id() + " has no files");
      Map<String, String> fields = new LinkedHashMap<>();
      fields.put("entry", entry);
      if (side != null) fields.put("side", side);
      fields.put("inputs", dependencies == null ? whole : dependencies.digest(item.id(), inputs));
      fields.put("game.jdk", gameJdk);
      new TreeMap<>(item.values()).forEach((name, value) -> fields.put("value." + name, value));
      keys.put(item.id(), CaseKeys.key(entry, item.id(), fields, own));
    }
    return keys;
  }

  /**
   * The top-level sources of {@code folders} reached by class name from every source under {@code dirs}
   * (the oracle's own runner), without {@link #BOOKKEEPING}; plus the sources under {@code dirs}.
   */
  static List<String> runnerClosure(Path root, List<String> dirs, List<String> folders) throws Exception {
    CaseKeys tree = new CaseKeys(root, null);
    TreeSet<String> names = new TreeSet<>(), sources = new TreeSet<>();
    for (String dir : dirs) {
      Path path = root.resolve(dir);
      if (!Files.isDirectory(path)) continue;
      try (Stream<Path> files = Files.list(path)) {
        for (Path file : files.filter(file -> file.toString().endsWith(".java")).toList()) {
          sources.add(root.relativize(file).toString().replace('\\', '/'));
          names.addAll(CaseKeys.names(Files.readString(file, StandardCharsets.UTF_8)));
        }
      }
    }
    sources.addAll(tree.closure(folders, names, BOOKKEEPING));
    return List.copyOf(sources);
  }

  /**
   * The server lockstep: every top-level harness source that {@code ServerLockstep} reaches by class name.
   * Built from class names and {@link HarnessLayout} only, so OracleInputs reads no path from this file.
   */
  static List<String> serverClosure(Path root) throws Exception {
    return new CaseKeys(root, null).closure(HarnessLayout.TOP_LEVEL, List.of("ServerLockstep"), BOOKKEEPING);
  }

  /** The cases of the {@code *.script} files in {@code directory}, ids prefixed with {@code prefix}. */
  static List<Case> scripts(Path root, Path directory, String prefix) throws IOException {
    List<Case> cases = new ArrayList<>();
    try (Stream<Path> files = Files.list(directory)) {
      for (Path script : files.filter(file -> file.toString().endsWith(".script")).sorted().toList()) {
        String relative = root.relativize(script).toString().replace('\\', '/');
        String stem = relative.substring(0, relative.length() - ".script".length());
        cases.add(new Case(prefix + stem.substring(stem.lastIndexOf('/') + 1), List.of(stem), Map.of()));
      }
    }
    return cases;
  }

  /** Static preflight: every case has files and a frozen hash, and every key computes. One line per problem. */
  List<String> preflight(List<Case> cases, List<String> closure, Map<String, String> frozen) {
    List<String> problems = new ArrayList<>();
    for (Case item : cases) {
      for (String stem : item.stems())
        if (!Files.isRegularFile(root.resolve(stem + ".script")))
          problems.add(item.id() + ": no " + stem + ".script");
      if (frozen != null && !frozen.containsKey(item.id())) problems.add(item.id() + ": no frozen hash");
    }
    try {
      keys(cases, closure, "preflight", null);
    } catch (Exception error) {
      problems.add("keys: " + error.getMessage());
    }
    return problems;
  }

  /** Throws listing every problem of {@link #preflight}. */
  void requirePreflight(List<Case> cases, List<String> closure, Map<String, String> frozen) {
    List<String> problems = preflight(cases, closure, frozen);
    if (problems.isEmpty()) return;
    problems.forEach(problem -> System.err.println(entry + " preflight: " + problem));
    throw new IllegalStateException(entry + " preflight: " + problems.size() + " problems in " + cases.size()
        + " cases");
  }
}
