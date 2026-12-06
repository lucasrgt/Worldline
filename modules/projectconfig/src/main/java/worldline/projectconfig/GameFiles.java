package worldline.projectconfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * The official client and server JARs of a project. Each one comes from, high to low: an explicit front-end
 * value, {@code WORLDLINE_CLIENT_JAR} or {@code WORLDLINE_SERVER_JAR}, {@code game_files}, the old user-config
 * profile, {@code WORLDLINE_ARTIFACT_ROOT/b1.7.3}, then {@code .local/oracles/b1.7.3} in the project.
 */
public final class GameFiles {
    public static final String CLIENT = "minecraft.jar", SERVER = "minecraft_server.jar";
    public final Path client, server;

    private GameFiles(Path client, Path server) { this.client = client; this.server = server; }

    /**
     * Resolves both JARs. {@code explicitClient} and {@code explicitServer} may be null; {@code profile}, when
     * not null, replaces the old user-config profile named by worldline.toml.
     */
    public static GameFiles resolve(ProjectConfig config, ConfigLocations locations, String explicitClient,
            String explicitServer, String profile) throws IOException {
        LegacyConfigFiles.UserProfile legacy = config.legacyProfile();
        if (profile != null && !Files.isRegularFile(locations.userConfig()))
            legacy = LegacyConfigFiles.userProfile(locations.legacyUserConfig(), profile);
        return new GameFiles(
                pick(config, locations, explicitClient, "WORLDLINE_CLIENT_JAR", legacy == null ? null : legacy.client,
                        CLIENT),
                pick(config, locations, explicitServer, "WORLDLINE_SERVER_JAR", legacy == null ? null : legacy.server,
                        SERVER));
    }

    private static Path pick(ProjectConfig config, ConfigLocations locations, String explicit, String variable,
            String legacy, String name) {
        String value = explicit != null && !explicit.trim().isEmpty() ? explicit.trim() : locations.variable(variable);
        if (value != null) return config.project().resolve(value).toAbsolutePath().normalize();
        String folder = config.string("game_files");
        if (!folder.isEmpty()) return Paths.get(folder).resolve(name);
        if (legacy != null) return Paths.get(legacy).toAbsolutePath().normalize();
        String shared = locations.variable("WORLDLINE_ARTIFACT_ROOT");
        if (shared != null) return Paths.get(shared).resolve("b1.7.3").resolve(name).toAbsolutePath().normalize();
        return config.project().resolve(".local/oracles/b1.7.3").resolve(name);
    }
}
