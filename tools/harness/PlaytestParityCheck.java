import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeSet;

/**
 * Keeps the Playtest capability matrix ({@code contracts/playtest/parity.tsv}) complete against the evidence
 * manifest, its proof and doc paths real, and its generated reference page in step. {@code --write} regenerates
 * the page's table.
 */
public final class PlaytestParityCheck {
    static final String MATRIX = "contracts/playtest/parity.tsv";
    static final String MANIFEST = "evidence/manifest.properties";
    static final String PAGE = "docs/reference/playtest/capability-parity.md";
    static final String HEADER = "capability\tengine\tsdk_surface\tstatus\tproof\tdoc";
    static final String OPEN = "<!-- worldline:parity-table -->";
    static final String CLOSE = "<!-- /worldline:parity-table -->";
    /** Engines that are not evidence domains or variants: the tools on top of the evidence. */
    static final List<String> TOOLS = List.of("rendering", "mod-variants", "doctor", "optimization-lab",
            "sensitivity-atlas", "coverage", "scenarios");
    static final List<String> STATUSES = List.of("exists", "partial", "planned");
    private static final String REGENERATE = "run java tools/harness/PlaytestParityCheck.java --write";

    record Row(int line, String capability, String engine, String surface, String status, String proof,
            String doc) { }

    private PlaytestParityCheck() { }

    public static void main(String[] arguments) {
        boolean write = arguments.length > 0 && arguments[0].equals("--write");
        int rest = write ? 1 : 0;
        if (arguments.length - rest > 1) {
            System.err.println("usage: java tools/harness/PlaytestParityCheck.java [--write] [repository-root]");
            System.exit(2);
        }
        Path root = Path.of(arguments.length > rest ? arguments[rest] : "").toAbsolutePath().normalize();
        try {
            List<String> problems = check(root, write);
            if (!problems.isEmpty()) {
                System.err.println("playtest parity check failed:\n  " + String.join("\n  ", problems));
                System.exit(1);
            }
        } catch (IOException error) {
            System.err.println("playtest parity check failed: " + error.getMessage());
            System.exit(1);
        }
    }

    /** Every problem found, each naming the file, the line and the fix; with {@code write}, also updates the page. */
    static List<String> check(Path root, boolean write) throws IOException {
        List<String> problems = new ArrayList<>();
        TreeSet<String> domains = new TreeSet<>(), variants = new TreeSet<>();
        manifest(root, domains, variants);
        List<Row> rows = rows(root, domains, variants, problems);
        TreeSet<String> engines = new TreeSet<>();
        rows.forEach(row -> engines.add(row.engine()));
        for (String domain : domains) if (!engines.contains(domain)) problems.add(MATRIX
                + ": evidence domain " + domain + " from " + MANIFEST + " has no row; fix: add a row with engine "
                + domain + " and the Playtest surface that reaches it, planned if none does yet");
        for (String variant : variants) if (!engines.contains(variant)) problems.add(MATRIX
                + ": evidence variant " + variant + " from " + MANIFEST + " has no row; fix: add a row with engine "
                + variant + " naming the loader setting that runs it");
        if (problems.isEmpty()) page(root, rows, write, problems);
        if (problems.isEmpty()) System.out.println("  playtest parity: " + rows.size() + " capabilities ("
                + summary(rows) + ") across " + engines.size() + " engines");
        return problems;
    }

    /** Domains and base variants (the part before any {@code +}) of every manifest entry, across games. */
    private static void manifest(Path root, TreeSet<String> domains, TreeSet<String> variants) throws IOException {
        Properties manifest = new Properties();
        try (Reader reader = Files.newBufferedReader(root.resolve(MANIFEST), StandardCharsets.UTF_8)) {
            manifest.load(reader);
        }
        for (String key : manifest.stringPropertyNames()) {
            if (!key.equals("entries") && !key.endsWith(".entries")) continue;
            for (String entry : manifest.getProperty(key).split(",")) {
                String[] parts = entry.trim().split("/");
                if (parts.length < 2) continue;
                domains.add(parts[parts.length - 1]);
                String variant = parts[parts.length - 2].split("\\+")[0];
                if (!variant.equals("vanilla")) variants.add(variant);
            }
        }
    }

