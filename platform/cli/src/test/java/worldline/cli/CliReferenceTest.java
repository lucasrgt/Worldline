package worldline.cli;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Every command the usage names has a row in the reference page, and the page names no other. */
final class CliReferenceTest {
    private static final Path PAGE = Paths.get("docs/reference/cli.md");

    private CliReferenceTest() {}

    static void run() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int status = WorldlineCli.run(new String[0], System.out, new PrintStream(bytes, true, "UTF-8"));
        require(status == 2, "usage status");
        Set<String> used = names("worldline ([a-z][a-z-]*)", bytes.toString("UTF-8"));
        String page = new String(Files.readAllBytes(PAGE), StandardCharsets.UTF_8);
        Set<String> documented = names("(?m)^\\| `worldline ([a-z][a-z-]*)` \\|", page);
        require(used.equals(documented), PAGE + " and the usage differ: usage " + used + ", page " + documented);
    }

    private static Set<String> names(String pattern, String text) {
        Set<String> names = new TreeSet<String>();
        Matcher matcher = Pattern.compile(pattern).matcher(text);
        while (matcher.find()) names.add(matcher.group(1));
        return names;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
