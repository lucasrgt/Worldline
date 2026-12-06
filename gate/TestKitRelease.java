import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.jar.JarFile;

/** Checks the packaged TestKit artifacts against the per-entry hashes in the release lock. */
final class TestKitRelease {
    static final String LOCK = "playtest/release/testkit-artifacts.lock";
    private static final String[] ARTIFACTS = {"api", "runner", "provider"};

    private TestKitRelease() { }

    static void validateDirectory(Path root, Path output) throws Exception {
        Properties lock = StrictProperties.load(root.resolve(LOCK));
        Properties release = StrictProperties.load(root.resolve("playtest/release/testkit.properties"));
        require("1".equals(lock.getProperty("schema"))
                && release.getProperty("version", "").equals(lock.getProperty("version")),
                "TestKit artifact lock does not match playtest/release/testkit.properties");
        for (String artifact : ARTIFACTS) {
            String prefix = "artifact." + artifact + ".";
            Path jar = output.resolve(required(lock, prefix + "file"));
            require(Files.isRegularFile(jar) && Files.size(jar) == Long.parseLong(
                    required(lock, prefix + "bytes")), "TestKit artifact size drift: " + artifact);
            require(HexDigest.sha256Hex(Files.readAllBytes(jar)).equals(required(lock, prefix + "sha256")),
                    "TestKit artifact hash drift: " + artifact);
            try (JarFile archive = new JarFile(jar.toFile())) {
                var entries = archive.stream().filter(entry -> !entry.isDirectory()).toList();
                require(entries.size() == Integer.parseInt(required(lock, prefix + "entry.count")),
                        "TestKit artifact entry census drift: " + artifact);
                for (var entry : entries) try (var input = archive.getInputStream(entry)) {
                    require(HexDigest.sha256Hex(input.readAllBytes()).equals(
                            required(lock, prefix + "entry." + entry.getName())),
                            "TestKit artifact entry drift: " + entry.getName());
                }
            }
        }
        System.out.println("  TestKit " + release.getProperty("version") + ": artifacts match " + LOCK);
    }

    private static String required(Properties values, String key) {
        String value = values.getProperty(key);
        require(value != null && !value.isBlank(), "missing " + key);
        return value;
    }

    private static void require(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }
}
