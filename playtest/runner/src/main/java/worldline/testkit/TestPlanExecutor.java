package worldline.testkit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.lazuria.playtest.SuiteDefinition;
import org.lazuria.playtest.TestPlan;

/** Executes one already-collected plan without owning reporter lifecycle. */
final class TestPlanExecutor {
    TestRunResult run(TestPlan plan, RunnerOptions options, TestReporter sink, boolean globalOnly,
            RunControl control) {
        List<CollectedTest> selected = select(plan, options, globalOnly);
        List<TestResult> results = new ArrayList<>(); List<SuiteDefinition> active = new ArrayList<>();
        String fatal = null;
        for (int index = 0; index < selected.size() && fatal == null; ) {
            List<CollectedTest> unit = unit(selected, index);
            if (options.bail > 0 && control.failures >= options.bail) {
                for (CollectedTest test : unit) finish(terminal(test, index++, plan.specName(),
                        TestStatus.INTERRUPTED, "bail threshold reached", options.seed), results, sink, control);
                continue;
            }
            List<TestResult> finished;
            try {
                if (!unit.get(0).skipped && !unit.get(0).todo) enter(active, unit.get(0));
                for (CollectedTest test : unit) sink.testQueued(test.path);
                finished = unit.get(0).batch != null && !unit.get(0).skipped
                        ? new BatchExecutor(options, sink, control.progress).run(index, plan.specName(), unit,
                                test -> enter(active, test))
                        : Collections.singletonList(execute(index, plan.specName(), unit.get(0), options, sink,
                                control.progress));
            } catch (SuiteHookFailure failure) { fatal = failure.getMessage(); break; }
            for (TestResult result : finished) {
                finish(result, results, sink, control);
                if (RuntimeIsolationException.class.getName().equals(result.errorType()))
                    fatal = result.errorMessage();
            }
            index += unit.size();
        }
        try { exit(active, 0); }
        catch (RuntimeException | Error failure) { fatal = append(fatal, "afterAll failed: " + describe(failure)); }
        return new TestRunResult(results, 0, fatal, true);
    }

    /** The tests from {@code index} on that share a world: one, unless it is in a batch. */
    private static List<CollectedTest> unit(List<CollectedTest> selected, int index) {
        CollectedTest first = selected.get(index);
        int end = index + 1;
        while (first.batch != null && !first.skipped && end < selected.size()
                && selected.get(end).batch == first.batch) end++;
        return selected.subList(index, end);
    }

    private static void finish(TestResult result, List<TestResult> results, TestReporter sink, RunControl control) {
        results.add(result);
        for (java.nio.file.Path artifact : result.artifacts()) sink.artifactRecorded(result.path(), artifact);
        sink.testFinished(result);
        control.progress.finished(result);
        if (result.status() == TestStatus.FAILED
                || result.status() == TestStatus.INTERRUPTED && result.errorType() != null) control.failures++;
    }

