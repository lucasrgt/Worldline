package worldline.cli;

import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import worldline.projectconfig.ConfigLocations;
import worldline.projectconfig.GameFiles;
import worldline.projectconfig.ProjectConfig;

/** User-cache acquisition and SHA-256 verification of pinned b1.7.3 client and Temurin 8 runtimes. */
final class RuntimeAcquisition {
    static final String CLIENT_URL =
            "https://launcher.mojang.com/v1/objects/43db9b498cb67058d2e12d394e6507722e71bb45/client.jar";
    static final String CLIENT_SHA256 =
            "af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c";
    static final long CLIENT_BYTES = 1_465_375L;

    record TemurinAsset(String tag, String url, String sha256, String fileName, boolean zip) {}

    private RuntimeAcquisition() {}

    static Path cacheDir(ProjectConfig config, ConfigLocations locations) {
        String configured = config.string("cache");
        if (!configured.isEmpty()) return Paths.get(configured).toAbsolutePath().normalize();
        String envCache = locations.variable("PLAYTEST_CACHE");
        if (envCache != null) return Paths.get(locations.expand(envCache)).toAbsolutePath().normalize();
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.startsWith("windows")) {
            String local = locations.variable("LOCALAPPDATA");
            Path base = local != null ? Paths.get(local) : locations.home().resolve("AppData").resolve("Local");
            return base.resolve("playtest").toAbsolutePath().normalize();
        }
        String xdg = locations.variable("XDG_CACHE_HOME");
        Path base = xdg != null && Paths.get(xdg).isAbsolute() ? Paths.get(xdg) : locations.home().resolve(".cache");
        return base.resolve("playtest").toAbsolutePath().normalize();
    }

    static TemurinAsset temurinAsset(String osName, String arch) {
        String os = osName.toLowerCase(Locale.ROOT), a = arch.toLowerCase(Locale.ROOT);
        boolean arm64 = a.equals("aarch64") || a.equals("arm64");
        if (os.contains("win")) return new TemurinAsset("windows-x64",
                "https://github.com/adoptium/temurin8-binaries/releases/download/jdk8u514-b01/"
                + "OpenJDK8U-jdk_x64_windows_hotspot_8u514b01.zip",
                "c26f8d03fdebd096851fd1affedf1bffea065073931caa898ea4af64d06e8a47",
                "OpenJDK8U-jdk_x64_windows_hotspot_8u514b01.zip", true);
        if (os.contains("mac") || os.contains("darwin")) return new TemurinAsset("macos-x64",
                "https://github.com/adoptium/temurin8-binaries/releases/download/jdk8u514-b01/"
                + "OpenJDK8U-jdk_x64_mac_hotspot_8u514b01.tar.gz",
                "c365dded7ceab54c69de6834ba59ff9405c21731770bd929c19b82106e72c7fd",
                "OpenJDK8U-jdk_x64_mac_hotspot_8u514b01.tar.gz", false);
        if (arm64) return new TemurinAsset("linux-aarch64",
                "https://github.com/adoptium/temurin8-binaries/releases/download/jdk8u514-b01/"
                + "OpenJDK8U-jdk_aarch64_linux_hotspot_8u514b01.tar.gz",
                "41e3284f630ba8d3543e7f3595ae433406bedff926c23ce70a97373aa8930f92",
                "OpenJDK8U-jdk_aarch64_linux_hotspot_8u514b01.tar.gz", false);
        return new TemurinAsset("linux-x64",
                "https://github.com/adoptium/temurin8-binaries/releases/download/jdk8u514-b01/"
                + "OpenJDK8U-jdk_x64_linux_hotspot_8u514b01.tar.gz",
                "27eda854481d20806d918b30cdd417c6bed4fd15882e24f3595dc8ae7fb5d095",
                "OpenJDK8U-jdk_x64_linux_hotspot_8u514b01.tar.gz", false);
    }

    static Path ensureClientJar(ProjectConfig config, ConfigLocations locations, PrintStream log) throws Exception {
        Path configured = GameFiles.resolve(config, locations, null, null, null).client;
        if (Files.isRegularFile(configured)) {
            verifyClient(configured);
            log.println("  runtime b1.7.3 client.jar verified sha256=" + CLIENT_SHA256);
            return configured;
        }
        Path cached = cacheDir(config, locations).resolve("game").resolve("b1.7.3").resolve("minecraft.jar");
        if (Files.isRegularFile(cached)) {
            verifyClient(cached);
            log.println("  runtime b1.7.3 client.jar cached sha256=" + CLIENT_SHA256);
            return cached;
        }
        if (offline(locations)) throw new IllegalStateException(
                "missing official b1.7.3 client.jar and offline mode is set (checked " + configured + ")");
        PinnedDownload.fetch(CLIENT_URL, CLIENT_SHA256, cached);
        verifyClient(cached);
        log.println("  fetched b1.7.3 client.jar -> " + cached + " (sha256=" + CLIENT_SHA256 + ")");
        return cached;
    }

    static Path ensureTemurin8(ProjectConfig config, ConfigLocations locations, PrintStream log) throws Exception {
        String custom = config.string("game_jdk");
        if (custom.isEmpty()) custom = locations.variable("WORLDLINE_GAME_JDK");
        if (custom != null && !custom.isEmpty()) {
            Path exe = javaBinary(Paths.get(custom).toAbsolutePath().normalize());
            if (Files.isRegularFile(exe)) return exe;
            throw new IllegalArgumentException("configured game_jdk has no java binary: " + custom);
        }
        TemurinAsset asset = temurinAsset(System.getProperty("os.name", ""), System.getProperty("os.arch", ""));
        Path cache = cacheDir(config, locations);
        Path install = cache.resolve("jdks").resolve("temurin-8u514-b01-" + asset.tag());
        Path existing = findJavaInTree(install);
        if (existing != null) {
            log.println("  runtime temurin-8 (" + asset.tag() + ") cached sha256=" + asset.sha256());
            return existing;
        }
        if (offline(locations)) return null;
        Path archive = cache.resolve("downloads").resolve(asset.fileName());
        if (!Files.isRegularFile(archive) || !PinnedDownload.digest(archive).equals(asset.sha256()))
            PinnedDownload.fetch(asset.url(), asset.sha256(), archive);
        unpack(archive, install, asset.zip());
        Path resolved = findJavaInTree(install);
        if (resolved == null) throw new IllegalStateException("unpacked Temurin 8 missing bin/java in " + install);
        log.println("  fetched temurin-8 (" + asset.tag() + ") sha256=" + asset.sha256());
        return resolved;
    }

    private static void verifyClient(Path path) throws Exception {
        if (Files.size(path) != CLIENT_BYTES || !PinnedDownload.digest(path).equals(CLIENT_SHA256))
            throw new IllegalStateException("b1.7.3 client.jar sha256 mismatch at " + path);
    }

    private static void unpack(Path archive, Path target, boolean zip) throws Exception {
        Path staging = target.getParent().resolve(target.getFileName() + ".unpack");
        deleteTree(staging); Files.createDirectories(staging);
        if (zip) unpackZip(archive, staging);
        else {
            Process p = new ProcessBuilder("tar", "-xzf", archive.toString(), "-C", staging.toString())
                    .redirectErrorStream(true).start();
            String err = new String(p.getInputStream().readAllBytes());
            if (p.waitFor() != 0) throw new IllegalStateException("failed to extract Temurin 8: " + err);
        }
        deleteTree(target);
        Files.move(staging, target, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void unpackZip(Path archive, Path target) throws Exception {
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(archive))) {
            for (ZipEntry entry; (entry = in.getNextEntry()) != null;) {
                Path out = target.resolve(entry.getName()).normalize();
                if (!out.startsWith(target)) throw new IllegalStateException("zip entry escape: " + entry.getName());
                if (entry.isDirectory()) Files.createDirectories(out);
                else {
                    Files.createDirectories(out.getParent());
                    try (InputStream stream = in) { Files.copy(stream, out, StandardCopyOption.REPLACE_EXISTING); }
                }
            }
        }
    }

    private static Path findJavaInTree(Path install) throws Exception {
        if (!Files.isDirectory(install)) return null;
        Path direct = javaBinary(install);
        if (Files.isRegularFile(direct)) return direct;
        try (var children = Files.list(install)) {
            for (Path child : children.toList()) {
                Path candidate = javaBinary(child);
                if (Files.isRegularFile(candidate)) return candidate;
                Path macHome = javaBinary(child.resolve("Contents/Home"));
                if (Files.isRegularFile(macHome)) return macHome;
            }
        }
        return null;
    }

    private static Path javaBinary(Path home) {
        boolean win = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
        return home.resolve("bin").resolve(win ? "java.exe" : "java");
    }

    private static boolean offline(ConfigLocations locations) {
        return "true".equalsIgnoreCase(System.getProperty("playtest.offline"))
                || "1".equals(locations.variable("PLAYTEST_OFFLINE"))
                || "true".equalsIgnoreCase(locations.variable("PLAYTEST_OFFLINE"));
    }

    static void deleteTree(Path root) throws Exception {
        if (!Files.exists(root)) return;
        if (Files.isDirectory(root)) try (var list = Files.list(root)) {
            for (Path child : list.toList()) deleteTree(child);
        }
        Files.deleteIfExists(root);
    }
}
