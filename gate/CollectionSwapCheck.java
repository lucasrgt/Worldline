import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fails when harness code hands a game field a collection of another type. An ordered collection
 * (LinkedHashSet, LinkedHashMap, TreeMap, TreeSet) iterates in an order the game's own HashSet or
 * HashMap never produces, so frozen evidence would show behaviour the real game does not have.
 *
 * <p>Two shapes are rejected in tracked {@code tools/harness} sources, comments and string
 * contents aside: a reflective write call (a method named {@code write*} or {@code set*}, such as
 * {@code LockstepSeeds.write} or {@code Field.set}) whose statement constructs an ordered
 * collection, and, in code that emits class files (a ClassWriter, ClassFileTransformer or
 * ClassFile user), an ordered collection's internal name such as {@code "java/util/TreeMap"}.
 *
 * <p>{@value #ALLOWLIST} admits a site with {@code swap.N.file}, {@code swap.N.match} (a substring
 * of the statement) and {@code swap.N.reason} (at least five words). It is empty: an entry that
 * matches no site fails as well.
 */
public final class CollectionSwapCheck {
    static final String ALLOWLIST = "gate/quality/collection-swaps.properties";
    private static final Pattern ORDERED = Pattern.compile(
            "\\bnew\\s+(?:java\\.util\\.)?(?:LinkedHashSet|LinkedHashMap|TreeMap|TreeSet)\\b");
    private static final Pattern WRITE = Pattern.compile(
            "\\.(?:write|set)\\w*\\s*\\(");
    private static final Pattern INTERNAL = Pattern.compile(
            "\"L?java/util/(?:LinkedHashSet|LinkedHashMap|TreeMap|TreeSet)[;\"]");
    private static final Pattern EMITS = Pattern.compile(
            "\\b(?:ClassWriter|ClassFileTransformer|ClassFile\\s*\\.\\s*of)\\b");

    record Site(String file, int line, String statement) {
        @Override
        public String toString() {
            return file + ":" + line + ": " + statement;
        }
    }

    record Entry(String id, String file, String match, String reason) {
    }

    private CollectionSwapCheck() {
    }

    public static void main(String[] arguments) {
        try {
            if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
            Path root = Path.of("").toAbsolutePath().normalize();
            List<Site> sites = new ArrayList<>();
            for (Path path : new TreeSet<>(SmokeTrackedFiles.read(root))) {
                String file = root.relativize(path).toString().replace('\\', '/');
                if (file.startsWith("tools/harness/") && file.endsWith(".java") && Files.isRegularFile(path))
                    sites.addAll(scan(file, Files.readString(path, StandardCharsets.UTF_8)));
            }
            List<Entry> entries = entries(root.resolve(ALLOWLIST));
            check(sites, entries);
            System.out.println("  collection swaps: " + sites.size() + " sites, " + entries.size()
                    + " allowlisted");
        } catch (Exception error) {
            System.err.println("collection swap check failed: " + error.getMessage());
            System.exit(1);
        }
    }

    /** Every swap site of one source file. */
    static List<Site> scan(String file, String source) {
        String literals = strip(source, false), code = strip(source, true);
        List<Site> sites = new ArrayList<>();
        int start = 0;
        for (int index = 0; index <= code.length(); index++) {
            if (index < code.length() && ";{}".indexOf(code.charAt(index)) < 0) continue;
            String statement = code.substring(start, index);
            Matcher write = WRITE.matcher(statement);
            if (write.find() && ORDERED.matcher(statement).find())
                sites.add(site(file, source, start + write.start(), literals.substring(start, index)));
            start = index + 1;
        }
        if (EMITS.matcher(code).find()) {
            Matcher name = INTERNAL.matcher(literals);
            while (name.find()) {
                int from = literals.lastIndexOf('\n', name.start()) + 1;
                int to = literals.indexOf('\n', name.end());
                String line = literals.substring(from, to < 0 ? literals.length() : to);
                sites.add(site(file, source, name.start(), line));
            }
        }
        return sites;
    }

    /** Fails on a site no entry admits, an entry that admits nothing, or an entry without a reason. */
    static void check(List<Site> sites, List<Entry> entries) {
        List<String> problems = new ArrayList<>();
        for (Entry entry : entries) {
            if (entry.reason().split("\\s+").length < 5)
                problems.add(entry.id() + " needs a written reason of at least five words");
            if (sites.stream().noneMatch(site -> admits(entry, site)))
                problems.add(entry.id() + " matches no swap site (remove it)");
        }
        for (Site site : sites)
            if (entries.stream().noneMatch(entry -> admits(entry, site)))
                problems.add("game collection type swap: " + site);
        if (!problems.isEmpty()) throw new IllegalStateException(String.join("; ", problems));
    }

    static List<Entry> entries(Path allowlist) throws Exception {
        Properties properties = StrictProperties.load(allowlist);
        List<Entry> entries = new ArrayList<>();
        for (String key : new TreeSet<>(properties.stringPropertyNames())) {
            if (!key.matches("swap\\.\\d+\\.(file|match|reason)"))
                throw new IllegalStateException(ALLOWLIST + " has an unknown key " + key);
            if (!key.endsWith(".file")) continue;
            String id = key.substring(0, key.length() - 5);
            entries.add(new Entry(id, properties.getProperty(key).trim(),
                    properties.getProperty(id + ".match", "").trim(),
                    properties.getProperty(id + ".reason", "").trim()));
        }
        for (Entry entry : entries)
            if (entry.match().isEmpty()) throw new IllegalStateException(entry.id() + " lacks match");
        return entries;
    }

    private static boolean admits(Entry entry, Site site) {
        return entry.file().equals(site.file()) && site.statement().contains(entry.match());
    }

    private static Site site(String file, String source, int offset, String text) {
        int line = 1;
        for (int index = 0; index < offset; index++)
            if (source.charAt(index) == '\n') line++;
        return new Site(file, line, text.strip().replaceAll("\\s+", " "));
    }

    /** Blanks comments, and with {@code strings} also string and char contents, keeping offsets. */
    static String strip(String source, boolean strings) {
        StringBuilder out = new StringBuilder(source);
        for (int index = 0; index < source.length(); index++) {
            char at = source.charAt(index), next = index + 1 < source.length() ? source.charAt(index + 1) : 0;
            int end;
            if (at == '/' && next == '/') {
                end = source.indexOf('\n', index);
                end = end < 0 ? source.length() : end;
            } else if (at == '/' && next == '*') {
                end = source.indexOf("*/", index + 2);
                end = end < 0 ? source.length() : end + 2;
            } else if (source.startsWith("\"\"\"", index)) {
                end = source.indexOf("\"\"\"", index + 3);
                end = end < 0 ? source.length() : end;
                if (strings)
                    blank(out, index + 3, end);
                index = end + 2;
                continue;
            } else if (at == '"' || at == '\'') {
                end = index + 1;
                while (end < source.length() && source.charAt(end) != at)
                    end += source.charAt(end) == '\\' ? 2 : 1;
                if (strings)
                    blank(out, index + 1, Math.min(end, source.length()));
                index = end;
                continue;
            } else {
                continue;
            }
            blank(out, index, end);
            index = end - 1;
        }
        return out.toString();
    }

    private static void blank(StringBuilder out, int from, int to) {
        for (int index = from; index < to; index++)
            if (out.charAt(index) != '\n') out.setCharAt(index, ' ');
    }
}
