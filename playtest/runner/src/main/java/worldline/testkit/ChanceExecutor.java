package worldline.testkit;

/**
 * Runs a test of something random on one seed after another, until enough attempts passed or too few are
 * left. The seeds follow each other, so the result is the same on every run.
 */
final class ChanceExecutor {
    private final RunnerOptions options;
    private final TestReporter reporter;
    private final RunnerProgress progress;

    ChanceExecutor(RunnerOptions options, TestReporter reporter, RunnerProgress progress) {
        this.options = options; this.reporter = reporter; this.progress = progress;
    }

    TestResult run(int index, String spec, CollectedTest test, TestSettings settings, ArtifactStore artifacts) {
        int required = test.definition.requiredSuccesses(), attempts = test.definition.attempts();
        long timeout = options.timeoutOverride ? options.timeout : test.definition.timeoutMillis(), duration = 0;
        StringBuilder seeds = new StringBuilder();
        Throwable last = null;
        int passed = 0, attempt = 0;
        while (passed < required && attempt - passed <= attempts - required) {
            TestSettings own = settings.seed(settings.seed + attempt++);
            reporter.testStarted(test.path, attempt);
            AttemptExecutor executor = new AttemptExecutor(test, options, own, artifacts);
            executor.progress(progress.attempt(spec, test.path, attempt, attempts, own.seed, timeout));
            AttemptOutcome outcome = executor.execute(attempt, timeout, null, true);
            duration += outcome.durationMillis;
            Throwable failure = outcome.failure;
            if (failure == null && outcome.skipReason != null)
                return TestPlanExecutor.result(test, TestPlanExecutor.id(spec, test.path, index), spec,
                        TestStatus.SKIPPED, outcome.skipReason, null, duration, attempt, settings.seed, artifacts);
            if (failure instanceof RuntimeIsolationException || failure instanceof InterruptedException)
                return TestPlanExecutor.failure(test, index, spec, duration, attempt, own.seed, failure, artifacts);
            if (failure == null) passed++; else last = failure;
            seeds.append("\n  seed ").append(own.seed).append("  ")
                    .append(ReportText.symbol(failure == null ? TestStatus.PASSED : TestStatus.FAILED, options.unicode))
                    .append(failure == null ? "" : "  " + firstLine(failure));
        }
        String told = passed + " of " + attempt + " attempts passed; " + required + " required";
        if (passed >= required) return TestPlanExecutor.result(test, TestPlanExecutor.id(spec, test.path, index), spec,
                TestStatus.PASSED, told, null, duration, attempt, settings.seed, artifacts);
        AssertionError failure = new AssertionError(told + "\n" + seeds);
        failure.setStackTrace(last.getStackTrace());
        return TestPlanExecutor.failure(test, index, spec, duration, attempt, settings.seed, failure, artifacts);
    }

    private static String firstLine(Throwable failure) {
        return String.valueOf(failure.getMessage()).split("\n", 2)[0];
    }
}
