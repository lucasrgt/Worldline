import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Reproducibly builds the first-party Forge 1.2.5 cross-era bridge probe JAR. */
public final class BuildForge125BridgeProbe {
    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(2020, 1, 1, 0, 0, 0);
    private static final String SERVER_125_SHA =
            "19285d7d16aee740f5a0584f0d80a4940f273a97f5a3eaf251fc1c6c3f2982d1";
    private static final String FORGE_125_SHA =
            "1642ef6da593daf4da6a9b4f7e63e075f8c07c1bcc9146b4da886b733a975558";
    private static final String JAR_NAME = "worldline-probe-forge-125-bridge-1.0.0.jar";

    private final Path root;

    private BuildForge125BridgeProbe(Path root) {
        this.root = root;
    }

    public static void main(String[] args) throws Exception {
        Path outDir = null;
        boolean verify = false;
        boolean installLocal = false;
        for (int index = 0; index < args.length; index++) {
            if ("--out".equals(args[index]) && index + 1 < args.length) {
                outDir = Paths.get(args[++index]).toAbsolutePath().normalize();
            } else if ("--verify-reproducible".equals(args[index])) {
                verify = true;
            } else if ("--install-local".equals(args[index])) {
                installLocal = true;
            } else {
                System.err.println("usage: java loaders/probes/forge125bridge/BuildForge125BridgeProbe.java "
                        + "[--out DIR] [--verify-reproducible] [--install-local]");
                System.exit(2);
            }
        }
        Path root = Paths.get("").toAbsolutePath().normalize();
        if (outDir == null) {
            outDir = root.resolve(".worldline/probes");
        }
        BuildForge125BridgeProbe builder = new BuildForge125BridgeProbe(root);
        Path output = outDir.resolve(JAR_NAME);
        builder.build(output);
        String firstHash = builder.sha256(output);
        long firstBytes = Files.size(output);
        System.out.println("BUILT forge125bridge path=" + output
                + " bytes=" + firstBytes + " sha256=" + firstHash);
        if (verify) {
            Path second = outDir.resolve(JAR_NAME + ".check.jar");
            Files.deleteIfExists(second);
            builder.build(second);
            String secondHash = builder.sha256(second);
            long secondBytes = Files.size(second);
            boolean identical = firstHash.equals(secondHash) && firstBytes == secondBytes
                    && Arrays.equals(Files.readAllBytes(output), Files.readAllBytes(second));
            Files.deleteIfExists(second);
            if (!identical) {
                throw new IllegalStateException("non-reproducible build: "
                        + firstHash + " != " + secondHash);
            }
            System.out.println("REPRODUCIBLE_OK forge125bridge bytes=" + secondBytes
                    + " sha256=" + secondHash);
        }
        if (installLocal) {
            Path destDir = root.resolve("local/mods").resolve(firstHash);
            Files.createDirectories(destDir);
            Path destJar = destDir.resolve(JAR_NAME);
            Files.write(destJar, Files.readAllBytes(output));
            System.out.println("INSTALLED_LOCAL path=" + destJar);
        }
    }

    private void build(Path outputJar) throws Exception {
        Path serverJar = requireFile(
                root.resolve("local/artifacts/minecraft-1.2.5-server.jar"), SERVER_125_SHA);
        Path forgeZip = requireModArchive(FORGE_125_SHA);
        Path sourceDir = root.resolve("loaders/probes/forge125bridge/server");
        List<Path> sources;
        try (Stream<Path> stream = Files.list(sourceDir)) {
            sources = stream.filter(path -> path.toString().endsWith(".java"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .toList();
        }
        require(!sources.isEmpty(), "no probe sources under " + sourceDir);
        Path staging = Files.createTempDirectory("worldline-forge125-bridge-probe-");
        try {
            compile(List.of(forgeZip, serverJar), sources, staging);
            Files.createDirectories(outputJar.getParent());
            packageDeterministicJar(staging, outputJar);
        } finally {
            deleteTree(staging);
        }
    }

    private Path requireModArchive(String sha256) throws Exception {
        Path dir = root.resolve("local/mods").resolve(sha256);
        require(Files.isDirectory(dir), "missing local loader cache dir: " + dir);
        List<Path> archives;
        try (Stream<Path> stream = Files.list(dir)) {
            archives = stream.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".zip") || p.toString().endsWith(".jar"))
                    .sorted().toList();
        }
        require(archives.size() == 1, "expected 1 archive in " + dir + ", found " + archives.size());
        return requireFile(archives.get(0), sha256);
    }

    private void compile(List<Path> classpath, List<Path> sources, Path classesDir)
            throws Exception {
        List<String> command = new ArrayList<>();
        command.add(Paths.get(System.getProperty("java.home"), "bin", "javac").toString());
        command.add("-encoding");
        command.add("UTF-8");
        command.add("--release");
        command.add("8");
        command.add("-proc:none");
        command.add("-Xlint:all,-options,-auxiliaryclass");
        command.add("-Werror");
        command.add("-cp");
        command.add(String.join(File.pathSeparator,
                classpath.stream().map(Path::toString).toList()));
        command.add("-d");
        command.add(classesDir.toString());
        for (Path source : sources) {
            command.add(root.relativize(source).toString());
        }
        runCommand(command, "javac");
    }

    private String runCommand(List<String> command, String label) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(command)
                .directory(root.toFile()).redirectErrorStream(true);
        pb.environment().remove("DISPLAY");
        pb.environment().remove("WAYLAND_DISPLAY");
        pb.environment().remove("XAUTHORITY");
        Process process = pb.start();
        String output = new String(
                process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(process.waitFor(60, TimeUnit.SECONDS), label + " timed out");
        if (process.exitValue() != 0) {
            throw new IllegalStateException(label + " failed:\n" + output);
        }
        return output;
    }

    private static void packageDeterministicJar(Path classesDir, Path outputJar)
            throws IOException {
        Map<String, byte[]> entries = new TreeMap<>();
        String manifest = "Manifest-Version: 1.0\n"
                + "Implementation-Title: worldline-probe-forge-125\n"
                + "Implementation-Version: 1.0.0\n"
                + "Built-By: Worldline-Reproducible-Builder\n\n";
        entries.put("META-INF/MANIFEST.MF", manifest.getBytes(StandardCharsets.UTF_8));
        try (Stream<Path> stream = Files.list(classesDir)) {
            for (Path file : stream.filter(Files::isRegularFile).sorted().toList()) {
                String name = classesDir.relativize(file).toString().replace('\\', '/');
                entries.put(name, Files.readAllBytes(file));
            }
        }
        try (OutputStream out = Files.newOutputStream(outputJar);
                ZipOutputStream zip = new ZipOutputStream(out)) {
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

    private Path requireFile(Path path, String expectedSha) throws Exception {
        require(Files.isRegularFile(path), "missing required file: " + path);
        require(expectedSha.equals(sha256(path)), "SHA-256 mismatch for " + path);
        return path;
    }

    private String sha256(Path path) throws Exception {
        return runCommand(List.of(
                Paths.get(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx256m",
                root.resolve("oracles/harness/HexDigest.java").toString(),
                "--sha256-file",
                path.toString()), "HexDigest").trim();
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

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
