import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/**
 * One PIN per (variant, domain) of a game version, bound to the content hash of its evidence and
 * to the official JARs.
 *
 * <p>{@code evidence/manifest.properties} lists each {@code <variant>/<domain>} entry with its PIN
 * and evidence files. A PIN's {@code evidence.sha256} is the SHA-256 of the sorted
 * {@code path\tsha256\n} lines of those files. {@code verify} recomputes every hash;
 * {@code seal VARIANT/DOMAIN} rewrites the hash after a reviewed evidence change.
 */
final class EvidencePin {
    static final String MANIFEST = "evidence/manifest.properties";
    static final List<String> REQUIRED = List.of("schema", "game", "variant", "domain",
            "official.server.sha256",
            "official.client.sha256", "mapped.twin", "jdk", "variant", "evidence.sha256", "inputs",
            "twins", "divergence", "qualified.commit");
    private static final String HEX = "[0-9a-f]{64}";

    private EvidencePin() { }

    public static void main(String[] arguments) throws Exception {
        Path root = Path.of("").toAbsolutePath().normalize();
        if (arguments.length == 0 || arguments.length == 1 && arguments[0].equals("verify")) verify(root);
        else if (arguments.length == 2 && arguments[0].equals("seal")) seal(root, arguments[1]);
        else throw new IllegalArgumentException("usage: EvidencePin [verify|seal VARIANT/DOMAIN]");
    }

    static void verify(Path root) throws Exception {
        Properties manifest = load(root.resolve(MANIFEST));
        require("1".equals(manifest.getProperty("schema")), MANIFEST + " schema must be 1");
        String game = value(manifest, "game");
        List<String> entries = list(manifest, "entries");
        require(!entries.isEmpty(), MANIFEST + " lists no entries");
        Properties server = load(root.resolve("artifacts/minecraft-b1.7.3-server.properties"));
        Properties client = load(root.resolve("artifacts/minecraft-b1.7.3-client.properties"));
        for (String entry : entries) {
            require(entry.matches("[a-z0-9+.-]+/[a-z-]+"), "entry is not <variant>/<domain>: " + entry);
            Path path = root.resolve(value(manifest, entry + ".pin"));
            Properties pin = load(path);
            for (String key : REQUIRED)
                require(!pin.getProperty(key, "").isBlank(), path + " lacks " + key);
            require(pin.getProperty("schema").equals("2") || pin.getProperty("schema").equals("3"),
                    path + " schema must be 2 (vanilla) or 3 (a loader or mod set)");
            require(pin.getProperty("schema").equals("3") != pin.getProperty("variant").equals("vanilla"),
                    path + " uses schema 3 exactly when its variant is not vanilla");
            if (pin.getProperty("schema").equals("3")) modSet(root, path, pin);
            require(pin.getProperty("game").equals(game)
                    && entry.equals(pin.getProperty("variant") + "/" + pin.getProperty("domain")),
                    path + " names another game, variant or domain");
            require(pin.getProperty("official.server.sha256").equals(server.getProperty("expected.sha256")),
                    path + " is bound to another official server JAR");
            require(pin.getProperty("official.client.sha256").equals(client.getProperty("expected.sha256")),
                    path + " is bound to another official client JAR");
            require(pin.getProperty("evidence.sha256").matches(HEX), path + " evidence.sha256 is malformed");
            require(pin.getProperty("divergence").equals("0"), path + " records divergence");
            require(!list(manifest, entry + ".producers").isEmpty()
                    && !manifest.getProperty(entry + ".qualify", "").isBlank(),
                    entry + " must declare producers and a qualify command");
            String actual = evidenceHash(root, list(manifest, entry + ".evidence"));
            require(actual.equals(pin.getProperty("evidence.sha256")),
                    entry + " evidence drifted from its PIN: " + actual);
            coverage(path, pin);
        }
        System.out.println("  evidence pins: " + entries.size() + " " + game + " entries bound to official JARs");
    }

