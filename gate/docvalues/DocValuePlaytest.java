import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Playtest release version and the size of the promoted semantic selector catalog. */
final class DocValuePlaytest {
    private static final String RELEASE = "playtest/release/playtest.properties";
    private static final String SELECTORS =
            "playtest/api/src/main/java/org/lazuria/playtest/SemanticSelectors.java";
    private static final Pattern VERSION = Pattern.compile("(?m)^version=([0-9][0-9A-Za-z.-]*)$");
    private static final Pattern SELECTOR = Pattern.compile("(?m)^\\s*add\\(values, \"");

    private DocValuePlaytest() { }

    static void collect(Path root, Map<String, String> out) throws IOException {
        Path release = root.resolve(RELEASE);
        if (Files.isRegularFile(release)) {
            Matcher version = VERSION.matcher(Files.readString(release, StandardCharsets.UTF_8));
            if (version.find()) DocValueFormat.put(out, "playtest.release.version", version.group(1));
        }
        Path selectors = root.resolve(SELECTORS);
        if (Files.isRegularFile(selectors)) {
            Matcher selector = SELECTOR.matcher(Files.readString(selectors, StandardCharsets.UTF_8));
            long count = 0;
            while (selector.find()) count++;
            DocValueFormat.put(out, "playtest.selectors.promoted", DocValueFormat.plain(count));
        }
    }
}
