import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Shrink-only counts (frozen scenarios, lint suppressions, duplicated method bodies) and grow-only
 * coverage floors. A count that falls must be lowered in the same change; one that grows fails.
 */
final class RatchetCheck {
    static final String POLICY = "gate/architecture/ratchets.properties";
    private static final Pattern METHOD = Pattern.compile(
            "\\n    (?:(?:public|private|protected|static|final|synchronized) )+[\\w<>\\[\\], ?]+ \\w+\\([^)]*\\)"
                    + "(?: throws [\\w., ]+)? \\{\\n");
    /** Products, drivers, the harness and TestKit: the trees the duplicate and suppression counts cover. */
    private static final List<String> SOURCES = sources();

    private static List<String> sources() {
        List<String> trees = new ArrayList<>(List.of("platform", "modules", "playtest"));
        trees.addAll(HarnessLayout.ADAPTERS);
        trees.addAll(HarnessLayout.HARNESS);
        return trees;
    }

    private RatchetCheck() { }

    static void execute(Path root) throws Exception {
        Properties policy = StrictProperties.load(root.resolve(POLICY));
        List<String> problems = new ArrayList<>();
        int smokes = SmokeDiscovery.discover(root).size();
        int suppressions = 0, duplicates = 0;
        Map<String, Integer> bodies = new HashMap<>();
        for (String base : SOURCES)
            try (Stream<Path> paths = Files.isDirectory(root.resolve(base)) ? Files.walk(root.resolve(base))
                    : Stream.empty()) {
                for (Path file : paths.filter(path -> path.toString().endsWith(".java"))
                        .filter(path -> !HarnessLayout.tool(root.relativize(path).toString().replace('\\', '/'))
                                || HarnessLayout.harness(root.relativize(path).toString().replace('\\', '/')))
                        .toList()) {
                    String text = Files.readString(file, StandardCharsets.UTF_8);
                    suppressions += count(text, "@SuppressWarnings");
                    for (String body : bodies(text)) if (bodies.merge(body, 1, Integer::sum) > 1) duplicates++;
                }
            }
        shrink(policy, "frozen.smokes", smokes, problems);
        shrink(policy, "lint.suppressions", suppressions, problems);
        shrink(policy, "duplicate.method.bodies", duplicates, problems);
        Properties manifest = StrictProperties.load(root.resolve(EvidencePin.MANIFEST));
        for (String key : policy.stringPropertyNames()) {
            if (!key.startsWith("coverage.floor.")) continue;
            String rest = key.substring("coverage.floor.".length());
            String entry = rest.substring(0, rest.indexOf('@')), metric = rest.substring(rest.indexOf('@') + 1);
            Properties pin = StrictProperties.load(root.resolve(manifest.getProperty(entry + ".pin")));
            String floor = pin.getProperty("coverage.floor." + metric);
            if (floor == null || Double.parseDouble(floor) < Double.parseDouble(policy.getProperty(key)))
                problems.add(entry + " coverage.floor." + metric + " fell below " + policy.getProperty(key));
        }
        if (!problems.isEmpty()) throw new IllegalStateException(String.join("; ", problems));
        System.out.println("  ratchets: " + smokes + " frozen smokes, " + suppressions + " suppressions, "
                + duplicates + " duplicated bodies");
    }

    private static void shrink(Properties policy, String key, int actual, List<String> problems) {
        int baseline = Integer.parseInt(policy.getProperty(key, "-1"));
        if (actual != baseline) problems.add(key + " is " + actual + ", ratchet says " + baseline
                + (actual > baseline ? "; it may not grow" : "; lower it in this change"));
    }

    private static List<String> bodies(String text) {
        List<String> found = new ArrayList<>();
        Matcher matcher = METHOD.matcher(text);
        while (matcher.find()) {
            int end = text.indexOf("\n    }\n", matcher.end());
            if (end < 0) continue;
            String body = text.substring(matcher.end(), end).replaceAll("\\s+", " ").trim();
            if (body.length() >= 200) found.add(body);
        }
        return found;
    }

    private static int count(String text, String token) {
        int count = 0;
        for (int index = text.indexOf(token); index >= 0; index = text.indexOf(token, index + 1)) count++;
        return count;
    }
}