    private static final class SuiteHookFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;
        SuiteHookFailure(Throwable cause) { super("suite hook failed: " + describe(cause), cause); }
    }

    private static void enter(List<SuiteDefinition> active, CollectedTest test) {
        try { transition(active, test.suites); }
        catch (RuntimeException | Error failure) { throw new SuiteHookFailure(failure); }
    }

    private TestResult execute(int index, String spec, CollectedTest test, RunnerOptions options,
            TestReporter reporter, RunnerProgress progress) {
        TestSettings settings = TestSettings.resolve(test.body, options);
        if (test.todo) return terminal(test, index, spec, TestStatus.TODO, "todo", settings.seed);
        if (test.skipped) return terminal(test, index, spec, TestStatus.SKIPPED, "skipped", settings.seed);
        try { settings.validate(options); }
        catch (RuntimeException failure) { return failure(test, index, spec, 0, 0, settings.seed, failure, null); }
        if (test.concurrent && options.provider != null) return failure(test, index, spec, 0, 0,
                settings.seed, new IllegalStateException("official runtime tests cannot be concurrent"), null);
        String id = id(spec, test.path, index); ArtifactStore artifacts;
        try { artifacts = new ArtifactStore(options.artifacts, id); }
        catch (Exception failure) { return failure(test, index, spec, 0, 0, settings.seed, failure, null); }
        if (test.definition.attempts() > 0)
            return new ChanceExecutor(options, reporter, progress).run(index, spec, test, settings, artifacts);
        if (test.definition.actions() > 0)
            return new ModelExecutor(options, progress, test, settings, artifacts).run(index, spec, reporter);
        int retries = Math.max(options.retry, test.retries()); long duration = 0;
        AttemptOutcome last = null;
        AttemptExecutor executor = new AttemptExecutor(test, options, settings, artifacts);
        for (int attempt = 1; attempt <= retries + 1; attempt++) {
            reporter.testStarted(test.path, attempt);
            long timeout = options.timeoutOverride ? options.timeout : test.definition.timeoutMillis();
            executor.progress(progress.attempt(spec, test.path, attempt, retries + 1, settings.seed, timeout));
            last = executor.execute(attempt, timeout, null, true); duration += last.durationMillis;
            if (last.skipReason != null && last.failure == null) return result(test, id, spec,
                    TestStatus.SKIPPED, last.skipReason, null, duration, attempt, settings.seed, artifacts);
            if (last.failure == null) return result(test, id, spec,
                    attempt == 1 ? TestStatus.PASSED : TestStatus.FLAKY,
                    attempt == 1 ? null : "passed after retry", null, duration, attempt, settings.seed, artifacts);
        }
        if (options.minimize && last != null && last.context != null && last.context.scenario() != null)
            executor.minimize(last, options.timeoutOverride ? options.timeout : test.definition.timeoutMillis());
        if (last != null) executor.recordModTest(last);
        return failure(test, index, spec, duration, retries + 1, settings.seed, last.failure, artifacts);
    }

    static boolean hasOnly(TestPlan plan, RunnerOptions options) {
        for (CollectedTest test : PlanIndex.collect(plan, options)) if (test.only) return true; return false;
    }
    static List<CollectedTest> select(TestPlan plan, RunnerOptions options, boolean hasOnly) {
        List<CollectedTest> tests = PlanIndex.collect(plan, options), selected = new ArrayList<>();
        Set<Object> batches = Collections.newSetFromMap(new IdentityHashMap<>());
        for (CollectedTest test : tests)
            if (test.batch != null && matches(test, options, hasOnly)) batches.add(test.batch);
        for (CollectedTest test : tests)
            if (test.batch == null ? matches(test, options, hasOnly) : batches.contains(test.batch)) selected.add(test);
        return options.shuffle ? shuffled(selected, new Random(options.seed)) : selected;
    }

    private static boolean matches(CollectedTest test, RunnerOptions options, boolean hasOnly) {
        return (!hasOnly || test.only)
                && (options.namePattern == null || options.namePattern.matcher(test.path).find())
                && (options.filePattern == null
                        || options.filePattern.matcher(test.definition.location().file()).find())
                && (options.tag == null || test.definition.tags().contains(options.tag))
                && (options.line <= 0 || test.definition.location().line() == options.line);
    }

    /** The tests of a batch stay together and in order. */
    private static List<CollectedTest> shuffled(List<CollectedTest> tests, Random random) {
        List<List<CollectedTest>> units = new ArrayList<>();
        for (int index = 0; index < tests.size(); index += units.get(units.size() - 1).size())
            units.add(unit(tests, index));
        Collections.shuffle(units, random);
        List<CollectedTest> result = new ArrayList<>();
        for (List<CollectedTest> unit : units) result.addAll(unit);
        return result;
    }

    private static void transition(List<SuiteDefinition> active, List<SuiteDefinition> target) {
        int common = 0;
        while (common < active.size() && common < target.size() && active.get(common) == target.get(common)) common++;
        exit(active, common);
        for (int index = common; index < target.size(); index++) {
            SuiteDefinition suite = target.get(index);
            for (Runnable hook : suite.beforeAllHooks()) hook.run(); active.add(suite);
        }
    }
    private static void exit(List<SuiteDefinition> active, int remaining) {
        for (int index = active.size() - 1; index >= remaining; index--) {
            List<Runnable> hooks = active.remove(index).afterAllHooks();
            for (int hook = hooks.size() - 1; hook >= 0; hook--) hooks.get(hook).run();
        }
    }
    static TestResult terminal(CollectedTest test, int index, String spec,
            TestStatus status, String note, long seed) {
        return result(test, id(spec, test.path, index), spec, status, note, null, 0, 0, seed, null);
    }
    static TestResult failure(CollectedTest test, int index, String spec, long duration,
            int attempts, long seed, Throwable failure, ArtifactStore artifacts) {
        return result(test, id(spec, test.path, index), spec,
                interrupted(failure) ? TestStatus.INTERRUPTED : TestStatus.FAILED,
                null, failure, duration, attempts, seed, artifacts);
    }
    static TestResult result(CollectedTest test, String id, String spec, TestStatus status,
            String note, Throwable failure, long duration, int attempts, long seed, ArtifactStore artifacts) {
        TestResult.Builder builder = TestResult.builder(id, spec, test.path, test.definition.location());
        builder.status = !test.optional() ? status : status == TestStatus.FAILED ? TestStatus.OPTIONAL_FAILED
                : status == TestStatus.FLAKY ? TestStatus.PASSED : status;
        builder.note = note; builder.durationMillis = duration;
        builder.attempts = attempts; builder.seed = seed; builder.tags.addAll(test.definition.tags());
        if (failure != null) {
            builder.errorType = failure.getClass().getName(); builder.errorMessage = failure.getMessage();
            builder.failureLine = line(failure, test.definition.location().file());
            if (failure instanceof org.lazuria.playtest.WorldlineAssertionError) {
                org.lazuria.playtest.WorldlineAssertionError assertion =
                        (org.lazuria.playtest.WorldlineAssertionError) failure;
                builder.expected = assertion.expected(); builder.received = assertion.received();
                if (assertion.divergence() != null) {
                    builder.divergenceTick = assertion.divergence().tick();
                    builder.divergenceField = assertion.divergence().field();
                    builder.divergenceRole = assertion.divergence().role();
                }
            }
        }
        if (artifacts != null) builder.artifacts.addAll(artifacts.files()); return builder.build();
    }
    private static int line(Throwable failure, String file) {
        for (StackTraceElement frame : failure.getStackTrace())
            if (file.equals(frame.getFileName()) && frame.getLineNumber() > 0) return frame.getLineNumber();
        return -1;
    }
    private static boolean interrupted(Throwable failure) {
        for (Throwable value = failure; value != null; value = value.getCause())
            if (value instanceof InterruptedException) return true; return false;
    }
    static String id(String spec, String path, int index) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                    (spec + "\n" + path + "\n" + index).getBytes(StandardCharsets.UTF_8));
            StringBuilder value = new StringBuilder("t");
            for (int item = 0; item < 8; item++) value.append(String.format("%02x", digest[item] & 255));
            return value.toString();
        } catch (NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }
    private static String append(String left, String right) { return left == null ? right : left + "; " + right; }
    private static String describe(Throwable failure) {
        return failure.getClass().getSimpleName() + ": " + String.valueOf(failure.getMessage());
    }
}