    /**
     * Schema 3 binds the exact loader and mod set: {@code loader.N}, {@code library.N} (a runtime
     * library of a Knot launch) and {@code mod.N} are
     * {@code id@sha256} of descriptors under artifacts/loaders and artifacts/mods, plus the
     * configuration hash and a claim of {@code loader-neutral} or {@code native-era}.
     */
    static void modSet(Path root, Path path, Properties pin) throws IOException {
        for (String key : List.of("claim", "loader.launch", "loader.1", "mod.config.sha256"))
            require(!pin.getProperty(key, "").isBlank(), path + " lacks " + key);
        require(List.of("loader-neutral", "native-era").contains(pin.getProperty("claim")),
                path + " claim must be loader-neutral or native-era");
        require(pin.getProperty("mod.config.sha256").matches(HEX), path + " mod.config.sha256 is malformed");
        for (String kind : List.of("loader", "library", "mod"))
            for (int index = 1; pin.containsKey(kind + "." + index); index++) {
                String[] part = pin.getProperty(kind + "." + index).split("@");
                Path descriptor = root.resolve(kind.equals("mod") ? "artifacts/mods" : "artifacts/loaders")
                        .resolve(part[0] + ".properties");
                require(part.length == 2 && Files.isRegularFile(descriptor)
                        && part[1].equals(load(descriptor).getProperty("expected.sha256")),
                        path + " " + kind + "." + index + " is not a pinned descriptor id@sha256");
            }
    }

    /** Every {@code coverage.X=covered/total} must meet its {@code coverage.floor.X} percentage. */
    static void coverage(Path path, Properties pin) {
        for (String key : pin.stringPropertyNames()) {
            if (!key.startsWith("coverage.floor.")) continue;
            String metric = key.substring("coverage.floor.".length());
            String measured = pin.getProperty("coverage." + metric, "");
            require(measured.matches("\\d+/\\d+"), path + " lacks coverage." + metric);
            String[] parts = measured.split("/");
            double percent = 100.0 * Long.parseLong(parts[0]) / Math.max(1, Long.parseLong(parts[1]));
            require(percent >= Double.parseDouble(pin.getProperty(key)),
                    path + " coverage." + metric + " is below its floor");
        }
    }

    static void seal(Path root, String entry) throws Exception {
        Properties manifest = load(root.resolve(MANIFEST));
        require(list(manifest, "entries").contains(entry), "unknown entry " + entry);
        Path path = root.resolve(value(manifest, entry + ".pin"));
        String hash = evidenceHash(root, list(manifest, entry + ".evidence"));
        List<String> lines = new ArrayList<>(Files.readAllLines(path, StandardCharsets.UTF_8));
        lines.replaceAll(line -> line.startsWith("evidence.sha256=") ? "evidence.sha256=" + hash : line);
        Files.write(path, lines, StandardCharsets.UTF_8);
        System.out.println(entry + " evidence.sha256=" + hash);
    }

    static String evidenceHash(Path root, List<String> files) throws Exception {
        require(!files.isEmpty(), "an entry must list evidence files");
        Map<String, String> sorted = new TreeMap<>();
        for (String file : files) {
            require(!file.contains("..") && !file.startsWith("/"), "evidence path escapes the root: " + file);
            Path path = root.resolve(file);
            require(Files.isRegularFile(path), "evidence file is missing: " + file);
            sorted.put(file, sha256(Files.readAllBytes(path)));
        }
        StringBuilder listing = new StringBuilder();
        sorted.forEach((file, hash) -> listing.append(file).append('\t').append(hash).append('\n'));
        return sha256(listing.toString().getBytes(StandardCharsets.UTF_8));
    }

    static String sha256(byte[] bytes) throws Exception {
        return HexDigest.sha256Hex(bytes);
    }

    static List<String> list(Properties properties, String key) {
        String raw = properties.getProperty(key, "").trim();
        return raw.isEmpty() ? List.of() : Arrays.stream(raw.split(",")).map(String::trim).toList();
    }

    private static String value(Properties properties, String key) {
        String raw = properties.getProperty(key, "").trim();
        require(!raw.isEmpty(), MANIFEST + " lacks " + key);
        return raw;
    }

    static Properties load(Path path) throws IOException {
        require(Files.isRegularFile(path), "missing " + path);
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) { properties.load(reader); }
        return properties;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
