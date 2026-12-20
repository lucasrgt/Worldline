import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fails when a workflow hashes a path that no tracked file matches. A cache key built from such a glob
 * looks keyed on sources and is not: after a folder moves, the key stops changing with them and nothing
 * says so.
 */
final class WorkflowCheck {
    private static final Pattern HASH_FILES = Pattern.compile("hashFiles\\(([^)]*)\\)");
    private static final Pattern QUOTED = Pattern.compile("'([^']+)'");

    private WorkflowCheck() { }

    static void execute(Path root) throws IOException {
        List<String> tracked = new ArrayList<>();
        for (Path path : SmokeTrackedFiles.read(root))
            tracked.add(root.relativize(path).toString().replace('\\', '/'));
        List<String> problems = new ArrayList<>();
        int globs = 0;
        for (String file : tracked) {
            if (!file.startsWith(".github/workflows/") || !file.endsWith(".yml")) continue;
            String text = Files.readString(root.resolve(file), StandardCharsets.UTF_8);
            for (String glob : globs(text)) {
                globs++;
                Pattern pattern = pattern(glob);
                if (tracked.stream().noneMatch(path -> pattern.matcher(path).matches()))
                    problems.add(file + " hashes '" + glob + "', which matches no tracked file");
            }
        }
        if (!problems.isEmpty()) throw new IllegalStateException(String.join("; ", problems));
        System.out.println("  workflows: " + globs + " hashed globs, each matching a tracked file");
    }

    /** The quoted paths of every {@code hashFiles(...)} call; a path written in the caller's folder is kept. */
    static List<String> globs(String workflow) {
        List<String> globs = new ArrayList<>();
        Matcher call = HASH_FILES.matcher(workflow);
        while (call.find()) {
            Matcher quoted = QUOTED.matcher(call.group(1));
            while (quoted.find()) globs.add(quoted.group(1));
        }
        return globs;
    }

    /** A glob as a regular expression: two stars cross folders, one star stays inside a name. */
    static Pattern pattern(String glob) {
        StringBuilder regex = new StringBuilder();
        for (int index = 0; index < glob.length(); index++) {
            char at = glob.charAt(index);
            if (glob.startsWith("**/", index)) { regex.append("(?:.*/)?"); index += 2; }
            else if (glob.startsWith("**", index)) { regex.append(".*"); index++; }
            else if (at == '*') regex.append("[^/]*");
            else regex.append(Pattern.quote(String.valueOf(at)));
        }
        return Pattern.compile(regex.toString());
    }
}
