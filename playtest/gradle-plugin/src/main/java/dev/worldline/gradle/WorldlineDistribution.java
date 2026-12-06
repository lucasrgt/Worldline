package dev.worldline.gradle;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Properties;
import org.gradle.api.GradleException;
import org.gradle.api.Project;

/** Hash-pinned Playtest distribution resolution via distributionDir, local cache, mavenLocal, or release URI. */
final class WorldlineDistribution {
    static final String VERSION = "0.3.1";
    private static final String RELEASE =
            "https://github.com/lazuria-org/worldline/releases/download/testkit-v" + VERSION + "/";
    private static final String LOCK_RESOURCE = "dev/worldline/gradle/playtest-artifacts.lock";

    private WorldlineDistribution() {}

    static String pinnedHash(String artifact) {
        Properties props = new Properties();
        try (InputStream stream = WorldlineDistribution.class.getClassLoader().getResourceAsStream(LOCK_RESOURCE)) {
            if (stream != null) props.load(stream);
        } catch (IOException ignored) { }
        return props.getProperty("artifact." + artifact + ".sha256", "");
    }

    /** Resolves {@code worldline-test-<name>-0.3.1.jar}, checking local overrides, mavenLocal, cache and pins. */
    static java.io.File artifact(Project project, String cache, String name, String explicitHash) {
        String expectedHash = (explicitHash != null && !explicitHash.isEmpty()) ? explicitHash : pinnedHash(name);
        String file = "worldline-test-" + name + "-" + VERSION + ".jar";
        Object propOverride = project.findProperty("worldline.distributionDir");
        String envOverride = System.getenv("PLAYTEST_DISTRIBUTION_DIR");
        Path overrideDir = propOverride != null ? project.file(propOverride).toPath()
                : (envOverride != null && !envOverride.isBlank() ? Paths.get(envOverride) : null);
        if (overrideDir != null) {
            Path direct = overrideDir.resolve(file);
            if (!Files.isRegularFile(direct)) throw new GradleException("Playtest distribution artifact absent: " + direct);
            verifyAndLog(project, name, direct, expectedHash, "distributionDir");
            return direct.toFile();
        }
        Path base = resolveCacheRoot(project, cache);
        Path target = base.resolve(VERSION).resolve(file);
        if (Files.isRegularFile(target)) {
            verifyAndLog(project, name, target, expectedHash, "cache");
            return target.toFile();
        }
        Path mavenLocalJar = mavenLocalArtifact(name);
        if (mavenLocalJar != null && Files.isRegularFile(mavenLocalJar)) {
            verifyAndLog(project, name, mavenLocalJar, expectedHash, "mavenLocal");
            copyIntoCache(mavenLocalJar, target);
            return target.toFile();
        }
        Object urlOverride = project.findProperty("worldline.distributionUrl");
        String baseUri = urlOverride != null ? urlOverride.toString() : RELEASE;
        if (!baseUri.endsWith("/")) baseUri += "/";
        download(URI.create(baseUri + file), target, expectedHash);
        verifyAndLog(project, name, target, expectedHash, "download");
        return target.toFile();
    }

    private static Path resolveCacheRoot(Project project, String cache) {
        if (cache != null && !cache.isEmpty()) return Paths.get(cache).resolve("dist");
        String xdg = System.getenv("XDG_CACHE_HOME");
        if (xdg != null && Paths.get(xdg).isAbsolute()) return Paths.get(xdg).resolve("playtest/dist");
        String home = System.getProperty("user.home", "");
        if (!home.isEmpty()) return Paths.get(home).resolve(".cache/playtest/dist");
        return project.getGradle().getGradleUserHomeDir().toPath().resolve("caches/worldline-playtest");
    }

    private static Path mavenLocalArtifact(String name) {
        String artifactId = "worldline-test-" + name;
        String m2 = System.getProperty("maven.repo.local");
        Path repo = (m2 != null && !m2.isBlank()) ? Paths.get(m2) : Paths.get(System.getProperty("user.home", ""), ".m2/repository");
        return repo.resolve("org/lazuria").resolve(artifactId).resolve(VERSION).resolve(artifactId + "-" + VERSION + ".jar");
    }

    private static void copyIntoCache(Path source, Path target) {
        try {
            Files.createDirectories(target.getParent());
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) { }
    }

    private static void download(URI source, Path target, String hash) {
        try {
            Files.createDirectories(target.getParent());
            Path temporary = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".part");
            try {
                try (InputStream input = source.toURL().openStream()) {
                    Files.copy(input, temporary, StandardCopyOption.REPLACE_EXISTING);
                }
                if (!hash.isEmpty()) verify(temporary, hash);
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally { Files.deleteIfExists(temporary); }
        } catch (Exception error) {
            throw new GradleException("cannot provision Playtest artifact " + source, error);
        }
    }

    private static void verifyAndLog(Project project, String name, Path path, String expected, String via) {
        String actual = digest(path);
        if (!expected.isEmpty() && !actual.equals(expected)) {
            throw new GradleException("Playtest artifact hash mismatch at " + path
                    + ": expected " + expected + ", got " + actual);
        }
        project.getLogger().lifecycle("Playtest: resolved worldline-test-{}-{}.jar via {} (sha256={})",
                name, VERSION, via, actual);
    }

    private static void verify(Path path, String expected) {
        if (!digest(path).equals(expected)) throw new GradleException("Playtest artifact hash mismatch: " + path);
    }

    private static String digest(Path path) {
        try { return OracleVerifier.digest(path); }
        catch (IOException error) { throw new GradleException("cannot hash " + path, error); }
    }
}
