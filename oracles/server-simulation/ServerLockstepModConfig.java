import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Generates a variant's mod configuration files from a first-party pin file, so no third-party
 * configuration text is kept in the repository. The pin file holds only {@code key=value} lines:
 * {@code file=REL} starts a generated file (a relative path under the run's {@code config/}),
 * {@code syntax=forge|ccc|flat} names its format, and every other line is {@code CATEGORY/KEY=VALUE}
 * (or {@code KEY=VALUE} at the top level of a {@code ccc} or {@code flat} file). Blank lines and
 * {@code #} lines are skipped. Output keeps the pin file's order and is byte-identical for
 * identical input.
 *
 * <ul>
 *   <li>{@code forge}: Forge 3.x {@code forge.Configuration}, a "CATEGORY &#123;" line, the
 *       properties indented by three spaces and a closing brace;
 *   <li>{@code ccc}: CodeChickenCore {@code ConfigFile}, top-level properties, then a CATEGORY
 *       line, an opening brace line, the properties indented by a tab and a closing brace;
 *   <li>{@code flat}: plain {@code KEY=VALUE} lines with no category blocks and no blank lines.
 * </ul>
 */
final class ServerLockstepModConfig {
  private ServerLockstepModConfig() {
  }

  /** Relative path to file bytes, sorted by path. */
  static TreeMap<String, byte[]> generate(Path pins) throws IOException {
    TreeMap<String, byte[]> files = new TreeMap<>();
    String file = null, syntax = null;
    Map<String, List<String>> sections = new LinkedHashMap<>();
    int number = 0;
    for (String raw : Files.readAllLines(pins, StandardCharsets.UTF_8)) {
      number++;
      String line = raw.strip();
      if (line.isEmpty() || line.startsWith("#"))
        continue;
      int equals = line.indexOf('=');
      require(equals > 0, pins + ":" + number + " is not key=value");
      String key = line.substring(0, equals), value = line.substring(equals + 1);
      if (key.equals("file")) {
        emit(files, file, syntax, sections);
        require(value.matches("[A-Za-z0-9_.-]+(?:/[A-Za-z0-9_.-]+)*") && !value.contains("..")
            && !files.containsKey(value), pins + ":" + number + " names a bad or repeated file: " + value);
        file = value;
        syntax = null;
        sections = new LinkedHashMap<>();
      } else if (key.equals("syntax")) {
        require(file != null && syntax == null
            && (value.equals("forge") || value.equals("ccc") || value.equals("flat")),
            pins + ":" + number + " syntax is forge, ccc or flat, once per file");
        syntax = value;
      } else {
        require(file != null && syntax != null, pins + ":" + number + " comes before file= and syntax=");
        int slash = key.indexOf('/');
        String category = slash < 0 ? "" : key.substring(0, slash), name = key.substring(slash + 1);
        require(!name.isEmpty() && (syntax.equals("flat") ? category.isEmpty()
            : syntax.equals("ccc") || !category.isEmpty()),
            pins + ":" + number + " needs " + (syntax.equals("flat") ? "KEY" : "CATEGORY/KEY"));
        sections.computeIfAbsent(category, c -> new ArrayList<>()).add(name + "=" + value);
      }
    }
    emit(files, file, syntax, sections);
    require(!files.isEmpty(), pins + " generates no file");
    return files;
  }

  private static void emit(Map<String, byte[]> files, String file, String syntax,
      Map<String, List<String>> sections) {
    if (file == null)
      return;
    require(syntax != null && !sections.isEmpty(), file + " has no syntax or no values");
    StringBuilder text = new StringBuilder();
    sections.forEach((category, values) -> {
      if (category.isEmpty()) {
        values.forEach(value -> text.append(value).append('\n'));
      } else if (syntax.equals("forge")) {
        text.append(category).append(" {\n");
        values.forEach(value -> text.append("   ").append(value).append('\n'));
        text.append("}\n");
      } else {
        text.append(category).append("\n{\n");
        values.forEach(value -> text.append('\t').append(value).append('\n'));
        text.append("}\n");
      }
      if (!syntax.equals("flat"))
        text.append('\n');
    });
    files.put(file, text.toString().getBytes(StandardCharsets.UTF_8));
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
