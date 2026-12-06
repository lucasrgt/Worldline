import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Reproducibly builds the first-party StationAPI probe JAR using pinned Gradle 9.5.1. */
public final class BuildStationApiProbe {
    private static final String GRADLE_VERSION = "9.5.1";
    private static final String GRADLE_URL =
            "https://services.gradle.org/distributions/gradle-9.5.1-bin.zip";
    private static final String GRADLE_SHA256 =
            "bafc141b619ad6350fd975fc903156dd5c151998cc8b058e8c1044ab5f7b031f";
    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(2020, 1, 1, 0, 0, 0);

    private final Path root;

    private BuildStationApiProbe(Path root) {
        this.root = root;
    }

    public static void main(String[] args) throws Exception {
        Path outDir = null;
        boolean verify = false;
        for (int index = 0; index < args.length; index++) {
            if ("--out".equals(args[index]) && index + 1 < args.length) {
                outDir = Paths.get(args[++index]).toAbsolutePath().normalize();
            } else if ("--verify-reproducible".equals(args[index])) {
                verify = true;
            } else {
                System.err.println("usage: java loaders/probes/stationapi/BuildStationApiProbe.java "
                        + "[--out DIR] [--verify-reproducible]");
                System.exit(2);
            }
        }
        Path root = Paths.get("").toAbsolutePath().normalize();
        if (outDir == null) {
            outDir = root.resolve(".worldline/probes");
        }
        BuildStationApiProbe builder = new BuildStationApiProbe(root);
        Path gradleBin = builder.ensureGradle();
        Path output = outDir.resolve("worldline-probe-stationapi-1.0.0.jar");
        builder.buildOnce(gradleBin, root.resolve(".worldline/probes/stationapi-build-1"), output);
        String firstHash = sha256(output);
        long firstBytes = Files.size(output);
        System.out.println("BUILT stationapi path=" + output
                + " bytes=" + firstBytes + " sha256=" + firstHash);
        if (verify) {
            Path second = outDir.resolve("worldline-probe-stationapi-1.0.0.check.jar");
            Files.deleteIfExists(second);
            builder.buildOnce(gradleBin,
                    root.resolve(".worldline/probes/stationapi-build-2"), second);
            String secondHash = sha256(second);
            long secondBytes = Files.size(second);
            boolean identical = firstHash.equals(secondHash) && firstBytes == secondBytes
                    && Arrays.equals(Files.readAllBytes(output), Files.readAllBytes(second));
            Files.deleteIfExists(second);
            if (!identical) {
                throw new IllegalStateException("non-reproducible StationAPI build: "
                        + firstHash + " != " + secondHash);
            }
            System.out.println("REPRODUCIBLE_OK stationapi bytes=" + secondBytes
                    + " sha256=" + secondHash);
        }
    }

    private void buildOnce(Path gradleBin, Path buildDir, Path outputJar) throws Exception {
        deleteTree(buildDir);
        Files.createDirectories(buildDir);
        Path cacheDir = root.resolve(".worldline/probes/stationapi-gradle-cache");
        Files.createDirectories(cacheDir);
        List<String> command = new ArrayList<>();
        command.add(gradleBin.toString());
        command.add("--no-daemon");
        command.add("--max-workers=1");
        command.add("--project-dir");
        command.add(root.resolve("loaders/probes/stationapi").toString());
        command.add("--project-cache-dir");
        command.add(cacheDir.toString());
        command.add("-PworldlineBuildDir=" + buildDir);
        command.add("clean");
        command.add("remapJar");
        ProcessBuilder pb = new ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true);
        pb.environment().put("JAVA_HOME", System.getProperty("java.home"));
        pb.environment().put("GRADLE_OPTS", "-Xmx1g");
        pb.environment().remove("DISPLAY");
        pb.environment().remove("WAYLAND_DISPLAY");
        Process process = pb.start();
        String log = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!process.waitFor(600, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IllegalStateException("Gradle build timed out:\n" + log);
        }
        if (process.exitValue() != 0) {
            throw new IllegalStateException("Gradle build failed:\n" + log);
        }
        Path remapped = buildDir.resolve("libs/worldline-probe-stationapi-1.0.0.jar");
        if (!Files.isRegularFile(remapped)) {
            throw new IllegalStateException("missing remapped JAR: " + remapped + "\n" + log);
        }
        Files.createDirectories(outputJar.getParent());
        canonicalizeZip(remapped, outputJar);
    }

    private Path ensureGradle() throws Exception {
        Path installDir = root.resolve("local/toolchains/gradle-" + GRADLE_VERSION);
        Path bin = installDir.resolve("gradle-" + GRADLE_VERSION + "/bin/gradle");
        if (Files.isRegularFile(bin)) {
            return bin;
        }
        Files.createDirectories(installDir);
        Path archive = installDir.resolve("gradle-" + GRADLE_VERSION + "-bin.zip");
        if (!Files.isRegularFile(archive) || !GRADLE_SHA256.equals(sha256(archive))) {
            Path part = archive.resolveSibling(archive.getFileName() + ".part");
            HttpClient client = HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.NORMAL).build();
            HttpRequest req = HttpRequest.newBuilder(URI.create(GRADLE_URL)).GET().build();
            HttpResponse<Path> resp = client.send(req, HttpResponse.BodyHandlers.ofFile(part));
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                Files.deleteIfExists(part);
                throw new IllegalStateException("Gradle download HTTP " + resp.statusCode());
            }
            String actual = sha256(part);
            if (!GRADLE_SHA256.equals(actual)) {
                Files.deleteIfExists(part);
                throw new IllegalStateException("Gradle SHA-256 mismatch: " + actual);
            }
            Files.move(part, archive, StandardCopyOption.REPLACE_EXISTING);
        }
        unzip(archive, installDir);
        if (!Files.isRegularFile(bin)) {
            throw new IllegalStateException("Gradle binary absent after extract: " + bin);
        }
        try {
            Files.setPosixFilePermissions(bin, EnumSet.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE, PosixFilePermission.GROUP_READ,
                    PosixFilePermission.GROUP_EXECUTE, PosixFilePermission.OTHERS_READ,
                    PosixFilePermission.OTHERS_EXECUTE));
        } catch (UnsupportedOperationException ignored) {}
        return bin;
    }

    private static void canonicalizeZip(Path source, Path target) throws IOException {
        Map<String, byte[]> entries = new TreeMap<>();
        try (InputStream in = Files.newInputStream(source); ZipInputStream zip = new ZipInputStream(in)) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                if (!entry.isDirectory()) {
                    entries.put(entry.getName().replace('\\', '/'), zip.readAllBytes());
                }
            }
        }
        try (OutputStream out = Files.newOutputStream(target); ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.setLevel(Deflater.DEFAULT_COMPRESSION);
            for (Map.Entry<String, byte[]> item : entries.entrySet()) {
                ZipEntry entry = new ZipEntry(item.getKey());
                entry.setTimeLocal(FIXED_TIME);
                zip.putNextEntry(entry);
                zip.write(item.getValue());
                zip.closeEntry();
            }
        }
    }

    private static void unzip(Path archive, Path targetDir) throws IOException {
        try (InputStream in = Files.newInputStream(archive); ZipInputStream zip = new ZipInputStream(in)) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                Path dest = targetDir.resolve(entry.getName()).normalize();
                if (!dest.startsWith(targetDir)) {
                    throw new IOException("unsafe zip entry: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(dest);
                } else {
                    Files.createDirectories(dest.getParent());
                    Files.copy(zip, dest, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static String sha256(Path path) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path));
        return HexFormat.of().formatHex(digest);
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(dir)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
