import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * The repository files a unit suite reads when it runs, from {@value #FILE}. A suite's test classes and
 * class path are already in its PASS-cache fingerprint; a page or an evidence file it opens by path is not,
 * so the cache would restore a pass after an edit to that file. The digest of these inputs joins the
 * fingerprint.
 */
final class TestInputs {
    static final String FILE = "gate/quality/test-inputs.properties";
    private final Path root;
    private final Properties declared;

    private TestInputs(Path root, Properties declared) { this.root = root; this.declared = declared; }

    static TestInputs load(Path root) throws IOException {
        Properties declared = StrictProperties.load(root.resolve(FILE));
        if (!"1".equals(declared.remove("schema"))) throw new IllegalStateException(FILE + " needs schema=1");
        return new TestInputs(root, declared);
    }

    /** The suites that declare inputs. */
    List<String> suites() { return declared.stringPropertyNames().stream().sorted().toList(); }

    /** The paths {@code suite} declares, relative to the repository root; empty for none. */
    List<String> of(String suite) {
        List<String> paths = new ArrayList<>();
        for (String path : declared.getProperty(suite, "").split(","))
            if (!path.isBlank()) paths.add(path.strip());
        return paths;
    }

    /** True when {@code path} is a declared input of {@code suite}, or lies in a declared folder. */
    boolean covers(String suite, String path) {
        return of(suite).stream().anyMatch(input -> path.equals(input) || path.startsWith(input + "/"));
    }

    /** A digest of the declared inputs of {@code suite}: each file's path and bytes, folders walked in order. */
    String digest(String suite) throws Exception {
        MessageDigest digest = HexDigest.sha256();
        for (String input : of(suite)) {
            Path path = root.resolve(input);
            if (!Files.exists(path))
                throw new IllegalStateException(FILE + ": " + suite + " names the missing " + input);
            try (Stream<Path> files = Files.walk(path)) {
                for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                    String name = root.relativize(file).toString().replace('\\', '/');
                    digest.update(name.getBytes(StandardCharsets.UTF_8));
                    digest.update((byte) 0);
                    digest.update(Files.readAllBytes(file));
                }
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}
