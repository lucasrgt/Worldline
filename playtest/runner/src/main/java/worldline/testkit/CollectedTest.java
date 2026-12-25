package worldline.testkit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.lazuria.playtest.SuiteDefinition;
import org.lazuria.playtest.TestBody;
import org.lazuria.playtest.TestCase;
import org.lazuria.playtest.TestDefinition;
import org.lazuria.playtest.TestHook;

/** Runner-private flattened test with inherited suite state. */
final class CollectedTest {
    final TestDefinition definition;
    /** The body of the definition, or one of its rotations and seeds. */
    final TestBody body;
    /** What a rotation or a seed adds to the name, or nothing. */
    final String variant;
    final String path;
    final List<SuiteDefinition> suites;
    final List<TestHook> beforeEach, afterEach, failed, finished;
    final boolean skipped, todo, only, concurrent;
    /** The tests with the same one, one after another, share a world; null for a test with its own. */
    Object batch;

    CollectedTest(TestDefinition definition, TestBody body, String variant, String path, List<SuiteDefinition> suites,
            List<TestHook> beforeEach, List<TestHook> afterEach, List<TestHook> failed,
            List<TestHook> finished, boolean skipped, boolean todo, boolean only,
            boolean concurrent) {
        this.definition = definition; this.body = body;
        this.variant = variant; this.path = path;
        this.suites = immutable(suites); this.beforeEach = immutable(beforeEach);
        this.afterEach = immutable(afterEach); this.failed = immutable(failed);
        this.finished = immutable(finished); this.skipped = skipped; this.todo = todo;
        this.only = only; this.concurrent = concurrent;
    }

    int retries() {
        int retries = definition.retries();
        for (SuiteDefinition suite : suites) retries = Math.max(retries, suite.retries());
        return retries;
    }

    boolean optional() {
        for (SuiteDefinition suite : suites) if (suite.optionalMode()) return true;
        return definition.optionalMode();
    }

    /** False for a test whose body and hooks never ask for a game. */
    boolean usesGame() {
        return !(body instanceof TestCase) || !((TestCase) body).plain()
                || !beforeEach.isEmpty() || !afterEach.isEmpty() || !failed.isEmpty() || !finished.isEmpty();
    }

    private static <T> List<T> immutable(List<T> value) {
        return Collections.unmodifiableList(new ArrayList<>(value));
    }
}
