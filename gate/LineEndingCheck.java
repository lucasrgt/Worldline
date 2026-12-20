import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fails when tracked Java code writes a file with the platform line separator.
 * {@code Files.write(path, lines)} and {@code Files.write(path, lines, charset)} end each line with
 * {@code System.lineSeparator()}: on Windows a PIN, receipt, ledger or trace would hold CRLF, and its
 * bytes and hashes would differ from the ones frozen on Linux. Write the joined text instead, with
 * {@code Files.writeString(path, String.join("\n", lines) + "\n", StandardCharsets.UTF_8)}.
 *
 * <p>A call is rejected, comments and string contents aside, when its third argument is a charset,
 * or when its second argument is a collection factory, ends in {@code toList()}, or is a name the
 * file declares with a collection type. Writers that call {@code println} or {@code newLine} are not
 * covered.
 *
 * <p>The check covers the host tools ({@link HarnessLayout#TOOLS}) and the packaging tools under
 * {@code playtest/packaging/} and {@code release/}. Product modules and game adapters stay out, and so
 * do the smoke scenario sources: they are frozen with their evidence.
 */
final class LineEndingCheck {
    private static final Pattern WRITE = Pattern.compile("\\bFiles\\s*\\.\\s*write\\s*\\(");
    private static final Pattern CHARSET = Pattern.compile("(?i)charset|\\bUTF_8\\b|\\bUS_ASCII\\b|\\bISO_8859_1\\b");
    private static final Pattern FACTORY = Pattern.compile(
            "^(?:java\\.util\\.)?(?:List|Set|Arrays|Collections)\\s*\\.|\\.\\s*toList\\s*\\(\\s*\\)$");
    private static final String COLLECTION = "(?:List|Set|Collection|Iterable|Queue|Deque|ArrayList|LinkedList"
            + "|TreeSet|HashSet|LinkedHashSet|SortedSet|ArrayDeque)";

    private LineEndingCheck() { }

    static void execute(Path root) throws IOException {
        List<String> sites = new ArrayList<>();
        int sources = 0;
        for (Path path : new TreeSet<>(SmokeTrackedFiles.read(root))) {
            String file = root.relativize(path).toString().replace('\\', '/');
            if (!file.endsWith(".java") || !covered(file) || !Files.isRegularFile(path)) continue;
            sources++;
            sites.addAll(scan(file, Files.readString(path, StandardCharsets.UTF_8)));
        }
        if (!sites.isEmpty())
            throw new IllegalStateException("lines written with the platform line separator; join them with"
                    + " \"\\n\" and write the text: " + String.join(", ", sites));
        System.out.println("  line endings: " + sources + " tool sources write no platform line separator");
    }

    /** True for a source whose written files are hashed, locked or frozen. */
    static boolean covered(String file) {
        boolean packaging = file.startsWith("playtest/packaging/") || file.startsWith("release/");
        return (HarnessLayout.tool(file) || packaging) && !file.startsWith(HarnessLayout.SCENARIOS + "/");
    }

    /** Every {@code Files.write} call of one source that takes lines instead of bytes, as file:line. */
    static List<String> scan(String file, String source) {
        String code = CollectionSwapCheck.strip(source, true);
        List<String> sites = new ArrayList<>();
        Matcher write = WRITE.matcher(code);
        while (write.find()) {
            List<String> arguments = arguments(code, write.end());
            if (arguments.size() >= 2 && takesLines(code, arguments))
                sites.add(file + ":" + lineOf(code, write.start()));
        }
        return sites;
    }

    private static boolean takesLines(String code, List<String> arguments) {
        if (arguments.size() >= 3 && CHARSET.matcher(arguments.get(2)).find()) return true;
        String second = arguments.get(1);
        if (FACTORY.matcher(second).find()) return true;
        if (!second.matches("\\w+")) return false;
        String name = Pattern.quote(second);
        Pattern typed = Pattern.compile("\\b" + COLLECTION + "\\s*<[^;{}()=]*>\\s+" + name + "\\b");
        Pattern inferred = Pattern.compile("\\bvar\\s+" + name + "\\s*=\\s*new\\s+" + COLLECTION + "\\b");
        return typed.matcher(code).find() || inferred.matcher(code).find();
    }

    /** The top-level arguments of the call whose opening parenthesis ends at {@code from}. */
    private static List<String> arguments(String code, int from) {
        List<String> arguments = new ArrayList<>();
        int depth = 0, start = from;
        for (int index = from; index < code.length(); index++) {
            char at = code.charAt(index);
            if ("([{".indexOf(at) >= 0) depth++;
            else if (")]}".indexOf(at) >= 0 && depth-- == 0) {
                arguments.add(code.substring(start, index).strip());
                return arguments;
            } else if (at == ',' && depth == 0) {
                arguments.add(code.substring(start, index).strip());
                start = index + 1;
            }
        }
        return List.of();
    }

    private static int lineOf(String code, int offset) {
        int line = 1;
        for (int index = 0; index < offset; index++)
            if (code.charAt(index) == '\n') line++;
        return line;
    }
}
