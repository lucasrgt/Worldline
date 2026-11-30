package worldline.stationapi;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** Validated local inputs for one headless first-party StationAPI runtime session. */
final class StationApiSettings {
    final Path project, gradle, gradleCache, gradleBuild, initScript, serverJar, clientJar;
    final Path glLib, bootstrapJar, agentJar, glClasses;
    final String clientSha256;
    final int timeoutSeconds;
    final boolean localWorld = Boolean.getBoolean("worldline.stationapi.localWorld");

    private StationApiSettings(Path project, Path gradle, Path gradleCache, Path gradleBuild,
            Path initScript, Path serverJar, Path clientJar, String clientSha256,
            Path glLib, Path bootstrapJar, Path agentJar, Path glClasses, int timeoutSeconds) {
        this.project = project; this.gradle = gradle;
        this.gradleCache = gradleCache; this.gradleBuild = gradleBuild;
        this.initScript = initScript; this.serverJar = serverJar; this.clientJar = clientJar;
        this.clientSha256 = clientSha256; this.glLib = glLib; this.bootstrapJar = bootstrapJar;
        this.agentJar = agentJar; this.glClasses = glClasses; this.timeoutSeconds = timeoutSeconds;
    }

    static StationApiSettings load() {
        Path project = path("worldline.stationapi.project");
        Path gradle = path("worldline.stationapi.gradle");
        Path gradleCache = path("worldline.stationapi.gradleCache");
        Path gradleBuild = path("worldline.stationapi.gradleBuild");
        Path init = path("worldline.stationapi.init");
        Path server = path("worldline.stationapi.serverJar");
        Path client = path("worldline.stationapi.clientJar");
        Path glLib = path("worldline.stationapi.glLib");
        Path bootstrapJar = path("worldline.stationapi.bootstrapJar");
        Path agentJar = path("worldline.stationapi.agentJar");
        Path glClasses = path("worldline.stationapi.glClasses");
        String clientSha = System.getProperty("worldline.stationapi.clientSha256", "").trim();
        require(Files.isRegularFile(project.resolve("build.gradle")),
                "StationAPI probe build.gradle is absent");
        require(Files.isRegularFile(project.resolve("settings.gradle")),
                "StationAPI probe settings.gradle is absent");
        require(Files.isExecutable(gradle), "pinned Gradle binary is absent");
        require(Files.isRegularFile(init), "StationAPI driver init script is absent");
        require(Files.isRegularFile(server), "official server JAR is absent");
        require(Files.isRegularFile(client), "official client JAR is absent");
        require(Files.isRegularFile(glLib), "Mesa EGL native bridge is absent");
        require(Files.isRegularFile(bootstrapJar), "StationAPI bootstrap JAR is absent");
        require(Files.isRegularFile(agentJar), "StationAPI headless agent JAR is absent");
        require(Files.isDirectory(glClasses), "windowless LWJGL classes directory is absent");
        require(clientSha.matches("[0-9a-f]{64}"), "official client SHA-256 is absent");
        int timeout = Integer.parseInt(
                System.getProperty("worldline.stationapi.timeoutSeconds", "180"));
        require(timeout >= 30 && timeout <= 900, "StationAPI timeout must be 30..900 seconds");
        return new StationApiSettings(project, gradle, gradleCache, gradleBuild, init, server,
                client, clientSha, glLib, bootstrapJar, agentJar, glClasses, timeout);
    }

    private static Path path(String key) {
        String value = System.getProperty(key);
        require(value != null && !value.trim().isEmpty(), "missing system property " + key);
        return Paths.get(value.trim()).toAbsolutePath().normalize();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
