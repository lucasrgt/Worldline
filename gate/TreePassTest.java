import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** The pre-push record names one exact tree: an edit, a new file or an old record asks for the whole gate. */
public final class TreePassTest {
    private TreePassTest() { }

    public static void main(String[] arguments) throws Exception {
        Path root = Files.createTempDirectory("worldline-tree-pass-");
        try {
            git(root, "init", "-q");
            Files.writeString(root.resolve(".gitignore"), ".worldline/\nlocal/\n");
            Files.writeString(root.resolve("a.txt"), "one\n");
            TreePass passes = new TreePass(root);
            String first = passes.key();
            require(passes.earlier(first) == null, "a tree that never passed was reused");
            passes.record(first);
            require(passes.earlier(first) != null, "a recorded pass was not found");
            git(root, "add", "a.txt", ".gitignore");
            git(root, "-c", "user.name=t", "-c", "user.email=t@example.invalid", "commit", "-q", "-m", "one");
            require(passes.key().equals(first), "committing the tested tree changed its key");
            Files.createDirectories(root.resolve("local"));
            Files.writeString(root.resolve("local/ignored.txt"), "x");
            require(passes.key().equals(first), "an ignored file changed the key");
            Files.writeString(root.resolve("b.txt"), "new\n");
            require(!passes.key().equals(first), "an untracked file kept the key");
            Files.delete(root.resolve("b.txt"));
            Files.writeString(root.resolve("a.txt"), "two\n");
            require(!passes.key().equals(first), "an uncommitted edit kept the key");
            // An edit in the second of git add: equal times, so only the time of the index makes git reread.
            FileTime second = FileTime.from(Instant.now().minus(Duration.ofHours(1)).truncatedTo(ChronoUnit.SECONDS));
            git(root, "config", "core.trustctime", "false");
            Files.setLastModifiedTime(root.resolve("a.txt"), second);
            git(root, "add", "a.txt");
            String staged = passes.key();
            Files.writeString(root.resolve("a.txt"), "six\n");
            Files.setLastModifiedTime(root.resolve("a.txt"), second);
            Files.setLastModifiedTime(root.resolve(".git/index"), second);
            require(!passes.key().equals(staged), "an edit in the second of git add kept the key");
            Path record = root.resolve(".worldline/reports/tree-passes").resolve(first);
            Files.writeString(record, Instant.now().minus(TreePass.LIFE).minus(Duration.ofMinutes(1)).toString());
            require(passes.earlier(first) == null, "an expired pass was reused");
            Files.writeString(record, "damaged");
            require(passes.earlier(first) == null, "a damaged record was reused");
        } finally { SafeTreeDelete.delete(root); }
        System.out.println("  tree pass self-test: passed");
    }

    private static void git(Path root, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        ProcessCapture.require(root, command, 60);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
