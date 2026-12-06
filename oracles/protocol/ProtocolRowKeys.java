import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The input key of each protocol suite row: a SHA-256 over everything that can change the row's result.
 *
 * <p>A key covers the row's own recorded files under {@link #SMOKES}{@code <id>/} and scenario sources under
 * {@link #SCENARIOS}{@code <id>/}, the shared inputs every row runs on, the official server JAR hash its
 * descriptor pins, and the game JDK. The shared inputs are the manifest's
 * {@code vanilla/protocol.producers} (without {@code suite.tsv}, which only lists the rows), the
 * {@link #EXTRA} paths, and every top-level harness source (a gate class-path source in one of
 * {@link HarnessLayout#TOP_LEVEL}) that {@code ExternalConformance.java} reaches by class name in its code
 * (not in comments or strings), transitively. The ledger and receipt classes in
 * {@link #BOOKKEEPING} record results and never produce them, so they stay out. Each file enters as its
 * path and git blob id, so a key computed from the working tree equals the key computed from a commit with
 * the same content.
 */
final class ProtocolRowKeys {
  static final String SUITE = "evidence/b1.7.3/vanilla/protocol/suite.tsv";
  static final String SERVER = "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties";
  static final String SMOKES = "evidence/b1.7.3/vanilla/protocol/smokes/";
  static final String SCENARIOS = "oracles/protocol/scenarios/";
  static final List<String> EXTRA = List.of("oracles/protocol/runners/", "toolchains/",
      "oracles/protocol/adapters/", "games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties",
      "games/b1.7.3/artifacts/retromcp-b1.7.3-version.json", "games/b1.7.3/mappings/",
      "gate/architecture/layers.properties");
  static final Set<String> BOOKKEEPING = Set.of("ProtocolQualify", "ProtocolLedger", "ProtocolReceipt",
      "ProtocolRowKeys", "ProtocolLedgerTest", "ObservedHashes");
  private static final Pattern NAME = Pattern.compile("\\b[A-Z][A-Za-z0-9_]*\\b");
  /** Comments, string and character literals: a class named only there is not a dependency. */
  private static final Pattern PROSE = Pattern.compile(
      "/\\*(?s:.*?)\\*/|//[^\\n]*|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'");

  private final Path root;
  private final String commit;

  /** Keys of the working tree when {@code commit} is null, else of that commit's tree. */
  ProtocolRowKeys(Path root, String commit) {
    this.root = root;
    this.commit = commit;
  }

  /** The key of one row. Pure: the unit tests pin what changes it. */
  static String key(String row, String shared, String serverSha, String gameJdk,
      SortedMap<String, String> rowFiles) throws Exception {
    StringBuilder text = new StringBuilder("worldline-protocol-row-key 1\nrow " + row + "\nshared " + shared
        + "\nserver " + serverSha + "\ngame.jdk " + gameJdk + "\n");
    rowFiles.forEach((path, blob) -> text.append(path).append(' ').append(blob).append('\n'));
    return HexDigest.sha256Hex(text.toString().getBytes(StandardCharsets.UTF_8));
  }

  /** The digest of a sorted set of files, as path and blob id lines. */
  static String digest(SortedMap<String, String> files) throws Exception {
    StringBuilder text = new StringBuilder();
    files.forEach((path, blob) -> text.append(path).append(' ').append(blob).append('\n'));
    return HexDigest.sha256Hex(text.toString().getBytes(StandardCharsets.UTF_8));
  }

  /** The key of every row of {@code rows} for {@code gameJdk}. */
  Map<String, String> keys(Collection<String> rows, String gameJdk) throws Exception {
    List<String> shared = sharedPaths();
    List<String> paths = new ArrayList<>(shared);
    paths.add(SMOKES);
    paths.add(SCENARIOS);
    SortedMap<String, String> blobs = blobs(paths);
    SortedMap<String, String> sharedFiles = new TreeMap<>();
    blobs.forEach((path, blob) -> {
      if (shared.stream().anyMatch(prefix -> path.equals(prefix) || prefix.endsWith("/") && path.startsWith(prefix)))
        sharedFiles.put(path, blob);
    });
    String sharedDigest = digest(sharedFiles);
    String server = properties(SERVER).getProperty("expected.sha256", "").trim();
    if (!server.matches("[0-9a-f]{64}")) throw new IllegalStateException(SERVER + " has no expected.sha256");
    Map<String, String> keys = new LinkedHashMap<>();
    for (String row : rows) {
      SortedMap<String, String> own = new TreeMap<>();
      for (String base : List.of(SMOKES, SCENARIOS)) {
        String prefix = base + row + "/";
        own.putAll(blobs.subMap(prefix, prefix + Character.MAX_VALUE));
      }
      if (own.isEmpty()) throw new IllegalStateException("row has no smoke files: " + row);
      keys.put(row, key(row, sharedDigest, server, gameJdk, own));
    }
    return keys;
  }

  private List<String> sharedPaths() throws Exception {
    TreeSet<String> paths = new TreeSet<>(EXTRA);
    for (String producer : properties("evidence/manifest.properties")
        .getProperty("vanilla/protocol.producers", "").split(","))
      if (!producer.isBlank() && !producer.trim().equals(SUITE)) paths.add(producer.trim());
    if (paths.size() == EXTRA.size()) throw new IllegalStateException("manifest names no protocol producers");
    paths.addAll(harnessClosure());
    return List.copyOf(paths);
  }

  /** {@code ExternalConformance.java} and every top-level harness source it reaches by class name. */
  List<String> harnessClosure() throws Exception {
    Map<String, String> available = new TreeMap<>();
    for (String folder : HarnessLayout.TOP_LEVEL) {
      String prefix = folder + '/';
      for (String path : list(List.of(prefix), false))
        if (path.endsWith(".java") && path.indexOf('/', prefix.length()) < 0
            && available.put(path.substring(prefix.length(), path.length() - 5), path) != null)
          throw new IllegalStateException("two top-level harness sources declare " + path);
    }
    Deque<String> todo = new ArrayDeque<>(List.of("ExternalConformance"));
    TreeSet<String> reached = new TreeSet<>();
    while (!todo.isEmpty()) {
      String name = todo.pop();
      String path = available.get(name);
      if (path == null || BOOKKEEPING.contains(name) || !reached.add(path)) continue;
      Matcher matcher = NAME.matcher(PROSE.matcher(read(path)).replaceAll(" "));
      while (matcher.find()) todo.push(matcher.group());
    }
    if (!available.containsKey("ExternalConformance"))
      throw new IllegalStateException("no ExternalConformance.java");
    return List.copyOf(reached);
  }

  /** Path to git blob id of every file under {@code paths}. */
  private SortedMap<String, String> blobs(List<String> paths) throws Exception {
    SortedMap<String, String> blobs = new TreeMap<>();
    if (commit != null) {
      List<String> command = new ArrayList<>(List.of("ls-tree", "-r", "-z", commit, "--"));
      command.addAll(paths);
      for (String entry : split(git(command, null))) {
        String[] meta = entry.substring(0, entry.indexOf('\t')).split(" ");
        if (meta[1].equals("blob")) blobs.put(entry.substring(entry.indexOf('\t') + 1), meta[2]);
      }
      return blobs;
    }
    List<String> files = list(paths, true).stream().filter(path -> Files.isRegularFile(root.resolve(path))).toList();
    if (files.isEmpty()) return blobs;
    Path input = Files.createTempFile("worldline-row-keys-", ".txt");
    try {
      Files.write(input, files, StandardCharsets.UTF_8);
      List<String> ids = git(List.of("hash-object", "--stdin-paths"), input).lines().toList();
      if (ids.size() != files.size()) throw new IllegalStateException("git hash-object returned " + ids.size()
          + " ids for " + files.size() + " files");
      for (int index = 0; index < files.size(); index++) blobs.put(files.get(index), ids.get(index));
    } finally {
      Files.deleteIfExists(input);
    }
    return blobs;
  }

  /** Files under {@code paths}: tracked and untracked unignored ones, or the commit's tree. */
  private List<String> list(List<String> paths, boolean recursive) throws Exception {
    List<String> command = new ArrayList<>(commit == null
        ? List.of("ls-files", "-z", "--cached", "--others", "--exclude-standard", "--")
        : recursive ? List.of("ls-tree", "-r", "-z", "--name-only", commit, "--")
        : List.of("ls-tree", "-z", "--name-only", commit, "--"));
    command.addAll(paths);
    return new ArrayList<>(new TreeSet<>(split(git(command, null))));
  }

  private String read(String path) throws Exception {
    return commit == null ? Files.readString(root.resolve(path), StandardCharsets.UTF_8)
        : git(List.of("show", commit + ":" + path), null);
  }

  private Properties properties(String path) throws Exception {
    Properties values = new Properties();
    values.load(new StringReader(read(path)));
    return values;
  }

  private static List<String> split(String output) {
    List<String> values = new ArrayList<>();
    for (String value : output.split("\0")) if (!value.isEmpty()) values.add(value);
    return values;
  }

  /** Runs git in the root with stderr discarded; stdout goes to a file so a large listing never blocks. */
  private String git(List<String> arguments, Path input) throws Exception {
    List<String> command = new ArrayList<>(List.of("git", "-c", "core.quotePath=false"));
    command.addAll(arguments);
    Path output = Files.createTempFile("worldline-git-", ".out");
    try {
      ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile())
          .redirectOutput(output.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD);
      if (input != null) builder.redirectInput(input.toFile());
      builder.environment().keySet().removeIf(key -> key.startsWith("GIT_")); // a hook's GIT_DIR is not the root's
      Process process = builder.start();
      if (!process.waitFor(300, TimeUnit.SECONDS)) {
        process.destroyForcibly();
        throw new IllegalStateException("git " + arguments.get(0) + " timed out");
      }
      if (process.exitValue() != 0) throw new IOException("git " + String.join(" ", arguments.subList(0,
          Math.min(3, arguments.size()))) + " exited " + process.exitValue());
      return Files.readString(output, StandardCharsets.UTF_8);
    } finally {
      Files.deleteIfExists(output);
    }
  }
}
