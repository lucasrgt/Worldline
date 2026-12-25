package worldline.testkit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.lazuria.playtest.SuiteDefinition;
import org.lazuria.playtest.TestBody;
import org.lazuria.playtest.TestCase;
import org.lazuria.playtest.TestDefinition;
import org.lazuria.playtest.TestHook;
import org.lazuria.playtest.TestNode;
import org.lazuria.playtest.TestPlan;

/** Deterministically flattens a collected plan while preserving declaration order. */
final class PlanIndex {
    private final List<CollectedTest> tests = new ArrayList<>();
    private final RunnerOptions options;

    private PlanIndex(RunnerOptions options) { this.options = options; }

    static List<CollectedTest> collect(TestPlan plan, RunnerOptions options) {
        PlanIndex index = new PlanIndex(options);
        index.visit(plan.root(), new ArrayList<SuiteDefinition>(), new ArrayList<TestHook>(),
                new ArrayList<TestHook>(), new ArrayList<TestHook>(), new ArrayList<TestHook>(),
                false, false, false, false, "");
        return index.tests;
    }

    private void visit(SuiteDefinition suite, List<SuiteDefinition> parents,
            List<TestHook> before, List<TestHook> after, List<TestHook> failed,
            List<TestHook> finished, boolean skip, boolean todo, boolean only,
            boolean concurrent, String prefix) {
        List<SuiteDefinition> suites = plus(parents, suite);
        List<TestHook> nextBefore = join(before, suite.beforeEachHooks(), false);
        List<TestHook> nextAfter = join(after, suite.afterEachHooks(), true);
        List<TestHook> nextFailed = join(failed, suite.failedHooks(), true);
        List<TestHook> nextFinished = join(finished, suite.finishedHooks(), true);
        String nextPrefix = "root".equals(suite.name()) ? prefix : append(prefix, suite.name());
        boolean nextSkip = skip || suite.skipped(), nextTodo = todo || suite.todoMode();
        boolean nextOnly = only || suite.onlyMode(), nextConcurrent = concurrent || suite.concurrentMode();
        for (TestNode child : suite.children()) {
            if (child instanceof SuiteDefinition) {
                int first = tests.size();
                visit((SuiteDefinition) child, suites, nextBefore, nextAfter, nextFailed,
                        nextFinished, nextSkip, nextTodo, nextOnly, nextConcurrent, nextPrefix);
                if (((SuiteDefinition) child).batchMode()) batch(tests.subList(first, tests.size()));
            } else {
                TestDefinition test = (TestDefinition) child;
                for (Map.Entry<String, TestBody> variant : variants(test.body()).entrySet())
                    tests.add(new CollectedTest(test, variant.getValue(), variant.getKey(),
                            append(nextPrefix, test.name()) + variant.getKey(), suites,
                            nextBefore, nextAfter, nextFailed, nextFinished,
                            nextSkip || test.skipped(), nextTodo || test.todoMode(),
                            nextOnly || test.onlyMode(), nextConcurrent || test.concurrentMode()));
            }
        }
    }

    /** A batch that runs in several rotations is several batches, each with all of its tests in order. */
    private static void batch(List<CollectedTest> tests) {
        Map<String, List<CollectedTest>> worlds = new LinkedHashMap<>();
        for (CollectedTest test : tests)
            worlds.computeIfAbsent(test.variant, name -> new ArrayList<>()).add(test);
        List<CollectedTest> ordered = new ArrayList<>();
        for (List<CollectedTest> world : worlds.values()) {
            for (CollectedTest test : world) test.batch = world;
            ordered.addAll(world);
        }
        for (int index = 0; index < ordered.size(); index++) tests.set(index, ordered.get(index));
    }

    private Map<String, TestBody> variants(TestBody body) {
        return body instanceof TestCase
                ? new LinkedHashMap<>(((TestCase) body).variants(options.verify, options.seed))
                : Collections.singletonMap("", body);
    }

    private static String append(String prefix, String name) {
        return prefix.isEmpty() ? name : prefix + " > " + name;
    }
    private static <T> List<T> plus(List<T> values, T value) {
        List<T> result = new ArrayList<>(values); result.add(value); return result;
    }
    private static <T> List<T> join(List<T> left, List<T> right, boolean reverseRight) {
        List<T> result = new ArrayList<>();
        if (reverseRight) for (int index = right.size() - 1; index >= 0; index--) result.add(right.get(index));
        result.addAll(left);
        if (!reverseRight) result.addAll(right);
        return result;
    }
}