    private static List<Row> rows(Path root, TreeSet<String> domains, TreeSet<String> variants,
            List<String> problems) throws IOException {
        List<String> lines = Files.readAllLines(root.resolve(MATRIX), StandardCharsets.UTF_8);
        List<Row> rows = new ArrayList<>();
        if (lines.isEmpty() || !lines.get(0).equals(HEADER)) {
            problems.add(MATRIX + ":1: the header is wrong; fix: make the first line the tab-separated columns "
                    + HEADER.replace('\t', ' '));
            return rows;
        }
        Map<String, Integer> seen = new HashMap<>();
        for (int index = 1; index < lines.size(); index++) {
            String where = MATRIX + ":" + (index + 1) + ": ";
            String[] cells = lines.get(index).split("\t", -1);
            if (cells.length != 6) {
                problems.add(where + "has " + cells.length + " columns; fix: write six tab-separated columns, "
                        + "leaving proof and doc empty when there is none");
                continue;
            }
            Row row = new Row(index + 1, cells[0], cells[1], cells[2], cells[3], cells[4], cells[5]);
            if (!row.capability().matches("[a-z0-9][a-z0-9.-]*"))
                problems.add(where + "capability '" + row.capability() + "' is not a slug; fix: use lowercase "
                        + "letters, digits, dots and hyphens");
            Integer first = seen.putIfAbsent(row.capability(), row.line());
            if (first != null) problems.add(where + "capability " + row.capability() + " duplicates line " + first
                    + "; fix: merge the two rows or rename one");
            if (!domains.contains(row.engine()) && !variants.contains(row.engine())
                    && !TOOLS.contains(row.engine()))
                problems.add(where + "unknown engine '" + row.engine() + "'; fix: use an evidence domain or "
                        + "variant from " + MANIFEST + " or one of " + TOOLS);
            if (row.surface().isBlank() || row.surface().matches(".*[`|].*"))
                problems.add(where + "sdk_surface is empty or holds ` or |; fix: name the API, config key or "
                        + "command, items separated by '; '");
            if (!STATUSES.contains(row.status()))
                problems.add(where + "invalid status '" + row.status() + "'; fix: use one of " + STATUSES);
            boolean planned = row.status().equals("planned");
            if (planned && !row.proof().isEmpty())
                problems.add(where + "a planned row has a proof; fix: mark it partial or exists, or clear proof");
            if (!planned && STATUSES.contains(row.status()) && row.proof().isEmpty())
                problems.add(where + "status " + row.status() + " needs a proof; fix: name a test, spec or smoke "
                        + "that exercises the surface, or mark it planned");
            paths(root, where, "proof", row.proof(), problems);
            paths(root, where, "doc", row.doc(), problems);
            rows.add(row);
        }
        if (rows.isEmpty() && problems.isEmpty()) problems.add(MATRIX + ":2: no rows; fix: add one per capability");
        return rows;
    }

    private static void paths(Path root, String where, String column, String value, List<String> problems) {
        if (value.isEmpty()) return;
        for (String path : value.split(",", -1)) {
            boolean safe = !path.isEmpty() && !path.startsWith("/") && !path.contains("\\")
                    && !path.matches("(.*/)?\\.\\.?(/.*)?") && !path.contains(" ");
            if (!safe) problems.add(where + column + " path '" + path + "' is not a plain repository path; fix: "
                    + "write repository-relative paths separated by commas");
            else if (!Files.exists(root.resolve(path)))
                problems.add(where + column + " path " + path + " does not exist; fix: point it at the moved file"
                        + (column.equals("proof") ? " or mark the row planned and clear proof" : " or clear doc"));
        }
    }

    private static void page(Path root, List<Row> rows, boolean write, List<String> problems) throws IOException {
        Path file = root.resolve(PAGE);
        String text = Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
        int open = text.indexOf(OPEN + "\n"), close = text.indexOf(CLOSE);
        if (open < 0 || close < open) {
            problems.add(PAGE + ": no " + OPEN + " ... " + CLOSE + " block; fix: add both markers on their own "
                    + "lines, then " + REGENERATE);
            return;
        }
        int start = open + OPEN.length() + 1;
        String table = table(rows);
        if (text.substring(start, close).equals(table)) return;
        if (write) {
            Files.writeString(file, text.substring(0, start) + table + text.substring(close), StandardCharsets.UTF_8);
            System.out.println("  playtest parity: wrote " + PAGE);
            return;
        }
        int line = (int) text.substring(0, start).chars().filter(c -> c == '\n').count() + 1;
        problems.add(PAGE + ":" + line + ": the table differs from " + MATRIX + "; fix: " + REGENERATE);
    }

    static String table(List<Row> rows) {
        StringBuilder out = new StringBuilder();
        out.append(rows.size()).append(" capabilities: ").append(summary(rows).replaceAll("([a-z]+)(,|$)", "`$1`$2"))
                .append(".\n\n");
        out.append("| Capability | Engine | SDK surface | Status | Proof | Docs |\n");
        out.append("| --- | --- | --- | --- | --- | --- |\n");
        for (Row row : rows) {
            List<String> surfaces = new ArrayList<>();
            for (String item : row.surface().split("; ")) surfaces.add("`" + item.trim() + "`");
            out.append("| `").append(row.capability()).append("` | `").append(row.engine()).append("` | ")
                    .append(String.join(", ", surfaces)).append(" | ").append(row.status()).append(" | ")
                    .append(links(row.proof())).append(" | ").append(links(row.doc())).append(" |\n");
        }
        return out.toString();
    }

    private static String links(String value) {
        if (value.isEmpty()) return "";
        Path page = Path.of(PAGE).getParent();
        List<String> links = new ArrayList<>();
        for (String path : value.split(","))
            links.add("[`" + path + "`](" + page.relativize(Path.of(path)).toString().replace('\\', '/') + ")");
        return String.join("<br>", links);
    }

    private static String summary(List<Row> rows) {
        List<String> parts = new ArrayList<>();
        for (String status : STATUSES)
            parts.add(rows.stream().filter(row -> row.status().equals(status)).count() + " " + status);
        return String.join(", ", parts);
    }
}
