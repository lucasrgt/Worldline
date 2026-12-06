import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Orchestrates bytecode-derived extraction of all 10 Beta 1.7.3 subsystem kinds from the official
 * client and dedicated-server JARs mapped through RetroMCP {@code mappings.tiny}.
 */
final class SubsystemExtractor {
    static final List<String> KINDS = List.of(
            "gui-screen", "game-setting", "renderer", "particle", "sound",
            "texture-fx", "overlay", "achievement-stat", "client-file", "server-periodic");
    static final Set<String> DOMAINS = Set.of(
            "server-simulation", "client-simulation", "protocol", "worldgen", "saves", "rendering");
    static final Set<String> STATUSES = Set.of("COVERED", "PARTIAL", "UNCOVERED");
    static final String CLIENT_DESC = "games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties";
    static final String SERVER_DESC = "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties";

    private SubsystemExtractor() { }

    static List<Item> extractFromRepo(Path root) throws IOException {
        Path clientJar = officialJar(root, CLIENT_DESC);
        Path serverJar = officialJar(root, SERVER_DESC);
        Path tiny = root.resolve(SubsystemMappings.TINY_PATH);
        if (clientJar == null || !Files.isRegularFile(clientJar))
            throw new IllegalStateException("missing official client JAR");
        if (serverJar == null || !Files.isRegularFile(serverJar))
            throw new IllegalStateException("missing official server JAR");
        if (!Files.isRegularFile(tiny))
            throw new IllegalStateException("missing RetroMCP mappings: " + SubsystemMappings.TINY_PATH);
        return extract(clientJar, serverJar, tiny);
    }

    static List<Item> extract(Path clientJar, Path serverJar, Path tinyPath) throws IOException {
        Map<String, SubsystemClassFile.ClassInfo> clientClasses = SubsystemClassFile.readJar(clientJar);
        Map<String, SubsystemClassFile.ClassInfo> serverClasses = SubsystemClassFile.readJar(serverJar);
        SubsystemMappings clientMap = SubsystemMappings.loadClient(tinyPath);
        SubsystemMappings serverMap = SubsystemMappings.loadServer(tinyPath);
        return extractFromModels(clientClasses, clientMap, serverClasses, serverMap);
    }

    static List<Item> extractFromModels(
            Map<String, SubsystemClassFile.ClassInfo> clientClasses, SubsystemMappings clientMap,
            Map<String, SubsystemClassFile.ClassInfo> serverClasses, SubsystemMappings serverMap) {
        Map<String, Item> items = new TreeMap<>();
        SubsystemBytecodeClient.extractAll(clientClasses, clientMap, items);
        SubsystemBytecodeShared.extractAll(clientClasses, clientMap, serverClasses, serverMap, items);
        return items.values().stream().sorted().toList();
    }

    static boolean localInputsPresent(Path root) throws IOException {
        Path clientJar = officialJar(root, CLIENT_DESC);
        Path serverJar = officialJar(root, SERVER_DESC);
        Path tiny = root.resolve(SubsystemMappings.TINY_PATH);
        return clientJar != null && Files.isRegularFile(clientJar)
                && serverJar != null && Files.isRegularFile(serverJar)
                && Files.isRegularFile(tiny);
    }

    static Path officialJar(Path root, String descriptorPath) throws IOException {
        Path file = root.resolve(descriptorPath);
        if (!Files.isRegularFile(file)) return null;
        String value = StrictProperties.load(file).getProperty("local.path", "").trim();
        return value.isEmpty() ? null : root.resolve(value).normalize();
    }

    static void put(Map<String, Item> out, String kind, String subsystem, String member, String domain) {
        String key = kind + "\t" + subsystem;
        out.putIfAbsent(key, new Item(subsystem, kind, member, domain));
    }

    static String keyOf(String kind, String subsystem) { return kind + "\t" + subsystem; }

    record Item(String subsystem, String kind, String classOrMember, String domain)
            implements Comparable<Item> {
        private static final Comparator<Item> ORDER = Comparator
                .comparingInt((Item i) -> KINDS.indexOf(i.kind()))
                .thenComparing(Item::subsystem);

        @Override public int compareTo(Item other) { return ORDER.compare(this, other); }
    }
}
