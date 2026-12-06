import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/** Every Java package and tool directory has exactly one registered owner with a real name. */
final class ResponsibilityCheck {
    static final String POLICY = "gate/architecture/responsibilities.properties";
    private static final Set<String> FILLER = Set.of("util", "utils", "misc", "helper", "helpers",
            "extra", "common", "stuff", "tmp", "other", "shared");

    private ResponsibilityCheck() { }

    static void execute(Path root) throws Exception {
        Properties policy = StrictProperties.load(root.resolve(POLICY));
        if (!"1".equals(policy.getProperty("schema"))) throw new IllegalStateException(POLICY + " schema");
        Map<String, Set<String>> owners = packages(root);
        Set<String> problems = new TreeSet<>();
        for (Map.Entry<String, Set<String>> entry : owners.entrySet()) {
            String declared = policy.getProperty("package." + entry.getKey());
            if (declared == null) { problems.add("unregistered package " + entry.getKey()); continue; }
            Set<String> extra = new HashSet<>(entry.getValue());
            if (!extra.remove(declared)) problems.add(entry.getKey() + " is not in its owner " + declared);
            Set<String> debt = new HashSet<>(EvidencePin.list(policy, "debt." + entry.getKey()));
            if (!extra.equals(debt)) problems.add(entry.getKey() + " owners " + extra + " differ from debt " + debt);
        }
        for (String key : policy.stringPropertyNames()) {
            String name = key.substring(key.indexOf('.') + 1);
            if (key.startsWith("package.") && !owners.containsKey(name)) problems.add("stale package " + name);
            if (key.startsWith("debt.") && !owners.containsKey(name)) problems.add("stale debt " + name);
            if (key.startsWith("dir.") && !Files.isDirectory(root.resolve(name))) problems.add("stale dir " + name);
            String last = name.substring(Math.max(name.lastIndexOf('.'), name.lastIndexOf('/')) + 1);
            if (FILLER.contains(last)) problems.add("filler name " + name);
        }
        for (String parent : List.of("gate", "oracles", "census", "games", "loaders", "toolchains", "playtest"))
            try (Stream<Path> children = Files.list(root.resolve(parent))) {
                for (Path child : children.filter(Files::isDirectory).toList()) {
                    String relative = root.relativize(child).toString().replace('\\', '/');
                    if (policy.getProperty("dir." + relative) == null) problems.add("unregistered dir " + relative);
                }
            }
        if (!problems.isEmpty()) throw new IllegalStateException(String.join("; ", problems));
        System.out.println("  responsibilities: " + owners.size() + " packages, one owner each");
    }

    private static Map<String, Set<String>> packages(Path root) throws Exception {
        Map<String, Set<String>> owners = new HashMap<>();
        List<String> bases = new ArrayList<>(List.of("platform", "modules"));
        bases.addAll(HarnessLayout.PLAYTEST.values());
        bases.addAll(HarnessLayout.ADAPTERS);
        for (String base : bases)
            if (Files.isDirectory(root.resolve(base)))
            try (Stream<Path> paths = Files.walk(root.resolve(base))) {
                for (Path file : paths.filter(path -> path.toString().endsWith(".java")).toList()) {
                    List<String> parts = List.of(root.relativize(file).toString().replace('\\', '/').split("/"));
                    int java = parts.lastIndexOf("java");
                    if (java < 0 || java < 2 || !parts.get(java - 2).equals("src")) continue;
                    String name = String.join(".", parts.subList(java + 1, parts.size() - 1));
                    String owner = String.join("/", parts.subList(0, java - 2));
                    owners.computeIfAbsent(name, key -> new HashSet<>()).add(owner);
                }
            }
        return owners;
    }
}
