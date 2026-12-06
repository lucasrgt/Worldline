import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The repository paths an oracle reads, derived from its source tree so that nobody maintains them
 * by hand. An oracle whose entry point lives in its own directory (oracles/worldgen/...) reads
 * that whole directory. Every Java source it compiles is then scanned: each repository path in a
 * string literal is an input (a file, or a prefix such as {@code artifacts/minecraft-}), a literal
 * that names a harness source or directory is scanned in turn, and a top-level harness source (one
 * compiled into the gate's class path, such as ServerLockstep.java) also pulls in every top-level
 * harness class its code names. Comments are ignored, so a path in prose is not an input.
 */
final class OracleInputs {
  private static final Pattern PATH = Pattern.compile(
      "(?:tools|gate|oracles|census|games|loaders|platform|modules|playtest|toolchains|contracts|evidence|testkit)"
      + "/[^\\s\"*]+");
  private static final Pattern WORD = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
  private final Path root;
  /** Gate class-path sources by class name. */
  private final Map<String, String> topLevel = new TreeMap<>();

  OracleInputs(Path root) throws IOException {
    this.root = root;
    for (String folder : HarnessLayout.TOP_LEVEL)
      try (Stream<Path> files = Files.list(root.resolve(folder))) {
        files.map(path -> path.getFileName().toString()).filter(name -> name.endsWith(".java"))
            .forEach(name -> topLevel.put(name.substring(0, name.length() - 5), folder + "/" + name));
      }
  }

  /** Input prefixes of the oracle started by {@code entry}, a repository-relative Java source. */
  Set<String> of(String entry) throws IOException {
    Set<String> inputs = new TreeSet<>(), scanned = new TreeSet<>();
    Deque<String> work = new ArrayDeque<>();
    String parent = entry.substring(0, entry.lastIndexOf('/') + 1);
    if (HarnessLayout.topLevel(entry)) {
      inputs.add(entry);
      work.add(entry);
    } else {
      inputs.add(parent);
      work.addAll(sources(parent));
    }
    while (!work.isEmpty()) {
      String file = work.poll();
      if (!scanned.add(file) || file.endsWith("/HarnessLayout.java"))
        continue; // the layout table names whole trees; it is not an oracle input
      Code code = code(root.resolve(file));
      for (String literal : code.literals) {
        if (!PATH.matcher(literal).matches() || HarnessLayout.HARNESS.contains(literal + "/"))
          continue; // a harness root itself is only a base that code resolves further
        for (String input : narrow(literal, parent, code.literals)) {
          inputs.add(input);
          if (HarnessLayout.harness(input) && input.endsWith(".java") && Files.isRegularFile(root.resolve(input)))
            work.add(input);
          else if (HarnessLayout.harness(input + "/") && Files.isDirectory(root.resolve(input)))
            work.addAll(sources(input));
        }
      }
      if (HarnessLayout.topLevel(file)) // compiled with the gate: names are references
        for (Matcher word = WORD.matcher(code.text); word.find();)
          if (topLevel.containsKey(word.group())) {
            String source = topLevel.get(word.group());
            inputs.add(source);
            work.add(source);
          }
    }
    return inputs;
  }

  /**
   * Another oracle's directory (one with its own entry source) that this code resolves further, as in
   * {@code wire.resolve("sync")}: only the children named by literals of the same file, when there are
   * any. Every other literal is an input as written.
   */
  private List<String> narrow(String literal, String own, List<String> literals) throws IOException {
    Path directory = root.resolve(literal);
    if (!HarnessLayout.harness(literal + "/") || (literal + "/").equals(own) || !Files.isDirectory(directory))
      return List.of(literal);
    try (Stream<Path> files = Files.list(directory)) {
      if (files.noneMatch(path -> path.toString().endsWith(".java")))
        return List.of(literal);
    }
    List<String> children = literals.stream().filter(name -> name.matches("[a-z0-9]+"))
        .filter(name -> Files.isDirectory(directory.resolve(name))).distinct()
        .map(name -> literal + "/" + name + "/").toList();
    return children.isEmpty() ? List.of(literal) : children;
  }

  private List<String> sources(String directory) throws IOException {
    try (Stream<Path> files = Files.walk(root.resolve(directory))) {
      return files.filter(path -> path.toString().endsWith(".java")).sorted()
          .map(path -> root.relativize(path).toString().replace('\\', '/')).toList();
    }
  }

  /** The code of a Java source without comments, and its string literals. */
  record Code(String text, List<String> literals) {
  }

  static Code code(Path file) throws IOException {
    String source = Files.readString(file, StandardCharsets.UTF_8);
    StringBuilder text = new StringBuilder();
    List<String> literals = new java.util.ArrayList<>();
    int index = 0;
    while (index < source.length()) {
      char at = source.charAt(index);
      if (source.startsWith("//", index)) {
        index = source.indexOf('\n', index) < 0 ? source.length() : source.indexOf('\n', index);
      } else if (source.startsWith("/*", index)) {
        int end = source.indexOf("*/", index + 2);
        index = end < 0 ? source.length() : end + 2;
      } else if (at == '"' || at == '\'') {
        StringBuilder literal = new StringBuilder();
        for (index++; index < source.length() && source.charAt(index) != at; index++) {
          if (source.charAt(index) == '\\')
            index++;
          else
            literal.append(source.charAt(index));
        }
        index++;
        if (at == '"')
          literals.add(literal.toString());
        text.append(' ');
      } else {
        text.append(at);
        index++;
      }
    }
    return new Code(text.toString(), literals);
  }
}
