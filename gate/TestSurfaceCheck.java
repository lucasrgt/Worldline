import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** Rejects unit suites that never run, silently unregistered remote tests and unowned tracked snapshots. */
final class TestSurfaceCheck {
    private static final String TEST_ROOT = "/src/test/java/";

    static void execute(Path root) throws Exception {
        List<Path> tracked = SmokeTrackedFiles.read(root).stream().sorted().toList();
        unitSuites(root, tracked); remoteTests(root, tracked); snapshots(root, tracked);
    }

    /** Reads the tracked test sources and checks them against {@code test.suites}. */
    private static void unitSuites(Path root, List<Path> tracked) throws Exception {
        Properties layers = StrictProperties.load(root.resolve("gate/architecture/layers.properties"));
        Map<String, String> sources = new TreeMap<>();
        for (Path path : tracked) {
            String file = root.relativize(path).toString().replace('\\', '/');
            int at = file.indexOf(TEST_ROOT);
            if (at < 0 || !file.endsWith(".java") || !Files.isRegularFile(path)) continue;
            sources.put(file.substring(at + TEST_ROOT.length(), file.length() - 5).replace('/', '.'),
                    Files.readString(path, StandardCharsets.UTF_8));
        }
        List<String> listed = List.of(layers.getProperty("test.suites", "").trim().split("\\s*,\\s*"));
        List<String> unreached = unreached(listed, sources);
        require(unreached.isEmpty(), "test classes with a main method that no listed suite reaches: " + unreached);
        System.out.println("  unit suites: " + listed.size() + " listed, each with a source; no runnable test class"
                + " is left out");
    }

    /**
     * The test classes with a {@code main} method that would never run: not in {@code listed} and not named,
     * directly or through other test classes, by a listed suite. A listed name without a source fails.
     */
    static List<String> unreached(List<String> listed, Map<String, String> sources) {
        Map<String, Pattern> names = new TreeMap<>();
        for (String type : sources.keySet()) {
            String simple = type.substring(type.lastIndexOf('.') + 1);
            names.put(type, Pattern.compile("\\b" + Pattern.quote(simple) + "\\b"));
        }
        Set<String> reached = new TreeSet<>();
        Deque<String> queue = new ArrayDeque<>();
        for (String suite : listed) {
            require(sources.containsKey(suite), "test.suites names a suite with no source: " + suite);
            require(reached.add(suite), "test.suites lists a suite twice: " + suite);
            queue.add(suite);
        }
        while (!queue.isEmpty()) {
            String text = sources.get(queue.poll());
            for (Map.Entry<String, Pattern> name : names.entrySet())
                if (!reached.contains(name.getKey()) && name.getValue().matcher(text).find()) {
                    reached.add(name.getKey()); queue.add(name.getKey());
                }
        }
        return sources.entrySet().stream().filter(source -> !reached.contains(source.getKey()))
                .filter(source -> source.getValue().contains("static void main(")).map(Map.Entry::getKey).toList();
    }

    private static void remoteTests(Path root, List<Path> tracked) throws Exception {
        Path suite = root.resolve("platform/engine-api/src/test/java/worldline/api/DomainApiTest.java");
        String registry = Files.readString(suite, StandardCharsets.UTF_8); int count = 0;
        for (Path path : tracked) {
            String name = path.getFileName().toString();
            if (!path.startsWith(suite.getParent()) || !name.matches("Remote[A-Za-z0-9]+Test[.]java"))
                continue;
            String type = name.substring(0, name.length() - 5);
            require(occurrences(registry, type + ".run();") == 1,
                    "Remote test is not registered exactly once: " + type);
            String source = Files.readString(path, StandardCharsets.UTF_8);
            require(source.contains("static void run("), "Remote test lacks run entry point: " + type);
            count++;
        }
        require(count > 0, "Remote test discovery found no tests");
        System.out.println("  remote test registry: " + count + " discovered and registered");
    }

    private static void snapshots(Path root, List<Path> tracked) throws Exception {
        int count = 0;
        for (Path snapshot : tracked) {
            if (!snapshot.getFileName().toString().endsWith(".wlsnap")) continue;
            require(snapshot.toString().replace('\\', '/').contains("/__snapshots__/"),
                    "tracked snapshot is outside __snapshots__: " + root.relativize(snapshot));
            Path owner = Path.of(snapshot + ".owner.properties");
            require(tracked.contains(owner), "snapshot lacks tracked owner: " + root.relativize(snapshot));
            Properties values = new Properties();
            try (var reader = Files.newBufferedReader(owner, StandardCharsets.UTF_8)) {
                values.load(reader);
            }
            String sourceName = required(values, "test.source");
            require(sourceName.matches("(?:platform|modules|playtest)/[a-z0-9-]+"
                    + "/src/test/java/[A-Za-z0-9_./-]+Test[.]java"),
                    "unsafe snapshot owner source: " + sourceName);
            Path source = root.resolve(sourceName).normalize();
            require(tracked.contains(source), "snapshot owner source is not tracked: " + sourceName);
            String name = required(values, "snapshot.name");
            require(name.matches("[A-Za-z0-9_.-]+"), "invalid snapshot name: " + name);
            require(Files.readString(source, StandardCharsets.UTF_8)
                    .contains("toMatchSnapshot(\"" + name + "\")"),
                    "snapshot owner no longer declares literal: " + name);
            count++;
        }
        System.out.println("  tracked snapshots: " + count + " owned, 0 orphaned");
    }

    private static int occurrences(String text, String value) {
        int count = 0, from = 0;
        while ((from = text.indexOf(value, from)) >= 0) { count++; from += value.length(); }
        return count;
    }

    private static String required(Properties values, String key) {
        String value = values.getProperty(key, "").trim();
        require(!value.isEmpty(), "missing snapshot owner field: " + key); return value;
    }

    private static void require(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }
}
