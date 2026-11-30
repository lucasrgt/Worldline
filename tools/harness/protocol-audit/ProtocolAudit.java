import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Single-file JDK 21 entry point for the protocol determinism and flakiness static auditor.
 *
 * <pre>
 * java tools/harness/protocol-audit/ProtocolAudit.java [--out FILE] [--all-sites] [--self-test]
 * </pre>
 */
public final class ProtocolAudit {
    private ProtocolAudit() { }

    public static void main(String[] arguments) {
        try {
            if (Runtime.version().feature() != 21) {
                throw new IllegalStateException(
                        "protocol-audit requires JDK 21 (found " + Runtime.version().feature() + ")");
            }
            Path root = Path.of("").toAbsolutePath().normalize();
            Path classes = compile(root);
            List<String> command = new ArrayList<>(List.of(
                    tool("java"), "-Xmx1g", "-cp", classes.toString(), "ProtocolAuditMain"));
            command.addAll(Arrays.asList(arguments));
            Process process = new ProcessBuilder(command).directory(root.toFile()).inheritIO().start();
            if (!process.waitFor(300, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new IllegalStateException("protocol-audit timed out");
            }
            if (process.exitValue() != 0) System.exit(process.exitValue());
        } catch (Exception error) {
            System.err.println("protocol-audit failed: " + error.getMessage());
            System.exit(1);
        }
    }

    private static Path compile(Path root) throws Exception {
        Path toolDir = root.resolve("tools/harness/protocol-audit/tool");
        List<Path> sources = new ArrayList<>();
        try (Stream<Path> listing = Files.list(toolDir)) {
            listing.filter(p -> p.toString().endsWith(".java")).sorted().forEach(sources::add);
        }
        Path out = root.resolve(".worldline/protocol-audit/classes");
        Path stamp = out.resolve(".stamp");
        String signature = signature(root, sources);
        if (Files.isRegularFile(out.resolve("ProtocolAuditMain.class")) && Files.isRegularFile(stamp)
                && Files.readString(stamp, StandardCharsets.UTF_8).equals(signature)) {
            return out;
        }
        deleteTree(out);
        Files.createDirectories(out);
        List<String> javac = new ArrayList<>(List.of(
                tool("javac"), "-encoding", "UTF-8", "--release", "21",
                "-Xlint:all,-options", "-Werror", "-d", out.toString()));
        for (Path source : sources) javac.add(source.toString());
        Process process = new ProcessBuilder(javac).directory(root.toFile()).inheritIO().start();
        if (!process.waitFor(120, TimeUnit.SECONDS) || process.exitValue() != 0) {
            throw new IllegalStateException("javac protocol-audit failed");
        }
        Files.writeString(stamp, signature, StandardCharsets.UTF_8);
        return out;
    }

    private static String signature(Path root, List<Path> sources) throws IOException {
        StringBuilder builder = new StringBuilder(System.getProperty("java.version")).append('\n');
        for (Path file : sources) {
            builder.append(root.relativize(file)).append('|').append(Files.size(file)).append('|')
                    .append(Files.getLastModifiedTime(file).toMillis()).append('\n');
        }
        return builder.toString();
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        if (Files.isDirectory(dir)) {
            List<Path> entries;
            try (Stream<Path> listing = Files.list(dir)) { entries = listing.toList(); }
            for (Path entry : entries) deleteTree(entry);
        }
        Files.deleteIfExists(dir);
    }

    private static String tool(String name) {
        return Path.of(System.getProperty("java.home"), "bin", name).toString();
    }
}
