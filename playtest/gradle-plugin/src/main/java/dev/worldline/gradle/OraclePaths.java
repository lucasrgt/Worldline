package dev.worldline.gradle;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.gradle.api.GradleException;
import org.gradle.api.Project;
import worldline.projectconfig.ConfigLoader;
import worldline.projectconfig.ConfigLocations;
import worldline.projectconfig.GameFiles;

/** Official JAR paths: Gradle property, environment, playtest.toml or user config, then local drop zone. */
final class OraclePaths {
    static final String CLIENT_SHA256 = "af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c";
    static final String SERVER_SHA256 = "033a127e4a25a60b038f15369c89305a3d53752242a1cff11ae964954e79ba4d";
    static final long CLIENT_BYTES = 1_465_375L, SERVER_BYTES = 503_100L;
    final Path client, server;

    private OraclePaths(Path client, Path server) { this.client = client; this.server = server; }

    static OraclePaths resolve(Project project, WorldlineExtension extension) {
        ConfigLocations locations = ConfigLocations.current();
        try {
            GameFiles files = GameFiles.resolve(ConfigLoader.load(project.getProjectDir().toPath(), locations),
                    locations, property(project, "worldline.clientJar"), property(project, "worldline.serverJar"),
                    extension.getOracleProfile().get());
            return new OraclePaths(files.client, files.server);
        } catch (IOException error) { throw new GradleException("cannot read Playtest configuration", error); }
    }
    private static String property(Project project, String name) {
        Object value = project.findProperty(name); return value == null ? null : value.toString();
    }
    boolean clientPresent() { return Files.isRegularFile(client); }
    boolean serverPresent() { return Files.isRegularFile(server); }
}
