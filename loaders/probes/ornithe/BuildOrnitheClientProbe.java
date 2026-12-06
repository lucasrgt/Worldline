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

/** Reproducibly builds the first-party b1.7.3 Ornithe (Calamus gen2) client probe JAR. */
public final class BuildOrnitheClientProbe {
    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(2020, 1, 1, 0, 0, 0);
    private static final String CLIENT_SHA =
            "af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c";
    private static final String CALAMUS_SHA =
            "534b5afd5e53f1cfb9cdd40265eccd18915b959cbb4495271b6243553a9c3dd7";
    private static final String FABRIC_LOADER_SHA =
            "73eed8c34bbad0320a2a3cba5346351e822f74f82b3f3c060574068474132958";
    private static final String MIXIN_SHA =
            "9e90efec71d2bad5b96c9089f019d14a8603227d3c5f408d12f53fae89d99d41";
    private static final String ASM_SHA =
            "ed825d10ab1399c8c0cb669e688cf0c8c82629b4c8399b58352b68e92ca10fcb";
    private static final String ASM_COMMONS_SHA =
            "6d0abefb7cbf972ea16edb37ec14835372505063a45f976ab7ea889ed9497895";
    private static final String ASM_TREE_SHA =
            "3dfb0d5b6a106cd40b5b250e39935fbf2f927f4477546a5369a3ac609cf0506b";

    private final Path root;

