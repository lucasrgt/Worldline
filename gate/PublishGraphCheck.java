import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Asserts that the Gradle publish project graph matches gate/architecture/layers.properties. */
public final class PublishGraphCheck {
    static final Map<String, List<String>> ARTIFACT_MODULES = orderedArtifacts();
    static final Map<String, Set<String>> EXTRA_ARTIFACTS = orderedExtraArtifacts();
    private static final Pattern INCLUDE_PROJECT = Pattern.compile("include\\(\"([^\"]+)\"\\)");
    private static final Pattern DEPENDENCY_PROJECT = Pattern.compile("project\\(\":([a-z0-9-]+)\"\\)");

    private PublishGraphCheck() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        execute(Path.of(".").toAbsolutePath().normalize());
    }

    static void execute(Path root) throws IOException {
        List<String> problems = check(root);
        if (!problems.isEmpty()) throw new IllegalStateException(String.join("\n", problems));
        System.out.println("  publish graph matches gate/architecture/layers.properties");
    }

    static List<String> check(Path root) throws IOException {
        List<String> problems = new ArrayList<>();
        Properties layers = loadProperties(root.resolve("gate/architecture/layers.properties"));
        Map<String, String> moduleToArtifact = mapModules(layers, problems);
        Map<String, Set<String>> expected = expectedDependencies(layers, moduleToArtifact);

        Path settings = root.resolve("settings.gradle.kts");
        if (!Files.isRegularFile(settings)) {
            problems.add("missing settings.gradle.kts");
            return problems;
        }
        Set<String> included = parseIncludes(Files.readString(settings, StandardCharsets.UTF_8));
        for (String artifact : expected.keySet()) {
            if (!included.contains(":" + artifact))
                problems.add("settings.gradle.kts does not include :" + artifact);
            Path buildFile = root.resolve("publish").resolve(artifact).resolve("build.gradle.kts");
            if (!Files.isRegularFile(buildFile)) {
                problems.add("missing publish/" + artifact + "/build.gradle.kts");
                continue;
            }
            Set<String> actual = parseDependencies(Files.readString(buildFile, StandardCharsets.UTF_8));
            Set<String> want = expected.get(artifact);
            if (!actual.equals(want)) {
                problems.add("publish/" + artifact + "/build.gradle.kts dependencies " + actual
                        + " differ from layers.properties closure " + want);
            }
        }
        return problems;
    }

    static Map<String, Set<String>> expectedDependencies(Properties layers, Map<String, String> moduleToArtifact) {
        Map<String, Set<String>> expected = new LinkedHashMap<>();
        for (String artifact : ARTIFACT_MODULES.keySet()) expected.put(artifact, new TreeSet<>());
        for (var entry : ARTIFACT_MODULES.entrySet()) {
            String sourceArtifact = entry.getKey();
            for (String module : entry.getValue()) {
                for (String dep : splitCsv(layers.getProperty("module." + module + ".dependencies", ""))) {
                    String targetArtifact = moduleToArtifact.get(dep);
                    if (targetArtifact != null && !targetArtifact.equals(sourceArtifact)) {
                        expected.get(sourceArtifact).add(targetArtifact);
                    }
                }
            }
        }
        for (var extra : EXTRA_ARTIFACTS.entrySet()) {
            expected.put(extra.getKey(), new TreeSet<>(extra.getValue()));
        }
        return expected;
    }

    private static Map<String, String> mapModules(Properties layers, List<String> problems) {
        Set<String> declared = new LinkedHashSet<>(splitCsv(layers.getProperty("modules", "")));
        Map<String, String> mapping = new LinkedHashMap<>();
        for (var entry : ARTIFACT_MODULES.entrySet()) {
            for (String module : entry.getValue()) {
                if (!declared.contains(module))
                    problems.add("artifact " + entry.getKey() + " names undeclared module " + module);
                String previous = mapping.put(module, entry.getKey());
                if (previous != null)
                    problems.add("module " + module + " assigned to both " + previous + " and " + entry.getKey());
            }
        }
        for (String module : declared) {
            if (!mapping.containsKey(module))
                problems.add("layers.properties module has no publish artifact: " + module);
        }
        return mapping;
    }

    private static Set<String> parseIncludes(String text) {
        Set<String> result = new LinkedHashSet<>();
        Matcher matcher = INCLUDE_PROJECT.matcher(text);
        while (matcher.find()) result.add(matcher.group(1));
        return result;
    }

    private static Set<String> parseDependencies(String text) {
        Set<String> result = new TreeSet<>();
        Matcher matcher = DEPENDENCY_PROJECT.matcher(text);
        while (matcher.find()) result.add(matcher.group(1));
        return result;
    }

    private static List<String> splitCsv(String raw) {
        List<String> items = new ArrayList<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) items.add(trimmed);
        }
        return items;
    }

    private static Properties loadProperties(Path path) throws IOException {
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            props.load(reader);
        }
        return props;
    }

    private static Map<String, List<String>> orderedArtifacts() {
        Map<String, List<String>> map = new LinkedHashMap<>();
        map.put("worldline-api", List.of("api", "extensions"));
        map.put("worldline-engine", List.of("optimization", "invariants", "symbolgraph", "semantics",
                "trace", "kernel", "reproduction", "mods", "analysis", "modtest", "minimization",
                "atlas", "fuzz", "profiling", "coverage"));
        map.put("worldline-spec", List.of("testmodel", "testapi", "smoketest"));
        map.put("worldline-runner", List.of("testkit"));
        map.put("worldline-cli", List.of("projectconfig", "cli"));
        return map;
    }

    private static Map<String, Set<String>> orderedExtraArtifacts() {
        Map<String, Set<String>> map = new LinkedHashMap<>();
        map.put("worldline-provider-b173-server-lifecycle", Set.of("worldline-api", "worldline-spec"));
        map.put("worldline-provider-b173-client", Set.of());
        map.put("worldline-provider-stationapi", Set.of());
        map.put("worldline-provider-modloader-forge", Set.of());
        return map;
    }
}
