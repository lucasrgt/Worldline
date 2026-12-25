package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Collected suite and its ordered hooks and children. */
public final class SuiteDefinition implements TestNode {
    private final String name;
    private final List<TestNode> children = new ArrayList<>();
    private final List<Runnable> beforeAll = new ArrayList<>(), afterAll = new ArrayList<>();
    private final List<TestHook> beforeEach = new ArrayList<>(), afterEach = new ArrayList<>();
    private final List<TestHook> failed = new ArrayList<>(), finished = new ArrayList<>();
    private boolean skip, todo, only, concurrent, optional, batch, frozen;
    private int retries;

    SuiteDefinition(String name) { this.name = name; }
    @Override public String name() { return name; }
    public SuiteDefinition skip() { mutable(); skip = true; return this; }
    public SuiteDefinition todo() { mutable(); todo = true; return this; }
    public SuiteDefinition only() { mutable(); only = true; return this; }
    public SuiteDefinition concurrent() { mutable(); concurrent = true; return this; }
    /** Reports the failures of these tests without failing the run. */
    public SuiteDefinition optional() { mutable(); optional = true; return this; }
    /** Runs a failed test of this group again, up to {@code count} times; a batch runs again as a whole. */
    public SuiteDefinition retry(int count) {
        mutable();
        if (count < 0 || count > 10) throw new IllegalArgumentException("retry must be between 0 and 10");
        retries = count; return this;
    }
    SuiteDefinition batch() { mutable(); batch = true; return this; }
    void add(TestNode node) { mutable(); children.add(node); }
    void beforeAll(Runnable value) { mutable(); beforeAll.add(value); }
    void afterAll(Runnable value) { mutable(); afterAll.add(value); }
    void beforeEach(TestHook value) { mutable(); beforeEach.add(value); }
    void afterEach(TestHook value) { mutable(); afterEach.add(value); }
    void onFailed(TestHook value) { mutable(); failed.add(value); }
    void onFinished(TestHook value) { mutable(); finished.add(value); }
    void freeze() {
        frozen = true;
        for (TestNode child : children) {
            if (child instanceof SuiteDefinition) ((SuiteDefinition) child).freeze();
            else ((TestDefinition) child).freeze();
        }
        if (batch) for (TestNode child : children) whole(child);
    }
    /** One test of a batch needs the world the tests before it left, so it cannot be picked out. */
    private void whole(TestNode node) {
        boolean picked;
        if (node instanceof SuiteDefinition) {
            SuiteDefinition suite = (SuiteDefinition) node;
            picked = suite.skip || suite.only || suite.retries > 0;
            for (TestNode child : suite.children) whole(child);
        } else {
            TestDefinition test = (TestDefinition) node;
            picked = test.skipped() || test.onlyMode() || test.retries() > 0;
            if (test.actions() > 0) throw new IllegalStateException(test.name()
                    + ": a stateful test needs a new world per run, so it can't be in the batch \"" + name + '"');
            if (test.attempts() > 0) throw new IllegalStateException(test.name()
                    + ": requiredSuccesses needs a new world per attempt, so it can't be in the batch \"" + name + '"');
        }
        if (picked) throw new IllegalStateException("only, skip and retry apply to the whole batch \"" + name
                + "\", not to " + node.name());
    }
    public List<TestNode> children() { return Collections.unmodifiableList(children); }
    public List<Runnable> beforeAllHooks() { return Collections.unmodifiableList(beforeAll); }
    public List<Runnable> afterAllHooks() { return Collections.unmodifiableList(afterAll); }
    public List<TestHook> beforeEachHooks() { return Collections.unmodifiableList(beforeEach); }
    public List<TestHook> afterEachHooks() { return Collections.unmodifiableList(afterEach); }
    public List<TestHook> failedHooks() { return Collections.unmodifiableList(failed); }
    public List<TestHook> finishedHooks() { return Collections.unmodifiableList(finished); }
    public boolean skipped() { return skip; }
    public boolean todoMode() { return todo; }
    public boolean onlyMode() { return only; }
    public boolean concurrentMode() { return concurrent; }
    public boolean optionalMode() { return optional; }
    public int retries() { return retries; }
    /** True when the tests of this group share one world. */
    public boolean batchMode() { return batch; }
    private void mutable() { if (frozen) throw new IllegalStateException("test plan is frozen"); }
}
