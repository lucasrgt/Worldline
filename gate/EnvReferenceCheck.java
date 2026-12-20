import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keeps {@value #PAGE} equal to the code. Every {@code WORLDLINE_} name that tracked code holds as a whole
 * string literal has one entry on the page, and every entry names such a literal, so a variable cannot be
 * added, renamed or removed without its line of documentation.
 *
 * <p>An entry is a table row or a list item that starts with the name in backticks. A name that is not an
 * environment variable (an output marker, a log line) is listed in the page's last section.
 */
final class EnvReferenceCheck {
    static final String PAGE = "docs/reference/environment.md";
    private static final Pattern LITERAL = Pattern.compile("\"(WORLDLINE_[A-Z0-9_]+)\"");
    private static final Pattern ENTRY = Pattern.compile("(?m)^(?:\\| |- )`(WORLDLINE_[A-Z0-9_]+)`");
    private static final List<String> CODE = List.of(".java", ".py", ".kt", ".kts", ".sh", ".yml");

    private EnvReferenceCheck() { }

    static void execute(Path root) throws IOException {
        Set<String> names = new TreeSet<>();
        for (Path path : SmokeTrackedFiles.read(root)) {
            String file = path.getFileName().toString();
            if (CODE.stream().noneMatch(file::endsWith) || !Files.isRegularFile(path)) continue;
            names.addAll(literals(new String(Files.readAllBytes(path), StandardCharsets.UTF_8)));
        }
        List<String> problems = problems(names, Files.readString(root.resolve(PAGE), StandardCharsets.UTF_8));
        if (!problems.isEmpty()) throw new IllegalStateException(String.join("; ", problems));
        System.out.println("  environment reference: " + names.size() + " WORLDLINE_ names, one entry each");
    }

    /** The {@code WORLDLINE_} names a source holds as whole string literals. */
    static Set<String> literals(String source) {
        Set<String> names = new TreeSet<>();
        Matcher literal = LITERAL.matcher(source);
        while (literal.find()) names.add(literal.group(1));
        return names;
    }

    /** One line per name without an entry, per entry without a name in code, and per name listed twice. */
    static List<String> problems(Set<String> names, String page) {
        Map<String, Integer> entries = new TreeMap<>();
        Matcher entry = ENTRY.matcher(page);
        while (entry.find()) entries.merge(entry.group(1), 1, Integer::sum);
        List<String> problems = new ArrayList<>();
        for (String name : names)
            if (!entries.containsKey(name)) problems.add(PAGE + " has no entry for " + name);
        entries.forEach((name, count) -> {
            if (!names.contains(name)) problems.add(PAGE + " lists " + name + ", which no code names");
            if (count > 1) problems.add(PAGE + " lists " + name + " " + count + " times");
        });
        return problems;
    }
}
