import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Reproducibly builds the first-party b1.7.3 ModLoader/ModLoaderMP probe JARs. */
public final class BuildModLoaderProbe {
    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(2020, 1, 1, 0, 0, 0);
    private static final String MODLOADER_SHA =
            "78bc1107a2ae78334d1086c7f372601c141b53345f23ce73931ef318df5cf83e";
    private static final String MLMP_CLIENT_SHA =
            "69dc20ce6cb578e0101471ea9a4e270a45f7f771cc46fcbab993bef7e9da4e23";
    private static final String MLMP_SERVER_SHA =
            "238f220f994819d8ea6a6a9bc2f5dae2edf43169c9038aa59b728dade8b966e8";

    private final Path root;

    private BuildModLoaderProbe(Path root) {
        this.root = root;
    }

    public static void main(String[] args) throws Exception {
        String side = "all";
        Path outDir = null;
        boolean verify = false;
        for (int index = 0; index < args.length; index++) {
            if ("--side".equals(args[index]) && index + 1 < args.length) {
                side = args[++index];
            } else if ("--out".equals(args[index]) && index + 1 < args.length) {
                outDir = Paths.get(args[++index]).toAbsolutePath().normalize();
            } else if ("--verify-reproducible".equals(args[index])) {
                verify = true;
            } else {
                System.err.println("usage: java loaders/probes/modloader/BuildModLoaderProbe.java "
                        + "[--side server|client|all] [--out DIR] [--verify-reproducible]");
                System.exit(2);
            }
        }
        Path root = Paths.get("").toAbsolutePath().normalize();
        if (outDir == null) {
            outDir = root.resolve(".worldline/probes");
        }
        BuildModLoaderProbe builder = new BuildModLoaderProbe(root);
        List<String> sides = "all".equals(side) ? List.of("server", "client") : List.of(side);
        for (String target : sides) {
            if (!"server".equals(target) && !"client".equals(target)) {
                throw new IllegalArgumentException("unsupported side: " + target);
            }
            Path output = outDir.resolve("worldline-probe-modloader-" + target + ".jar");
            builder.build(target, output);
            String firstHash = sha256(output);
            long firstBytes = Files.size(output);
            System.out.println("BUILT " + target + " path=" + output
                    + " bytes=" + firstBytes + " sha256=" + firstHash);
            if (verify) {
                Path second = outDir.resolve("worldline-probe-modloader-" + target + ".check.jar");
                Files.deleteIfExists(second);
                builder.build(target, second);
                String secondHash = sha256(second);
                long secondBytes = Files.size(second);
                boolean identical = firstHash.equals(secondHash) && firstBytes == secondBytes
                        && Arrays.equals(Files.readAllBytes(output), Files.readAllBytes(second));
                Files.deleteIfExists(second);
                if (!identical) {
                    throw new IllegalStateException("non-reproducible build for " + target
                            + ": " + firstHash + " != " + secondHash);
                }
                System.out.println("REPRODUCIBLE_OK " + target
                        + " bytes=" + secondBytes + " sha256=" + secondHash);
            }
        }
    }

    private void build(String side, Path outputJar) throws Exception {
        List<Path> classpath = classpathFor(side);
        Path sourceDir = root.resolve("loaders/probes/modloader").resolve(side);
        Path configFile = root.resolve("loaders/probes/modloader/config/mod_WorldlineProbe.cfg");
        require(Files.isRegularFile(configFile), "missing fixed config: " + configFile);
        List<Path> sources;
        try (Stream<Path> stream = Files.list(sourceDir)) {
            sources = stream.filter(path -> path.toString().endsWith(".java"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .toList();
        }
        require(!sources.isEmpty(), "no probe sources under " + sourceDir);
        Path staging = Files.createTempDirectory("worldline-modloader-probe-" + side + "-");
        try {
            compile(classpath, sources, staging);
            Files.createDirectories(outputJar.getParent());
            packageDeterministicJar(side, staging, configFile, outputJar);
        } finally {
            deleteTree(staging);
        }
    }

    private List<Path> classpathFor(String side) throws Exception {
        if ("server".equals(side)) {
            Path serverJar = requireFile(root.resolve("local/artifacts/minecraft-b1.7.3-server.jar"));
            Path mlmpServer = requireModArchive(MLMP_SERVER_SHA);
            return List.of(mlmpServer, serverJar);
        }
        Path clientJar = requireFile(root.resolve("local/artifacts/minecraft-b1.7.3-client.jar"));
        Path modLoader = requireModArchive(MODLOADER_SHA);
        Path mlmpClient = requireModArchive(MLMP_CLIENT_SHA);
        return List.of(mlmpClient, modLoader, clientJar);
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
        Path archive = archives.get(0);
        String actual = sha256(archive);
        require(sha256.equals(actual), "SHA-256 mismatch for " + archive + ": " + actual);
        return archive;
    }

    private void compile(List<Path> classpath, List<Path> sources, Path classesDir) throws Exception {
        List<String> command = new ArrayList<>();
        command.add(javacTool());
        command.add("-encoding");
        command.add("UTF-8");
        command.add("--release");
        command.add("8");
        command.add("-Xlint:all,-options");
        command.add("-Werror");
        command.add("-cp");
        command.add(joinPaths(classpath));
        command.add("-d");
        command.add(classesDir.toString());
        for (Path source : sources) {
            command.add(root.relativize(source).toString());
        }
        Process process = new ProcessBuilder(command)
                .directory(root.toFile()).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(process.waitFor(60, TimeUnit.SECONDS), "javac timed out");
        if (process.exitValue() != 0) {
            throw new IllegalStateException("javac failed:\n" + output);
        }
    }

    private static void packageDeterministicJar(String side, Path classesDir,
            Path configFile, Path outputJar) throws IOException {
        Map<String, byte[]> entries = new TreeMap<>();
        String manifest = "Manifest-Version: 1.0\n"
                + "Implementation-Title: worldline-probe-modloader-" + side + "\n"
                + "Implementation-Version: 1.0.0\n"
                + "Built-By: Worldline-Reproducible-Builder\n\n";
        entries.put("META-INF/MANIFEST.MF", manifest.getBytes(StandardCharsets.UTF_8));
        entries.put("config/mod_WorldlineProbe.cfg", Files.readAllBytes(configFile));
        try (Stream<Path> stream = Files.walk(classesDir)) {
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

    private static String javacTool() {
        return Paths.get(System.getProperty("java.home"), "bin", "javac").toString();
    }

    private static String joinPaths(List<Path> paths) {
        List<String> values = new ArrayList<>();
        for (Path path : paths) {
            values.add(path.toString());
        }
        return String.join(File.pathSeparator, values);
    }

    private static Path requireFile(Path path) {
        require(Files.isRegularFile(path), "missing required file: " + path);
        return path;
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

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
