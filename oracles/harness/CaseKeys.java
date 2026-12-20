import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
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
 * The files of a repository tree as path and git blob id, for case input keys ({@link CaseLedger}). A key
 * computed from the working tree equals the key computed from a commit with the same content, because every
 * file enters as its path and blob id. The working tree lists tracked and untracked unignored files.
 *
 * <p>{@link #key} is the generic case key: a SHA-256 over a scheme name, named fields (shared digests,
 * official JAR hashes, the game JDK, variant inputs) and the case's own files. {@link #closure} is the set of
 * top-level sources a set of entry classes reaches by class name in code (not comments or strings).
 */
final class CaseKeys {
  private static final Pattern NAME = Pattern.compile("\\b[A-Z][A-Za-z0-9_]*\\b");
  /** Comments, string and character literals: a class named only there is not a dependency. */
  private static final Pattern PROSE = Pattern.compile(
      "/\\*(?s:.*?)\\*/|//[^\\n]*|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'");

  private final Path root;
  private final String commit;

  /** The working tree when {@code commit} is null, else that commit's tree. */
  CaseKeys(Path root, String commit) {
    this.root = root;
    this.commit = commit;
  }

  /** The key of one case. Pure; {@code fields} keep their iteration order, files their path order. */
  static String key(String scheme, String id, Map<String, String> fields, SortedMap<String, String> files)
      throws Exception {
    StringBuilder text = new StringBuilder("worldline-case-key 1\nscheme " + scheme + "\ncase " + id + "\n");
    fields.forEach((name, value) -> text.append("field ").append(name).append(' ').append(value).append('\n'));
    files.forEach((path, blob) -> text.append(path).append(' ').append(blob).append('\n'));
    return HexDigest.sha256Hex(text.toString().getBytes(StandardCharsets.UTF_8));
  }

  /** The digest of a sorted set of files, as path and blob id lines. */
  static String digest(SortedMap<String, String> files) throws Exception {
    StringBuilder text = new StringBuilder();
    files.forEach((path, blob) -> text.append(path).append(' ').append(blob).append('\n'));
    return HexDigest.sha256Hex(text.toString().getBytes(StandardCharsets.UTF_8));
  }

  /** The files of {@code blobs} that equal a path of {@code paths} or sit under one ending in '/'. */
  static SortedMap<String, String> under(SortedMap<String, String> blobs, Collection<String> paths) {
    SortedMap<String, String> found = new TreeMap<>();
    blobs.forEach((path, blob) -> {
      if (paths.stream().anyMatch(prefix -> path.equals(prefix) || prefix.endsWith("/") && path.startsWith(prefix)))
        found.put(path, blob);
    });
    return found;
  }

  /** The files of {@code blobs} whose path starts with {@code prefix}. */
  static SortedMap<String, String> prefixed(SortedMap<String, String> blobs, String prefix) {
    return new TreeMap<>(blobs.subMap(prefix, prefix + Character.MAX_VALUE));
  }

  /**
   * The top-level sources of {@code folders} that {@code entries} reach by class name, transitively;
   * names in {@code stop} are neither included nor followed (bookkeeping that records results only).
   */
  List<String> closure(List<String> folders, Collection<String> entries, Set<String> stop) throws Exception {
    Map<String, String> available = new TreeMap<>();
    for (String folder : folders) {
      String prefix = folder + '/';
      for (String path : list(List.of(prefix), false))
        if (path.endsWith(".java") && path.indexOf('/', prefix.length()) < 0
            && available.put(path.substring(prefix.length(), path.length() - 5), path) != null)
          throw new IllegalStateException("two top-level sources declare " + path);
    }
    Deque<String> todo = new ArrayDeque<>(entries);
    TreeSet<String> reached = new TreeSet<>();
    while (!todo.isEmpty()) {
      String name = todo.pop();
      String path = available.get(name);
      if (path == null || stop.contains(name) || !reached.add(path)) continue;
      todo.addAll(names(read(path)));
    }
    return List.copyOf(reached);
  }

  /** The class-like names a source uses in code. */
  static Set<String> names(String source) {
    Set<String> names = new TreeSet<>();
    Matcher matcher = NAME.matcher(PROSE.matcher(source).replaceAll(" "));
    while (matcher.find()) names.add(matcher.group());
    return names;
  }

  /** Path to git blob id of every file under {@code paths}. */
  SortedMap<String, String> blobs(List<String> paths) throws Exception {
    SortedMap<String, String> blobs = new TreeMap<>();
    if (paths.isEmpty()) return blobs;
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
    Path input = Files.createTempFile("worldline-case-keys-", ".txt");
    try {
      Files.writeString(input, String.join("\n", files) + "\n", StandardCharsets.UTF_8);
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
  List<String> list(List<String> paths, boolean recursive) throws Exception {
    List<String> command = new ArrayList<>(commit == null
        ? List.of("ls-files", "-z", "--cached", "--others", "--exclude-standard", "--")
        : recursive ? List.of("ls-tree", "-r", "-z", "--name-only", commit, "--")
        : List.of("ls-tree", "-z", "--name-only", commit, "--"));
    command.addAll(paths);
    return new ArrayList<>(new TreeSet<>(split(git(command, null))));
  }

  /** A file's text in the working tree or the commit. */
  String read(String path) throws Exception {
    return commit == null ? Files.readString(root.resolve(path), StandardCharsets.UTF_8)
        : git(List.of("show", commit + ":" + path), null);
  }

  Properties properties(String path) throws Exception {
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
