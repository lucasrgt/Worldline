import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Fail-closed verifier for loader and probe-mod descriptors against local/mods/<sha256>/. */
public final class VerifyArtifacts {
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
    private static final Set<String> REQUIRED_KEYS = Set.of(
            "id", "era", "loader", "side", "expected.bytes",
            "expected.sha256", "source.url", "license", "redistributable");

    private final Path root;
    private final Path modsDir;

    private VerifyArtifacts(Path root, Path modsDir) {
        this.root = root;
        this.modsDir = modsDir;
    }

    public static void main(String[] args) {
        Path root = Paths.get("").toAbsolutePath().normalize();
        Path modsDir = root.resolve("local/mods");
        String only = "all";
        List<Path> explicit = new ArrayList<>();
        for (int index = 0; index < args.length; index++) {
            if ("--mods-dir".equals(args[index]) && index + 1 < args.length) {
                modsDir = Paths.get(args[++index]).toAbsolutePath().normalize();
            } else if ("--only".equals(args[index]) && index + 1 < args.length) {
                only = args[++index];
            } else if ("--descriptor".equals(args[index]) && index + 1 < args.length) {
                explicit.add(Paths.get(args[++index]).toAbsolutePath().normalize());
            } else {
                System.err.println("usage: java loaders/probes/VerifyArtifacts.java "
                        + "[--mods-dir DIR] [--only loaders|mods|all] [--descriptor FILE]");
                System.exit(2);
            }
        }
        try {
            VerifyArtifacts verifier = new VerifyArtifacts(root, modsDir);
            List<Path> descriptors = explicit.isEmpty() ? verifier.discover(only) : explicit;
            if (descriptors.isEmpty()) {
                throw new IllegalStateException("no artifact descriptors found for scope=" + only);
            }
            int passed = 0;
            List<String> failures = new ArrayList<>();
            for (Path descriptor : descriptors) {
                String error = verifier.verifyOne(descriptor);
                if (error == null) {
                    passed++;
                } else {
                    failures.add(error);
                }
            }
            if (!failures.isEmpty()) {
                for (String failure : failures) {
                    System.err.println("FAIL " + failure);
                }
                System.err.println("VERIFY_ARTIFACTS=FAIL passed=" + passed
                        + " failed=" + failures.size());
                System.exit(1);
            }
            System.out.println("VERIFY_ARTIFACTS=PASS count=" + passed
                    + " modsDir=" + modsDir);
        } catch (Exception error) {
            System.err.println("VERIFY_ARTIFACTS=ERROR " + error.getMessage());
            System.exit(1);
        }
    }

    private List<Path> discover(String only) throws IOException {
        List<Path> results = new ArrayList<>();
        if ("all".equals(only) || "loaders".equals(only)) {
            collectProperties(root.resolve("loaders/artifacts"), results);
        }
        if ("all".equals(only) || "mods".equals(only)) {
            collectProperties(root.resolve("loaders/mods"), results);
        }
        if (!"all".equals(only) && !"loaders".equals(only) && !"mods".equals(only)) {
            throw new IllegalArgumentException("unsupported --only scope: " + only);
        }
        return results;
    }

    private static void collectProperties(Path dir, List<Path> target) throws IOException {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".properties"))
                    .sorted()
                    .forEach(target::add);
        }
    }

    private String verifyOne(Path descriptorPath) throws Exception {
        if (!Files.isRegularFile(descriptorPath)) {
            return "descriptor=" + descriptorPath + " reason=missing-descriptor";
        }
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(descriptorPath, StandardCharsets.UTF_8)) {
            props.load(reader);
        }
        Set<String> keys = new TreeSet<>(props.stringPropertyNames());
        if (!keys.equals(new TreeSet<>(REQUIRED_KEYS))) {
            return "descriptor=" + label(descriptorPath)
                    + " reason=schema-drift keys=" + keys;
        }
        String id = value(props, "id");
        String era = value(props, "era");
        String loader = value(props, "loader");
        String side = value(props, "side");
        long expectedBytes = Long.parseLong(value(props, "expected.bytes"));
        String expectedSha = value(props, "expected.sha256");
        String sourceUrl = value(props, "source.url");
        String license = value(props, "license");
        String redistributable = value(props, "redistributable");
        if (id.isEmpty() || era.isEmpty() || loader.isEmpty() || side.isEmpty()
                || sourceUrl.isEmpty() || license.isEmpty() || expectedBytes <= 0L
                || !SHA256.matcher(expectedSha).matches()
                || (!"true".equals(redistributable) && !"false".equals(redistributable))) {
            return "id=" + id + " descriptor=" + label(descriptorPath)
                    + " reason=invalid-metadata source.url=" + sourceUrl;
        }
        Path bucket = modsDir.resolve(expectedSha);
        if (!Files.isDirectory(bucket)) {
            return "id=" + id + " reason=missing-bucket expected.dir=" + bucket
                    + " expected.sha256=" + expectedSha
                    + " expected.bytes=" + expectedBytes
                    + " source.url=" + sourceUrl;
        }
        List<Path> files;
        try (Stream<Path> stream = Files.list(bucket)) {
            files = stream.filter(Files::isRegularFile).sorted().toList();
        }
        if (files.size() != 1) {
            return "id=" + id + " reason=expected-single-file-found-" + files.size()
                    + " expected.dir=" + bucket + " source.url=" + sourceUrl;
        }
        Path artifact = files.get(0);
        long actualBytes = Files.size(artifact);
        if (actualBytes != expectedBytes) {
            return "id=" + id + " reason=size-mismatch file=" + artifact
                    + " actual.bytes=" + actualBytes + " expected.bytes=" + expectedBytes
                    + " source.url=" + sourceUrl;
        }
        String actualSha = sha256(artifact);
        if (!expectedSha.equals(actualSha)) {
            return "id=" + id + " reason=sha256-mismatch file=" + artifact
                    + " actual.sha256=" + actualSha + " expected.sha256=" + expectedSha
                    + " source.url=" + sourceUrl;
        }
        System.out.println("OK id=" + id + " loader=" + loader + " side=" + side
                + " bytes=" + actualBytes + " sha256=" + actualSha
                + " file=" + artifact.getFileName());
        return null;
    }

    private String label(Path path) {
        return path.startsWith(root) ? root.relativize(path).toString() : path.toString();
    }

    private static String value(Properties props, String key) {
        String raw = props.getProperty(key);
        return raw == null ? "" : raw.trim();
    }

    private static String sha256(Path path) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(path)) {
            byte[] buffer = new byte[16384];
            for (int read; (read = in.read(buffer)) >= 0;) {
                digest.update(buffer, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}
