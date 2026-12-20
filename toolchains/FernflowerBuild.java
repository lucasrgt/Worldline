import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.TimeZone;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Reproducibly builds and hash-verifies the patched lassebq Fernflower decompiler JAR. */
public final class FernflowerBuild {
    private static final String DESCRIPTOR = "toolchains/artifacts/fernflower.properties";
    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(1980, 1, 1, 0, 0, 0);
    private static final byte[] MANIFEST = ("Manifest-Version: 1.0\r\n"
            + "Main-Class: de.fernflower.main.decompiler.ConsoleDecompiler\r\n\r\n")
            .getBytes(StandardCharsets.UTF_8);

    private final Path root = Paths.get("").toAbsolutePath().normalize();
    private final Properties config = new Properties();

    public static void main(String[] arguments) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        String mode = arguments.length == 0 ? "ensure" : arguments.length == 1 ? arguments[0] : "";
        if (!List.of("ensure", "--rebuild", "--verify", "--verify-reproducible").contains(mode)) {
            System.err.println("usage: java toolchains/FernflowerBuild.java"
                    + " [--rebuild|--verify|--verify-reproducible]");
            System.exit(2);
        }
        try {
            new FernflowerBuild().execute(mode);
        } catch (Exception error) {
            System.err.println("fernflower build failed: " + error.getMessage());
            System.exit(1);
        }
    }

    private void execute(String mode) throws Exception {
        try (Reader reader = Files.newBufferedReader(root.resolve(DESCRIPTOR), StandardCharsets.UTF_8)) {
            config.load(reader);
        }
        List<Path> patches = verifyPatches();
        Path base = localPath("local.path");
        Path artifact = resolveInside(base, required("artifact.path"));
        if ("--verify".equals(mode)) {
            verifyArtifact(artifact);
            System.out.println("Patched Fernflower verified: " + root.relativize(artifact));
            return;
        }
        if ("ensure".equals(mode) && Files.isRegularFile(artifact)) {
            verifyArtifact(artifact);
            ready(artifact);
            return;
        }
        require(Runtime.version().feature() == 21,
                "reproducible Fernflower build requires JDK 21, got " + Runtime.version());
        Path repo = ensureSourceRepo(base.resolve("repo"));
        verifySourceTree(repo.resolve("src"), "source.sha256");
        if ("--verify-reproducible".equals(mode)) {
            Path one = base.resolve("build/repro-1.jar"), two = base.resolve("build/repro-2.jar");
            try {
                buildJar(repo, patches, base.resolve("build/work-1"), one, base);
                buildJar(repo, patches, base.resolve("build/work-2"), two, base);
                String sha1 = sha256(one), sha2 = sha256(two);
                require(sha1.equals(sha2) && Files.size(one) == Files.size(two),
                        "non-reproducible build: " + sha1 + " != " + sha2);
                verifyArtifact(one);
                Files.move(one, artifact, StandardCopyOption.REPLACE_EXISTING);
                System.out.println("Reproducible build verified (2/2 identical): " + sha1);
            } finally {
                deleteTree(one, base); deleteTree(two, base);
            }
            ready(artifact);
            return;
        }
        buildJar(repo, patches, base.resolve("build/work"), artifact, base);
        verifyArtifact(artifact);
        ready(artifact);
    }

    private void buildJar(Path repo, List<Path> patches, Path work, Path target, Path base) throws Exception {
        deleteTree(work, base);
        Path srcCopy = work.resolve("src"), classes = work.resolve("classes");
        Files.createDirectories(classes);
        copyTree(repo.resolve("src"), srcCopy);
        capture(work, "git", "init", "--quiet");
        for (Path patch : patches) {
            capture(work, "git", "apply", "--whitespace=nowarn", patch.toAbsolutePath().toString());
        }
        verifySourceTree(srcCopy, "patched.source.sha256");
        List<Path> sources = sortedFiles(srcCopy, ".java");
        require(!sources.isEmpty(), "no Fernflower sources found");
        List<String> args = new ArrayList<>(List.of("-encoding", "UTF-8", "--release",
                required("java.release"), "-Xlint:none", "-d", quote(classes)));
        for (Path source : sources) args.add(quote(source));
        Path argFile = work.resolve("javac.args");
        Files.write(argFile, (String.join("\n", args) + "\n").getBytes(StandardCharsets.UTF_8));
        capture(work, javaTool("javac"), "@" + argFile);
        Files.createDirectories(target.getParent());
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        packageDeterministicJar(classes, temp);
        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        deleteTree(work, base);
    }

    private void packageDeterministicJar(Path classes, Path jarPath) throws IOException {
        List<Path> files = sortedFiles(classes, ".class");
        require(!files.isEmpty(), "no compiled Fernflower classes");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jarPath))) {
            zip.setLevel(Deflater.DEFAULT_COMPRESSION);
            writeEntry(zip, "META-INF/MANIFEST.MF", MANIFEST);
            for (Path file : files) {
                writeEntry(zip, classes.relativize(file).toString().replace('\\', '/'),
                        Files.readAllBytes(file));
            }
        }
    }

    private static void writeEntry(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTimeLocal(FIXED_TIME);
        zip.putNextEntry(entry);
        zip.write(bytes);
        zip.closeEntry();
    }

    private Path ensureSourceRepo(Path repo) throws Exception {
        String repository = required("repository"), revision = required("revision");
        if (Files.exists(repo)) {
            require(Files.isDirectory(repo.resolve(".git")), "not Git: " + repo);
            String origin = capture(root, "git", "-C", repo.toString(), "remote", "get-url", "origin").trim();
            String status = capture(root, "git", "-C", repo.toString(), "status", "--porcelain").trim();
            require(repository.equals(origin) && status.isEmpty(), "dirty or unexpected checkout: " + repo);
            if (revision.equals(capture(root, "git", "-C", repo.toString(), "rev-parse", "HEAD").trim())) {
                return repo;
            }
        } else {
            Files.createDirectories(repo.getParent());
            capture(root, "git", "clone", "--no-checkout", repository, repo.toString());
        }
        capture(root, "git", "-C", repo.toString(), "fetch", "--depth", "1", "origin", revision);
        capture(root, "git", "-C", repo.toString(), "checkout", "--detach", revision);
        require(revision.equals(capture(root, "git", "-C", repo.toString(), "rev-parse", "HEAD").trim()),
                "Fernflower revision mismatch");
        return repo;
    }

    /** Verifies the ordered, comma-separated {@code patch.path} list against {@code patch.sha256}. */
    private List<Path> verifyPatches() throws Exception {
        String[] paths = required("patch.path").split(","), hashes = required("patch.sha256").split(",");
        require(paths.length == hashes.length, "patch.path and patch.sha256 differ in length");
        List<Path> patches = new ArrayList<>();
        for (int i = 0; i < paths.length; i++) {
            Path patch = root.resolve(paths[i].trim()).normalize();
            require(patch.startsWith(root) && Files.isRegularFile(patch), "missing patch file: " + patch);
            String expected = hashes[i].trim(), actual = sha256(patch);
            require(actual.equals(expected), "patch SHA-256 mismatch for " + paths[i].trim()
                    + ": expected " + expected + ", got " + actual);
            patches.add(patch);
        }
        return patches;
    }

    private void verifySourceTree(Path srcDir, String key) throws Exception {
        TreeMap<String, String> entries = new TreeMap<>();
        for (Path file : sortedFiles(srcDir, ".java")) {
            entries.put(srcDir.relativize(file).toString().replace('\\', '/'), sha256(file));
        }
        StringBuilder listing = new StringBuilder();
        entries.forEach((path, hash) -> listing.append(path).append('\t').append(hash).append('\n'));
        String actual = digestBytes(listing.toString().getBytes(StandardCharsets.UTF_8), "SHA-256");
        String expected = required(key);
        require(actual.equals(expected), key + " mismatch: expected " + expected + ", got " + actual);
    }

    private void verifyArtifact(Path artifact) throws Exception {
        require(Files.isRegularFile(artifact), "patched Fernflower JAR is absent: " + artifact);
        long expectedBytes = Long.parseLong(required("expected.bytes")), actualBytes = Files.size(artifact);
        String expectedSha = required("expected.sha256"), actualSha = sha256(artifact);
        require(actualBytes == expectedBytes && actualSha.equals(expectedSha),
                "patched Fernflower JAR mismatch: bytes=" + actualBytes + " (expected " + expectedBytes
                + "), sha256=" + actualSha + " (expected " + expectedSha + ")");
    }

    private void ready(Path artifact) throws Exception {
        System.out.println("Patched Fernflower ready\n  revision: " + required("revision")
                + "\n  artifact: " + root.relativize(artifact) + "\n  sha256:   " + sha256(artifact));
    }

    private Path localPath(String key) {
        Path local = root.resolve("local").normalize(), path = root.resolve(required(key)).normalize();
        require(path.startsWith(local) && !path.equals(local), key + " must be inside local/");
        return path;
    }

    private static Path resolveInside(Path base, String child) {
        Path path = base.resolve(child).normalize();
        require(path.startsWith(base) && !path.equals(base), "escapes base: " + path);
        return path;
    }

    private String required(String key) {
        String value = config.getProperty(key);
        require(value != null && !value.trim().isEmpty(), "missing property: " + key);
        return value.trim();
    }

    private static List<Path> sortedFiles(Path dir, String suffix) throws IOException {
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(suffix))
                    .sorted(Comparator.comparing(p -> dir.relativize(p).toString().replace('\\', '/')))
                    .toList();
        }
    }

    private static void copyTree(Path source, Path target) throws IOException {
        try (Stream<Path> walk = Files.walk(source)) {
            for (Path path : walk.sorted().toList()) {
                Path dest = target.resolve(source.relativize(path));
                if (Files.isDirectory(path)) Files.createDirectories(dest);
                else Files.copy(path, dest, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static void deleteTree(Path target, Path allowedParent) throws IOException {
        Path norm = target.toAbsolutePath().normalize(), parent = allowedParent.toAbsolutePath().normalize();
        require(norm.startsWith(parent) && !norm.equals(parent), "unsafe delete path: " + target);
        if (!Files.exists(norm)) return;
        try (Stream<Path> walk = Files.walk(norm)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    private static String sha256(Path path) throws Exception {
        return digestFile(path, "SHA-256");
    }

    private static String digestFile(Path path, String algorithm) throws Exception {
        MessageDigest digest = MessageDigest.getInstance(algorithm);
        try (InputStream in = Files.newInputStream(path)) {
            byte[] buffer = new byte[8192];
            for (int count; (count = in.read(buffer)) >= 0; ) digest.update(buffer, 0, count);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static String digestBytes(byte[] bytes, String algorithm) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(bytes));
    }

    private static String capture(Path directory, String... command) throws Exception {
        ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile())
                .redirectErrorStream(true);
        builder.environment().keySet().removeIf(key -> key.startsWith("GIT_"));
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(process.waitFor() == 0, command[0] + " failed\n" + output);
        return output;
    }

    private static String javaTool(String name) {
        boolean win = System.getProperty("os.name", "").toLowerCase().contains("win");
        return Path.of(System.getProperty("java.home"), "bin", name + (win ? ".exe" : "")).toString();
    }

    private static String quote(Path value) {
        return "\"" + value.toString().replace("\\", "/") + "\"";
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
