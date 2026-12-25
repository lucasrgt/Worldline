package worldline.testkit;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.lazuria.playtest.PlaytestSpec;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.batch;
import static org.lazuria.playtest.Playtest.describe;
import static org.lazuria.playtest.Playtest.game;
import static org.lazuria.playtest.Playtest.test;

/** Tests that may fail, and tests that need some of their seeds to pass. */
public final class RequiredTestsTest {
    private static Path root;
    private static int runs;

    private RequiredTestsTest() {}

    public static void main(String[] arguments) throws Exception {
        root = Files.createTempDirectory("worldline-required-tests-");
        optional();
        chances();
        refusals();
        System.out.println("RequiredTestsTest passed");
    }

    private static void optional() throws Exception {
        Path junit = root.resolve("junit.xml");
        ByteArrayOutputStream console = new ByteArrayOutputStream();
        TestReporter reporters = new CompositeReporter(new JUnitReporter(junit),
                new DefaultReporter(new PrintStream(console, true, "UTF-8"), true));
        int[] flaky = new int[1];
        TestRunResult result = new TestRunner().run(spec(() -> {
            test("known bug", ctx -> expect(1).toBe(2)).optional();
            describe("group", () -> test("inside", ctx -> expect(3).toBe(4))).optional();
            test("slow start", ctx -> expect(flaky[0]++).toBe(1)).optional().retry(1);
            test("works", ctx -> {}).optional();
        }), options().bail(1), reporters);
        require(result.passed(), "optional failures do not fail the run");
        require(statuses(result).equals(Arrays.asList(TestStatus.OPTIONAL_FAILED, TestStatus.OPTIONAL_FAILED,
                TestStatus.PASSED, TestStatus.PASSED)), statuses(result).toString());
        String told = new String(console.toByteArray(), StandardCharsets.UTF_8);
        require(told.contains(" \u25cb known bug") && told.contains("Expected  2")
                && told.contains("0 failed | 2 passed") && told.contains("| 2 optional failed"), told);
        String xml = new String(Files.readAllBytes(junit), StandardCharsets.UTF_8);
        require(xml.contains("failures=\"0\" skipped=\"2\"") && xml.contains("optional test failed: "), xml);
    }

    private static void chances() {
        List<Long> seeds = new ArrayList<>();
        TestRunResult passed = run(() -> test("even seeds", game().seed(10).run(ctx -> {
            seeds.add(ctx.seed());
            expect(ctx.seed() % 2).toBe(0L);
        })).requiredSuccesses(2).attempts(5));
        require(passed.passed() && seeds.equals(Arrays.asList(10L, 11L, 12L)), "stops at the second pass: " + seeds);
        require("2 of 3 attempts passed; 2 required".equals(passed.tests().get(0).note())
                && passed.tests().get(0).attempts() == 3, passed.tests().get(0).note());
        seeds.clear();
        TestRunResult failed = run(() -> test("fourths", game().seed(173).run(ctx -> {
            seeds.add(ctx.seed());
            expect(ctx.seed() % 4).toBe(0L);
        })).requiredSuccesses(3).attempts(5));
        String told = failed.tests().get(0).errorMessage();
        require(failed.count(TestStatus.FAILED) == 1 && seeds.size() == 3, "stops when 3 of 5 cannot pass: " + seeds);
        require(told.startsWith("0 of 3 attempts passed; 3 required\n\n  seed 173  \u00d7  ")
                && told.contains("\n  seed 175  \u00d7  ") && failed.tests().get(0).failureLine() > 0, told);
        TestRunResult skipped = run(() -> test("skips", ctx -> ctx.skip("no mod")).requiredSuccesses(1).attempts(2));
        require(skipped.count(TestStatus.SKIPPED) == 1, "a skip is not a pass");
    }

    private static void refusals() {
        refused("t: requiredSuccesses(k) and attempts(n) go together", () -> test("t", ctx -> {}).attempts(2));
        refused("t: 3 successes are more than the 2 attempts",
                () -> test("t", ctx -> {}).requiredSuccesses(3).attempts(2));
        refused("t: requiredSuccesses can't be combined with retry",
                () -> test("t", ctx -> {}).requiredSuccesses(1).attempts(2).retry(1));
        refused("t: requiredSuccesses needs a new world per attempt, so it can't be in the batch \"b\"",
                () -> batch("b", game(), () -> test("t", ctx -> {}).requiredSuccesses(1).attempts(2)));
    }

    private static RunnerOptions options() {
        return new RunnerOptions().artifacts(root.resolve("artifacts-" + runs++)).snapshots(root.resolve("snapshots"))
                .runtimeLock(root.resolve("runtime.lock"));
    }

    private static TestRunResult run(Runnable define) { return new TestRunner().run(spec(define), options(), null); }

    private static PlaytestSpec spec(Runnable define) {
        return new PlaytestSpec() {
            @Override protected void define() { define.run(); }
        };
    }

    private static void refused(String message, Runnable define) {
        String told;
        try {
            told = String.valueOf(run(define).fatalError());
            told = told.replace("collection failed: IllegalStateException: ", "");
        }
        catch (RuntimeException refused) { told = refused.getMessage(); }
        require(message.equals(told), "expected " + message + " but: " + told);
    }

    private static List<TestStatus> statuses(TestRunResult result) {
        List<TestStatus> statuses = new ArrayList<>();
        for (TestResult test : result.tests()) statuses.add(test.status());
        return statuses;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
