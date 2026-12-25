package worldline.testkit;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Runs the tests of one batch in one world, in the order they were declared. A failure leaves the world
 * in a state nobody asked for, so the tests after it are skipped; a retry starts the whole batch again.
 */
final class BatchExecutor {
    private final RunnerOptions options;
    private final TestReporter reporter;
    private final RunnerProgress progress;

    BatchExecutor(RunnerOptions options, TestReporter reporter, RunnerProgress progress) {
        this.options = options; this.reporter = reporter; this.progress = progress;
    }

    /** {@code enter} runs the hooks of the groups a test is in, before its first attempt. */
    List<TestResult> run(int index, String spec, List<CollectedTest> tests, Consumer<CollectedTest> enter) {
        int retries = options.retry;
        for (CollectedTest test : tests) retries = Math.max(retries, test.retries());
        List<TestResult> results = null;
        for (int attempt = 1; attempt <= retries + 1; attempt++) {
            results = attempt(index, spec, tests, enter, attempt, retries + 1);
            if (results.stream().noneMatch(BatchExecutor::failed)) break;
        }
        return results;
    }

    private static boolean failed(TestResult result) {
        return result.status() == TestStatus.FAILED || result.status() == TestStatus.INTERRUPTED;
    }

    private List<TestResult> attempt(int index, String spec, List<CollectedTest> tests, Consumer<CollectedTest> enter,
            int attempt, int attempts) {
        AttemptWorld world = new AttemptWorld();
        List<TestResult> results = new ArrayList<>();
        boolean broken = false;
        for (int position = 0; position < tests.size(); position++) {
            CollectedTest test = tests.get(position);
            TestSettings settings = TestSettings.resolve(test.body, options);
            if (test.todo) results.add(TestPlanExecutor.terminal(test, index + position, spec, TestStatus.TODO, "todo",
                    settings.seed));
            else if (broken) results.add(TestPlanExecutor.terminal(test, index + position, spec, TestStatus.SKIPPED,
                    "an earlier test in batch \"" + name(test) + "\" failed", settings.seed));
            else {
                enter.accept(test);
                TestResult result = one(index + position, spec, test, settings, world, attempt, attempts,
                        position + 1 < tests.size());
                broken = failed(result);
                results.add(result);
            }
        }
        if (!world.over()) world.thread.execute(() -> world.close(null)); // when the last test did not run
        world.thread.shutdown();
        return results;
    }

    private TestResult one(int index, String spec, CollectedTest test, TestSettings settings, AttemptWorld world,
            int attempt, int attempts, boolean keep) {
        ArtifactStore artifacts;
        try {
            settings.validate(options);
            artifacts = new ArtifactStore(options.artifacts, TestPlanExecutor.id(spec, test.path, index));
        } catch (Exception failure) {
            return TestPlanExecutor.failure(test, index, spec, 0, 0, settings.seed, failure, null);
        }
        reporter.testStarted(test.path, attempt);
        long timeout = options.timeoutOverride ? options.timeout : test.definition.timeoutMillis();
        AttemptExecutor executor = new AttemptExecutor(test, options, settings, artifacts);
        executor.progress(progress.attempt(spec, test.path, attempt, attempts, settings.seed, timeout));
        AttemptOutcome outcome = executor.execute(attempt, timeout, null, true, world, keep);
        if (outcome.failure != null) return TestPlanExecutor.failure(test, index, spec, outcome.durationMillis, attempt,
                settings.seed, outcome.failure, artifacts);
        TestStatus status = outcome.skipReason != null ? TestStatus.SKIPPED
                : attempt == 1 ? TestStatus.PASSED : TestStatus.FLAKY;
        return TestPlanExecutor.result(test, TestPlanExecutor.id(spec, test.path, index), spec, status,
                outcome.skipReason != null ? outcome.skipReason : attempt == 1 ? null : "passed after retry", null,
                outcome.durationMillis, attempt, settings.seed, artifacts);
    }

    private static String name(CollectedTest test) {
        for (int index = test.suites.size() - 1; index >= 0; index--)
            if (test.suites.get(index).batchMode()) return test.suites.get(index).name();
        return test.path;
    }
}
