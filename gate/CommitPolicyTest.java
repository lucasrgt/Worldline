import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Proves the schema-2 baseline resolves across mirror rewrites and fails closed on shallow clones. */
public final class CommitPolicyTest {
    private static final String DATE = "2026-11-29T22:03:02-03:00";
    private static final String SUBJECT = "refactor(testkit): group the TestKit product under testkit/";

    private CommitPolicyTest() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        Path root = Files.createTempDirectory("worldline-commit-policy-");
        try {
            testCleanAndMirrorTwin(root);
            testShallowAndAmbiguousFailClosed(root);
            testAttributionLines(root);
            testGuardedPathsAndReasons(root);
        } finally {
            SafeTreeDelete.delete(root);
        }
        System.out.println("  commit policy self-test: passed");
    }

    private static void testCleanAndMirrorTwin(Path root) throws Exception {
        Path origin = Files.createDirectories(root.resolve("origin"));
        initRepo(origin);
        commit(origin, "pre-policy commit", "a.txt", "1\n", null);
        commit(origin, SUBJECT, "gate/architecture/commit-policy.properties",
                "schema=2\nbaseline.author_date=" + DATE + "\nbaseline.subject=" + SUBJECT + "\n", DATE);
        commit(origin, "feat(gate): add first audited check", "b.txt", "2\n", null);
        require(CommitPolicy.checkHistory(origin).isEmpty(), "expected clean history to pass");

        // Mirror rewrite changes commit SHAs while keeping baseline author date and subject identical.
        Path mirror = Files.createDirectories(root.resolve("mirror"));
        initRepo(mirror);
        commit(mirror, "rewritten pre-policy commit", "a.txt", "1\n", null);
        commit(mirror, SUBJECT, "gate/architecture/commit-policy.properties",
                "schema=2\nbaseline.author_date=" + DATE + "\nbaseline.subject=" + SUBJECT + "\n", DATE);
        commit(mirror, "feat(gate): add first audited check", "b.txt", "2\n", null);
        require(CommitPolicy.checkHistory(mirror).isEmpty(), "expected mirrored twin to pass");

        commit(mirror, "bad subject after baseline", "c.txt", "3\n", null);
        List<String> bad = CommitPolicy.checkHistory(mirror);
        require(bad.size() == 1 && bad.get(0).contains("subject is not 'type(scope): summary'"),
                "expected violation after baseline, got: " + bad);
    }

    private static void testAttributionLines(Path root) {
        String clean = "fix(gate): keep the report\n\nThe report lost its header; a co-author found it.\n";
        require(CommitPolicy.check(root, clean, "", "").isEmpty(), "a clean message failed");
        // The CI grep is a plain "generated with": it also rejects "regenerated with" in a body.
        for (String line : List.of("Co-Authored-By: Someone <someone@example.invalid>",
                "  co-authored-by: someone", "Generated with a tool", "The table was regenerated with the census."))
            require(CommitPolicy.check(root, clean + "\n" + line + "\n", "", "").stream()
                    .anyMatch(problem -> problem.contains("credits a co-author")), "attribution passed: " + line);
    }

    private static void testGuardedPathsAndReasons(Path root) {
        String plain = "fix(gate): keep the report\n\nBody.\n";
        String reasoned = plain + "\nArchitecture-Change: the report keeps its header\n";
        for (String path : List.of("gate/Check.java", "oracles/harness/CaseRun.java", ".github/workflows/gate.yml",
                "AGENTS.md")) {
            require(CommitPolicy.check(root, plain, "1\t0\t" + path + "\n", "").stream()
                    .anyMatch(problem -> problem.contains("Architecture-Change")), "unguarded: " + path);
            require(CommitPolicy.check(root, reasoned, "1\t0\t" + path + "\n", "").isEmpty(), "refused: " + path);
        }
        for (String path : List.of("oracles/server-simulation/ServerLockstep.java", "census/functional/table.tsv",
                "oracles/protocol/scenarios/m1/src/Smoke.java", "docs/reference/gate.md"))
            require(CommitPolicy.check(root, plain, "1\t0\t" + path + "\n", "").isEmpty(), "guarded: " + path);
        require(CommitPolicy.reasons(reasoned).isEmpty(), "a written reason was refused");
        require(CommitPolicy.reasons(plain + "\nArchitecture-Change: none\n").size() == 1
                && CommitPolicy.reasons(plain + "\nEvidence-Change: reseal\n").size() == 1,
                "a one-word reason passed");
    }

    private static void testShallowAndAmbiguousFailClosed(Path root) throws Exception {
        Path upstream = Files.createDirectories(root.resolve("upstream"));
        initRepo(upstream);
        commit(upstream, "pre-policy", "a.txt", "1\n", null);
        commit(upstream, SUBJECT, "gate/architecture/commit-policy.properties",
                "schema=2\nbaseline.author_date=" + DATE + "\nbaseline.subject=" + SUBJECT + "\n", DATE);
        commit(upstream, "feat(gate): tip", "b.txt", "2\n", null);

        Path shallow = root.resolve("shallow");
        ProcessCapture.require(root, List.of("git", "clone", "--quiet", "--depth=1",
                upstream.toUri().toString(), shallow.toString()), 30);
        List<String> shallowProblems = CommitPolicy.checkHistory(shallow);
        require(shallowProblems.size() == 1 && shallowProblems.get(0).contains("fetch full history"),
                "shallow clone must fail closed, got: " + shallowProblems);

        commit(upstream, SUBJECT, "d.txt", "4\n", DATE);
        List<String> ambiguous = CommitPolicy.checkHistory(upstream);
        require(ambiguous.size() == 1 && ambiguous.get(0).contains("ambiguous baseline"),
                "duplicate baseline must fail closed, got: " + ambiguous);
    }

    private static void initRepo(Path repo) throws Exception {
        ProcessCapture.require(repo, List.of("git", "init", "--quiet"), 30);
        ProcessCapture.require(repo, List.of("git", "config", "user.name", "Worldline Test"), 30);
        ProcessCapture.require(repo, List.of("git", "config", "user.email", "worldline@example.invalid"), 30);
    }

    private static void commit(Path repo, String message, String file, String content,
            String authorDate) throws Exception {
        Path target = repo.resolve(file);
        Files.createDirectories(target.getParent());
        Files.writeString(target, content, StandardCharsets.UTF_8);
        ProcessCapture.require(repo, List.of("git", "add", file), 30);
        List<String> cmd = new ArrayList<>(List.of("git", "commit", "--quiet", "-m", message));
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(repo.toFile()).redirectErrorStream(true);
        // A hook exports GIT_DIR and GIT_INDEX_FILE: the commit must stay in the throwaway repository.
        pb.environment().keySet().removeIf(key -> key.startsWith("GIT_"));
        if (authorDate != null) pb.environment().put("GIT_AUTHOR_DATE", authorDate);
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(p.waitFor() == 0, "git commit failed: " + out);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
