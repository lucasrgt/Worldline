import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Remembers which trees passed the whole gate in this worktree, so that the pre-push hook does not repeat the
 * run that just passed. A tree is every tracked and untracked file that git does not ignore, whether committed
 * or not, plus the JDK and the operating system. A pass counts for {@link #LIFE}. CI never reads these records.
 */
final class TreePass {
    static final Duration LIFE = Duration.ofHours(24);
    private final Path root, passes;

    TreePass(Path root) {
        this.root = root;
        this.passes = root.resolve(".worldline/reports/tree-passes");
    }

    /** The git tree id of the working tree, taken through a copy of the index, with the platform. */
    String key() throws Exception {
        Path index = Files.createTempFile("worldline-tree-", ".index");
        try {
            Path current = root.resolve(git(null, "rev-parse", "--git-path", "index"));
            // The copy keeps the time of the index: git rereads a file that is not older than its index.
            if (Files.isRegularFile(current)) Files.copy(current, index, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.COPY_ATTRIBUTES);
            else Files.delete(index); // git reads an empty file as a damaged index
            git(index, "add", "--all", "--", ".");
            MessageDigest digest = HexDigest.sha256();
            for (String part : List.of("worldline-tree-pass-v1", git(index, "write-tree"),
                    System.getProperty("java.runtime.version"), System.getProperty("os.name"),
                    System.getProperty("os.arch")))
                digest.update((part + "\0").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest.digest());
        } finally {
            Files.deleteIfExists(index);
            Files.deleteIfExists(index.resolveSibling(index.getFileName() + ".lock"));
        }
    }

    /** When the whole gate passed on {@code key}, or null when it did not within {@link #LIFE}. */
    String earlier(String key) throws IOException {
        Path pass = passes.resolve(key);
        if (!Files.isRegularFile(pass)) return null;
        String text = Files.readString(pass, StandardCharsets.UTF_8).trim();
        try {
            Duration age = Duration.between(Instant.parse(text), Instant.now());
            return age.isNegative() || age.compareTo(LIFE) > 0 ? null : text;
        } catch (java.time.format.DateTimeParseException damaged) {
            return null;
        }
    }

    void record(String key) throws IOException {
        Files.createDirectories(passes);
        Files.writeString(passes.resolve(key), Instant.now() + "\n", StandardCharsets.UTF_8);
    }

    private String git(Path index, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile())
                .redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().keySet().removeIf(name -> name.startsWith("GIT_")); // a hook's GIT_DIR is not ours
        if (index != null) builder.environment().put("GIT_INDEX_FILE", index.toString());
        Process process = builder.start();
        process.getOutputStream().close();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
        if (!process.waitFor(120, TimeUnit.SECONDS) || process.exitValue() != 0)
            throw new IllegalStateException("git " + arguments[0] + " could not name the working tree");
        return output;
    }
}
