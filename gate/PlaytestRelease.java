import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.jar.JarFile;

/** Checks the packaged Playtest artifacts against the per-entry hashes in the release lock. */
final class PlaytestRelease {
    static final String LOCK = "playtest/release/playtest-artifacts.lock";
    private static final String[] ARTIFACTS = {"api", "runner", "provider"};

    private PlaytestRelease() { }

    static void validateDirectory(Path root, Path output) throws Exception {
        Properties lock = StrictProperties.load(root.resolve(LOCK));
        Properties release = StrictProperties.load(root.resolve("playtest/release/playtest.properties"));
        require("1".equals(lock.getProperty("schema"))
                && release.getProperty("version", "").equals(lock.getProperty("version")),
                "Playtest artifact lock does not match playtest/release/playtest.properties");
        for (String artifact : ARTIFACTS) {
            String prefix = "artifact." + artifact + ".";
            Path jar = output.resolve(required(lock, prefix + "file"));
            require(Files.isRegularFile(jar) && Files.size(jar) == Long.parseLong(
                    required(lock, prefix + "bytes")), "Playtest artifact size drift: " + artifact);
            require(HexDigest.sha256Hex(Files.readAllBytes(jar)).equals(required(lock, prefix + "sha256")),
                    "Playtest artifact hash drift: " + artifact);
            try (JarFile archive = new JarFile(jar.toFile())) {
                var entries = archive.stream().filter(entry -> !entry.isDirectory()).toList();
                require(entries.size() == Integer.parseInt(required(lock, prefix + "entry.count")),
                        "Playtest artifact entry census drift: " + artifact);
                for (var entry : entries) try (var input = archive.getInputStream(entry)) {
                    require(HexDigest.sha256Hex(input.readAllBytes()).equals(
                            required(lock, prefix + "entry." + entry.getName())),
                            "Playtest artifact entry drift: " + entry.getName());
                }
            }
        }
        System.out.println("  Playtest " + release.getProperty("version") + ": artifacts match " + LOCK);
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
