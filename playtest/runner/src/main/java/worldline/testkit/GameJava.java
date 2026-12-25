package worldline.testkit;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import worldline.testmodel.EvidenceDomain;

/**
 * The Java the official game ran on for the frozen evidence of a domain. The order of a hash table and the text
 * of some numbers change between Java versions, so the same input gives another trace on another Java. The PIN
 * of the domain names the version, and the images, which have no PIN, are on the official one;
 * {@code toolchains/artifacts/game-jdk.properties} says which that is and where it is unpacked.
 */
final class GameJava {
    private static final String FILE = "toolchains/artifacts/game-jdk.properties";
    private static final List<String> VARIABLES = List.of("WORLDLINE_TWIN_JAVA", "WORLDLINE_GAME_JAVA");

    private GameJava() {
    }

    /** Points a recorder at the official Java of {@code domain}, unless the caller chose one. */
    static void select(Path root, EvidenceDomain domain, Map<String, String> environment) throws IOException {
        for (String variable : VARIABLES) {
            if (!environment.getOrDefault(variable, "").isBlank()) {
                return;
            }
        }
        Path toolchain = root.resolve(FILE);
        if (!Files.isRegularFile(toolchain)) {
            return;
        }
        Properties values = load(toolchain);
        Path pin = root.resolve("evidence/b1.7.3/vanilla/" + domain.id() + "/PIN");
        String official = "temurin-" + values.getProperty("canonical.version").trim();
        if (Files.isRegularFile(pin) && !load(pin).getProperty("jdk", "").trim().equals(official)) {
            return;
        }
        Path home = root.resolve(values.getProperty("canonical.local.path").trim());
        if (!Files.isExecutable(home.resolve("bin/java"))) {
            throw new IllegalStateException("the official game runs on " + official + " here; unpack "
                    + values.getProperty("canonical.archive") + " into " + home + " (" + FILE
                    + "), or set " + VARIABLES.get(0));
        }
        environment.put(VARIABLES.get(0), home.toString());
    }

    private static Properties load(Path file) throws IOException {
        Properties values = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            values.load(in);
        }
        return values;
    }
}
