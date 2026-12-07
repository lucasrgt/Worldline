import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Isolated checks for ChangelogTool against conventional commits, merges, and DocValue markers. */
public final class ChangelogToolTest {
    private ChangelogToolTest() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        Path temp = Files.createTempDirectory("worldline-changelog-test-").toAbsolutePath();
        try {
            runFixtureTests(temp);
        } finally {
            deleteTree(temp);
        }
        System.out.println("  changelog tool self-test: passed");
    }

    private static void runFixtureTests(Path root) throws Exception {
        git(root, "init");
        git(root, "config", "user.email", "test@lazuria.invalid");
        git(root, "config", "user.name", "Test User");
        String existingChangelog = "# Changelog\n\n## 2.0.0\n\n"
                + "Sealed <!-- worldline:value protocol.b173.total -->577<!-- /worldline:value --> scenarios.\n";
        Files.writeString(root.resolve("CHANGELOG.md"), existingChangelog, StandardCharsets.UTF_8);
        git(root, "add", "CHANGELOG.md");
        git(root, "commit", "-m", "chore(release): tag 2.0.0");
        git(root, "tag", "v2.0.0");

        commit(root, "a.txt", "1", "feat(release): add deterministic maven bundle");
        commit(root, "b.txt", "2", "fix(notices): include missing mapping descriptors");
        commit(root, "c.txt", "3", "feat(release): add deterministic maven bundle");
        commit(root, "d.txt", "4", "chore(merge): bring side branch into main");
        git(root, "checkout", "-b", "topic");
        commit(root, "e.txt", "5", "docs(releases): document dry-run central layout");
        git(root, "checkout", "-");
        git(root, "merge", "--no-ff", "topic", "-m", "Merge branch 'topic'");

        String detected = ChangelogTool.detectLastReleaseRef(root);
        require("v2.0.0".equals(detected), "expected v2.0.0 tag, got: " + detected);
        List<String> subjects = ChangelogTool.readCommitSubjects(root, detected, "HEAD");
        require(subjects.size() == 3, "expected 3 non-merge unique commits, got: " + subjects);
        require(subjects.stream().noneMatch(s -> s.toLowerCase().contains("merge")),
                "merge subject leaked: " + subjects);

        String section = ChangelogTool.renderSection("2.1.0", detected, "HEAD", subjects);
        require(section.contains("### Features") && section.contains("- **release:** add deterministic maven bundle"),
                "missing feature section: " + section);
        require(section.contains("### Fixes") && section.contains("- **notices:** include missing mapping descriptors"),
                "missing fix section: " + section);
        require(section.contains("### Documentation") && section.contains("- **releases:**"),
                "missing docs section: " + section);

        String merged = ChangelogTool.insertSection(existingChangelog, "2.1.0", section, false);
        require(merged.indexOf("## 2.1.0") < merged.indexOf("## 2.0.0"), "new section must precede 2.0.0");
        require(merged.contains("<!-- worldline:value protocol.b173.total -->577<!-- /worldline:value -->"),
                "worldline:value marker must stay intact");

        String updated = ChangelogTool.insertSection(merged, "2.1.0",
                section.replace("add deterministic maven bundle", "updated note"), true);
        require(updated.contains("updated note") && !updated.contains("add deterministic maven bundle"),
                "replace mode failed to update 2.1.0 section cleanly");
        require(updated.contains("<!-- worldline:value protocol.b173.total -->577<!-- /worldline:value -->"),
                "worldline:value marker vanished during replace");
    }

    private static void commit(Path root, String file, String content, String message)
            throws IOException, InterruptedException {
        Files.writeString(root.resolve(file), content, StandardCharsets.UTF_8);
        git(root, "add", file);
        git(root, "commit", "-m", message);
    }

    private static void git(Path root, String... args) throws IOException, InterruptedException {
        String[] full = new String[args.length + 3];
        full[0] = "git";
        full[1] = "-C";
        full[2] = root.toString();
        System.arraycopy(args, 0, full, 3, args.length);
        Process process = new ProcessBuilder(full).redirectErrorStream(true).start();
        byte[] out = process.getInputStream().readAllBytes();
        int exit = process.waitFor();
        if (exit != 0) throw new IllegalStateException("git failed (" + exit + "): "
                + new String(out, StandardCharsets.UTF_8));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) return;
        try (var stream = Files.list(root)) {
            for (Path child : stream.toList()) {
                if (Files.isDirectory(child)) deleteTree(child);
                else Files.delete(child);
            }
        }
        Files.delete(root);
    }
}
