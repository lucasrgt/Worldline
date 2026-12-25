package worldline.testkit;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.lazuria.playtest.ModelStep;
import org.lazuria.playtest.ModelTest;
import org.lazuria.playtest.TestCase;

/** Plays the sequences of a stateful test, each in a new world, and shrinks the first one that breaks a rule. */
final class ModelExecutor {
    private static final int SHRINK_ATTEMPTS = 200;
    private final RunnerOptions options;
    private final RunnerProgress progress;
    private final CollectedTest test;
    private final TestSettings settings;
    private final ArtifactStore artifacts;
    private final ModelTest model;
    private long duration;
    private int left = SHRINK_ATTEMPTS;

    ModelExecutor(RunnerOptions options, RunnerProgress progress, CollectedTest test, TestSettings settings,
            ArtifactStore artifacts) {
        this.options = options; this.progress = progress; this.test = test; this.settings = settings;
        this.artifacts = artifacts; model = ((TestCase) test.body).model();
    }

    TestResult run(int index, String spec, TestReporter reporter) {
        reporter.testStarted(test.path, 1);
        Random seeds = new Random(settings.seed);
        int actions = 0;
        for (int run = 1; run <= options.runs; run++) {
            long seed = run == 1 ? settings.seed : seeds.nextInt(Integer.MAX_VALUE);
            model.generate(seed, test.definition.actions());
            AttemptOutcome outcome = play(spec, run, seed, false);
            actions += model.steps().size();
            if (outcome.failure == null && outcome.skipReason != null) return TestPlanExecutor.result(test,
                    TestPlanExecutor.id(spec, test.path, index), spec, TestStatus.SKIPPED, outcome.skipReason, null,
                    duration, run, settings.seed, artifacts);
            if (outcome.failure == null) continue;
            Throwable failure = outcome.failure;
            if (model.broken() != null && !(failure instanceof RuntimeIsolationException))
                failure = shortest(spec, run, seed, failure);
            return TestPlanExecutor.failure(test, index, spec, duration, run, seed, failure, artifacts);
        }
        return TestPlanExecutor.result(test, TestPlanExecutor.id(spec, test.path, index), spec, TestStatus.PASSED,
                options.runs + " runs, " + actions + " actions", null, duration, options.runs, settings.seed,
                artifacts);
    }

    private AttemptOutcome play(String spec, int run, long seed, boolean last) {
        AttemptExecutor executor = new AttemptExecutor(test, options, settings.seed(seed), artifacts);
        long timeout = options.timeoutOverride ? options.timeout : test.definition.timeoutMillis();
        executor.progress(progress.attempt(spec, test.path, run, options.runs, seed, timeout));
        AttemptOutcome outcome = executor.execute(run, timeout, null, last);
        duration += outcome.durationMillis;
        return outcome;
    }

    /** Leaves out steps and makes values simpler while the same rule still breaks. */
    private Throwable shortest(String spec, int run, long seed, Throwable first) {
        String rule = model.broken();
        List<ModelStep> steps = model.steps();
        int before = steps.size();
        for (boolean better = true; better && left > 0; ) {
            better = false;
            for (int size = Math.max(steps.size() / 2, 1); size > 0; size /= 2)
                for (int start = 0; start + size <= steps.size() && left > 0; ) {
                    List<ModelStep> fewer = new ArrayList<>(steps);
                    fewer.subList(start, start + size).clear();
                    if (breaks(spec, run, seed, fewer, rule)) { steps = model.steps(); better = true; }
                    else start += size;
                }
            for (int at = 0; at < steps.size() && left > 0; at++)
                for (ModelStep simpler : steps.get(at).simpler()) {
                    List<ModelStep> same = new ArrayList<>(steps);
                    same.set(at, simpler);
                    if (left > 0 && breaks(spec, run, seed, same, rule)) {
                        steps = model.steps(); better = true; at = Math.min(at, steps.size()) - 1; break;
                    }
                }
        }
        model.replay(steps);
        AttemptOutcome last = play(spec, run, seed, true); // writes the evidence and runs the hooks of a failure
        if (last.failure == null || !rule.equals(model.broken())) return new IllegalStateException(rule
                + " broke in run " + run + " on seed " + seed + " and passed when the same steps ran again: "
                + "the game or the model is not "
                + "deterministic", first);
        return model.told(last.failure, test.definition.name(), run, options.runs, seed, before);
    }

    private boolean breaks(String spec, int run, long seed, List<ModelStep> steps, String rule) {
        left--;
        model.replay(steps);
        return play(spec, run, seed, false).failure != null && rule.equals(model.broken());
    }
}