    private BuildOrnitheClientProbe(Path root) {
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
                System.err.println("usage: java loaders/probes/ornithe/BuildOrnitheClientProbe.java "
                        + "[--out DIR] [--verify-reproducible]");
                System.exit(2);
            }
        }
        Path root = Paths.get("").toAbsolutePath().normalize();
        if (outDir == null) {
            outDir = root.resolve(".worldline/probes");
        }
        BuildOrnitheClientProbe builder = new BuildOrnitheClientProbe(root);
        Path output = outDir.resolve("worldline-probe-ornithe-client-1.0.0.jar");
        builder.buildOnce(output);
        String firstHash = builder.sha256(output);
        long firstBytes = Files.size(output);
        System.out.println("BUILT ornithe-client path=" + output
                + " bytes=" + firstBytes + " sha256=" + firstHash);
        if (verify) {
            Path second = outDir.resolve("worldline-probe-ornithe-client-1.0.0.check.jar");
            Files.deleteIfExists(second);
            builder.buildOnce(second);
            String secondHash = builder.sha256(second);
            long secondBytes = Files.size(second);
            boolean identical = firstHash.equals(secondHash) && firstBytes == secondBytes
                    && Arrays.equals(Files.readAllBytes(output), Files.readAllBytes(second));
            Files.deleteIfExists(second);
            if (!identical) {
                throw new IllegalStateException("non-reproducible Ornithe client probe build: "
                        + firstHash + " != " + secondHash);
            }
            System.out.println("REPRODUCIBLE_OK ornithe-client bytes=" + secondBytes
                    + " sha256=" + secondHash);
        }
    }

    private void buildOnce(Path outputJar) throws Exception {
        Path clientJar = requireFile(root.resolve("local/workspaces/b1.7.3/jars/minecraft.jar"),
                CLIENT_SHA);
        Path calamus = requireModArchive(CALAMUS_SHA);
        Path fabricLoader = requireModArchive(FABRIC_LOADER_SHA);
        Path mixin = requireModArchive(MIXIN_SHA);
        Path asm = requireModArchive(ASM_SHA);
        Path asmCommons = requireModArchive(ASM_COMMONS_SHA);
        Path asmTree = requireModArchive(ASM_TREE_SHA);

        Path staging = Files.createTempDirectory("worldline-ornithe-client-probe-");
        try {
            Path remappedClient = staging.resolve("client-calamus.jar");
            run(List.of(tool("java"), "-Xmx1g", "-cp", joinPaths(List.of(asm, asmCommons, asmTree)),
                    root.resolve("loaders/probes/ornithe/RemapServerJar.java").toString(),
                    calamus.toString(), clientJar.toString(), remappedClient.toString(),
                    "clientOfficial"), 120);
            Path sourceDir = root.resolve("loaders/probes/ornithe/src/client/java");
            List<Path> sources = collectFiles(sourceDir, ".java");
            require(!sources.isEmpty(), "no client probe sources under " + sourceDir);
            Path classesDir = staging.resolve("classes");
            Files.createDirectories(classesDir);
            List<String> javac = new ArrayList<>(List.of(tool("javac"), "-J-Xmx1g",
                    "-encoding", "UTF-8", "--release", "17", "-proc:none",
                    "-Xlint:all,-options", "-Werror",
                    "-cp", joinPaths(List.of(remappedClient, fabricLoader, mixin, asm, asmTree)),
                    "-d", classesDir.toString()));
            for (Path source : sources) {
                javac.add(root.relativize(source).toString());
            }
            run(javac, 120);
            Files.createDirectories(outputJar.getParent());
            packageDeterministicJar(classesDir,
                    root.resolve("loaders/probes/ornithe/src/client/resources"), outputJar);
        } finally {
            deleteTree(staging);
        }
    }

    private static void packageDeterministicJar(Path classesDir, Path resourcesDir,
            Path outputJar) throws IOException {
        Map<String, byte[]> entries = new TreeMap<>();
        String manifest = "Manifest-Version: 1.0\n"
                + "Implementation-Title: worldline-probe-ornithe-client\n"
                + "Implementation-Version: 1.0.0\n"
                + "Built-By: Worldline-Reproducible-Builder\n\n";
        entries.put("META-INF/MANIFEST.MF", manifest.getBytes(StandardCharsets.UTF_8));
        addTree(entries, classesDir);
        addTree(entries, resourcesDir);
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

    private static void addTree(Map<String, byte[]> entries, Path base) throws IOException {
        try (Stream<Path> stream = Files.walk(base)) {
            for (Path file : stream.filter(Files::isRegularFile).sorted().toList()) {
                String name = base.relativize(file).toString().replace('\\', '/');
                entries.put(name, Files.readAllBytes(file));
            }
        }
    }

    private Path requireModArchive(String expectedSha) throws Exception {
        Path dir = root.resolve("local/mods").resolve(expectedSha);
        require(Files.isDirectory(dir), "missing local loader cache dir: " + dir);
        List<Path> archives;
        try (Stream<Path> stream = Files.list(dir)) {
            archives = stream.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".jar"))
                    .sorted().toList();
        }
        require(archives.size() == 1, "expected 1 archive in " + dir + ", found " + archives.size());
        return requireFile(archives.get(0), expectedSha);
    }

    private Path requireFile(Path path, String expectedSha) throws Exception {
        require(Files.isRegularFile(path), "missing required file: " + path);
        String actual = sha256(path);
        require(expectedSha.equals(actual), "SHA-256 mismatch for " + path + ": " + actual);
        return path;
    }

    private String sha256(Path path) throws Exception {
        return run(List.of(tool("java"), "-Xmx256m",
                root.resolve("oracles/harness/HexDigest.java").toString(),
                "--sha256-file", path.toString()), 60).trim();
    }

    private String run(List<String> command, int timeoutSeconds) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(command).directory(root.toFile())
                .redirectErrorStream(true);
        pb.environment().remove("DISPLAY");
        pb.environment().remove("WAYLAND_DISPLAY");
        pb.environment().remove("XAUTHORITY");
        Process process = pb.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(process.waitFor(timeoutSeconds, TimeUnit.SECONDS),
                "command timed out: " + command.get(0));
        if (process.exitValue() != 0) {
            throw new IllegalStateException("command failed (" + command.get(0) + "):\n" + output);
        }
        return output;
    }

    private static List<Path> collectFiles(Path dir, String suffix) throws IOException {
        try (Stream<Path> stream = Files.walk(dir)) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(suffix))
                    .sorted().toList();
        }
    }

    private static String tool(String name) {
        return Paths.get(System.getProperty("java.home"), "bin", name).toString();
    }

    private static String joinPaths(List<Path> paths) {
        return String.join(File.pathSeparator, paths.stream().map(Path::toString).toList());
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
