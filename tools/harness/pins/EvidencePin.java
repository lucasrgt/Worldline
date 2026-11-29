import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/**
 * One PIN per milestone, bound to the content hash of its evidence and to the official JARs.
 *
 * <p>{@code evidence/manifest.properties} lists each milestone's PIN and evidence files. A PIN's
 * {@code evidence.sha256} is the SHA-256 of the sorted {@code path\tsha256\n} lines of those files.
 * {@code verify} recomputes every hash; {@code seal MILESTONE} rewrites the hash after a reviewed
 * evidence change.
 */
final class EvidencePin {
    static final String MANIFEST = "evidence/manifest.properties";
    static final List<String> REQUIRED = List.of("schema", "milestone", "official.server.sha256",
            "official.client.sha256", "mapped.twin", "jdk", "variant", "evidence.sha256", "inputs",
            "twins", "divergence", "qualified.commit");
    private static final String HEX = "[0-9a-f]{64}";

    private EvidencePin() { }

    public static void main(String[] arguments) throws Exception {
        Path root = Path.of("").toAbsolutePath().normalize();
        if (arguments.length == 0 || arguments.length == 1 && arguments[0].equals("verify")) verify(root);
        else if (arguments.length == 2 && arguments[0].equals("seal")) seal(root, arguments[1]);
        else throw new IllegalArgumentException("usage: EvidencePin [verify|seal MILESTONE]");
    }

    static void verify(Path root) throws Exception {
        Properties manifest = load(root.resolve(MANIFEST));
        require("1".equals(manifest.getProperty("schema")), MANIFEST + " schema must be 1");
        List<String> milestones = list(manifest, "milestones");
        require(!milestones.isEmpty(), MANIFEST + " lists no milestones");
        Properties server = load(root.resolve("artifacts/minecraft-b1.7.3-server.properties"));
        Properties client = load(root.resolve("artifacts/minecraft-b1.7.3-client.properties"));
        for (String milestone : milestones) {
            Path path = root.resolve(value(manifest, milestone + ".pin"));
            Properties pin = load(path);
            for (String key : REQUIRED)
                require(!pin.getProperty(key, "").isBlank(), path + " lacks " + key);
            require(pin.getProperty("schema").equals("2"), path + " schema must be 2");
            require(pin.getProperty("milestone").equals(milestone), path + " names another milestone");
            require(pin.getProperty("official.server.sha256").equals(server.getProperty("expected.sha256")),
                    path + " is bound to another official server JAR");
            require(pin.getProperty("official.client.sha256").equals(client.getProperty("expected.sha256")),
                    path + " is bound to another official client JAR");
            require(pin.getProperty("evidence.sha256").matches(HEX), path + " evidence.sha256 is malformed");
            require(pin.getProperty("divergence").equals("0"), path + " records divergence");
            String actual = evidenceHash(root, list(manifest, milestone + ".evidence"));
            require(actual.equals(pin.getProperty("evidence.sha256")),
                    milestone + " evidence drifted from its PIN: " + actual);
            coverage(path, pin);
        }
        System.out.println("  evidence pins: " + milestones.size() + " milestones bound to official JARs");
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

    static void seal(Path root, String milestone) throws Exception {
        Properties manifest = load(root.resolve(MANIFEST));
        require(list(manifest, "milestones").contains(milestone), "unknown milestone " + milestone);
        Path path = root.resolve(value(manifest, milestone + ".pin"));
        String hash = evidenceHash(root, list(manifest, milestone + ".evidence"));
        List<String> lines = new ArrayList<>(Files.readAllLines(path, StandardCharsets.UTF_8));
        lines.replaceAll(line -> line.startsWith("evidence.sha256=") ? "evidence.sha256=" + hash : line);
        Files.write(path, lines, StandardCharsets.UTF_8);
        System.out.println(milestone + " evidence.sha256=" + hash);
    }

    static String evidenceHash(Path root, List<String> files) throws Exception {
        require(!files.isEmpty(), "a milestone must list evidence files");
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
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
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
