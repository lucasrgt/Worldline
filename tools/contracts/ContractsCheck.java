import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.stream.Stream;

/** The drift check: frozen evidence against the schemas, and hand-written readers and writers by static scan. */
final class ContractsCheck {
    private static final int SHOWN = 12;

    private final Path root;
    final List<String> problems = new ArrayList<>();
    final List<String> summary = new ArrayList<>();

    ContractsCheck(Path root) { this.root = root; }

    public static void main(String[] arguments) throws Exception {
        ContractsCheck check = new ContractsCheck(Path.of("").toAbsolutePath().normalize());
        check.run(List.of(arguments));
        check.summary.forEach(line -> System.out.println("  " + line));
        if (!check.problems.isEmpty()) {
            check.problems.forEach(problem -> System.err.println("  " + problem));
            throw new IllegalStateException("contracts drift: " + check.problems.size() + " problem(s)");
        }
    }

    void run() throws IOException { run(List.of()); }

    /** Checks every format, or only the named ones. */
    void run(List<String> only) throws IOException {
        for (ContractSchema schema : ContractSchema.readAll(root, only)) {
            paths(schema);
            evidence(schema);
            scans(schema);
        }
    }

    private void paths(ContractSchema schema) {
        for (String doc : schema.docs) {
            Path path = root.resolve(doc.replaceFirst("#.*$", ""));
            if (!Files.isRegularFile(path)) problems.add(schema.id + ": doc " + doc + " does not exist");
        }
    }

    private void evidence(ContractSchema schema) throws IOException {
        ContractMatch match = new ContractMatch(schema);
        int checked = 0, lines = 0, sampled = 0;
        TreeSet<Integer> versions = new TreeSet<>();
        TreeSet<Path> files = new TreeSet<>();
        for (String glob : schema.evidence) {
            List<Path> matched = expand(glob);
            if (matched.isEmpty()) problems.add(schema.id + ": evidence " + glob + " matches no file");
            files.addAll(matched);
        }
        for (Path file : files) {
            ContractMatch.Result result = match.check(file);
            checked++;
            lines += result.checked();
            if (result.sampled()) sampled++;
            if (result.version() >= 0) versions.add(result.version());
            String name = root.relativize(file).toString();
            for (int i = 0; i < Math.min(SHOWN, result.problems().size()); i++)
                problems.add(schema.id + ": " + name + ": " + result.problems().get(i));
            if (result.problems().size() > SHOWN)
                problems.add(schema.id + ": " + name + ": " + (result.problems().size() - SHOWN) + " more");
        }
        summary.add(String.format("%s %s: %d evidence files (%d sampled), %d lines, versions %s",
                schema.id, schema.status, checked, sampled, lines, versions.isEmpty() ? "-" : versions));
    }

    private void scans(ContractSchema schema) throws IOException {
        TreeSet<String> declared = schema.tags(false);
        if (schema.header != null) declared.add(schema.header.split(" ")[0]);
        TreeSet<String> scanned = schema.tags(true);
        TreeSet<String> written = new TreeSet<>();
        boolean writers = false;
        for (ContractSchema.Scan scan : schema.scans) {
            List<Path> sources = expand(scan.path());
            String where = schema.id + ": " + scan.mode() + " " + scan.path();
            if (sources.isEmpty()) { problems.add(where + " is missing"); continue; }
            TreeSet<String> captured = new TreeSet<>();
            for (Path source : sources) {
                Matcher matcher = scan.regex().matcher(Files.readString(source, StandardCharsets.UTF_8));
                // A source spells a tab in a tag as the escape \t; the tag holds the tab itself.
                while (matcher.find()) captured.add(matcher.group(1).replace("\\t", "\t"));
            }
            if (captured.isEmpty()) problems.add(where + " captures nothing");
            if (scan.mode().equals("writer")) { writers = true; written.addAll(captured); continue; }
            TreeSet<String> unknown = outside(schema, captured, declared);
            if (!unknown.isEmpty())
                problems.add(schema.id + ": reader " + scan.path() + " handles undeclared " + unknown);
            if (scan.mode().equals("full")) {
                TreeSet<String> missing = outside(schema, schema.tags(false), captured);
                if (!missing.isEmpty()) problems.add(schema.id + ": full reader " + scan.path() + " misses " + missing);
            }
        }
        if (!writers) return;
        TreeSet<String> extra = outside(schema, written, declared);
        TreeSet<String> missing = outside(schema, scanned, written);
        if (!extra.isEmpty()) problems.add(schema.id + ": writers emit undeclared " + extra);
        if (!missing.isEmpty()) problems.add(schema.id + ": schema declares tags no writer emits " + missing);
    }

    /** The members of {@code these} that match nothing in {@code those}. */
    private static TreeSet<String> outside(ContractSchema schema, TreeSet<String> these, TreeSet<String> those) {
        TreeSet<String> result = new TreeSet<>();
        for (String one : these) if (those.stream().noneMatch(other -> same(schema, one, other))) result.add(one);
        return result;
    }

    /**
     * Tags compare exactly; a key pattern also matches a captured literal segment of it ({@code .title}); a
     * JSON key path matches the member name its writer spells.
     */
    static boolean same(ContractSchema schema, String a, String b) {
        if (a.equals(b)) return true;
        if (schema.kind == ContractSchema.Kind.JSON) return ContractJson.sameMember(a, b);
        if (schema.kind != ContractSchema.Kind.PROPERTIES) return false;
        return segmentOf(a, b) || segmentOf(b, a);
    }

    private static boolean segmentOf(String literal, String pattern) {
        if (!pattern.contains("{") || literal.contains("{")) return false;
        String trimmed = trim(literal);
        if (trimmed.isEmpty()) return false;
        for (String segment : pattern.split("\\{[A-Za-z0-9_-]+\\}"))
            if (!trim(segment).isEmpty() && trim(segment).equals(trimmed)) return true;
        return false;
    }

    private static String trim(String text) { return text.replaceAll("^\\.+|\\.+$", ""); }

    /** A repository path or glob, as sorted regular files; a double-star segment may match no folder. */
    List<Path> expand(String glob) throws IOException {
        if (!glob.matches(".*[*?\\[{].*")) {
            Path path = root.resolve(glob);
            return Files.isRegularFile(path) ? List.of(path) : List.of();
        }
        String[] segments = glob.split("/");
        Path base = root;
        for (String segment : segments) {
            if (segment.matches(".*[*?\\[{].*")) break;
            base = base.resolve(segment);
        }
        if (!Files.isDirectory(base)) return List.of();
        PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + glob);
        PathMatcher direct = FileSystems.getDefault().getPathMatcher("glob:" + glob.replace("/**/", "/"));
        try (Stream<Path> stream = Files.walk(base)) {
            return stream.filter(Files::isRegularFile)
                    .filter(path -> matcher.matches(root.relativize(path))
                            || direct.matches(root.relativize(path)))
                    .sorted().toList();
        }
    }
}
