import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Isolated checks that tracked game binaries, including AppCDS archives, fail the gate. */
public final class OracleConsumerCheckTest {
    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        for (String path : List.of("a.jar", "b/C.class", "c.zip", "d.litemod", "e.jsa", "F.JSA"))
            require(OracleConsumerCheck.forbidden(path), path + " is not rejected");
        for (String path : List.of("a.java", "jsa.txt", "docs/cds.md", "x.jsa.properties"))
            require(!OracleConsumerCheck.forbidden(path), path + " is rejected");
        Path root = Files.createTempDirectory("worldline-binaries-").toAbsolutePath();
        try {
            git(root, "init", "-q");
            Files.writeString(root.resolve("notes.txt"), "text\n", StandardCharsets.UTF_8);
            git(root, "add", "notes.txt");
            require(OracleConsumerCheck.trackedBinaries(isolated(root, "ls-files", "-z")).isEmpty(),
                    "a text-only index reports binaries");
            Path archive = root.resolve(".worldline-cds/server.jsa");
            Files.createDirectories(archive.getParent());
            Files.write(archive, new byte[] {1, 2, 3});
            git(root, "add", "-f", ".worldline-cds/server.jsa");
            require(OracleConsumerCheck.trackedBinaries(isolated(root, "ls-files", "-z"))
                    .equals(List.of(".worldline-cds/server.jsa")),
                    "a tracked AppCDS archive did not fail closed");
        } finally {
            SafeTreeDelete.delete(root);
        }
        System.out.println("  oracle consumer binaries self-test: passed");
    }

    /**
     * A git command on the scratch repository only. A commit hook exports GIT_DIR, GIT_INDEX_FILE and
     * GIT_WORK_TREE for the host repository; inherited, they would point this test at the host's index.
     */
    private static ProcessBuilder isolated(Path root, String... arguments) {
        List<String> command = new java.util.ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile());
        builder.environment().keySet().removeIf(name -> name.startsWith("GIT_"));
        builder.environment().put("GIT_CEILING_DIRECTORIES", root.getParent().toString());
        return builder;
    }

    private static void git(Path root, String... arguments) throws Exception {
        Process process = isolated(root, arguments).redirectErrorStream(true).start();
        process.getOutputStream().close();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(process.waitFor(60, TimeUnit.SECONDS) && process.exitValue() == 0, "git failed: " + output);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
