package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Collected test definition with Vitest-style explicit modifiers. */
public final class TestDefinition implements TestNode {
    private final String name;
    private final TestBody body;
    private final TestLocation location;
    private final List<String> tags = new ArrayList<>();
    private boolean skip, todo, only, concurrent, optional, frozen;
    private int retries, successes, attempts, actions;
    private long timeoutMillis = 5_000L;

    TestDefinition(String name, TestBody body, TestLocation location) {
        this.name = name; this.body = body; this.location = location;
    }
    @Override public String name() { return name; }
    public TestDefinition skip() { mutable(); skip = true; return this; }
    public TestDefinition todo() { mutable(); todo = true; return this; }
    public TestDefinition only() { mutable(); only = true; return this; }
    public TestDefinition concurrent() { mutable(); concurrent = true; return this; }
    public TestDefinition retry(int count) {
        mutable(); require(count >= 0 && count <= 10, "retry must be between 0 and 10");
        retries = count; return this;
    }
    /** Reports a failure of this test without failing the run. */
    public TestDefinition optional() { mutable(); optional = true; return this; }
    /** Passes when {@code count} of the {@link #attempts}, each on the next seed, pass. */
    public TestDefinition requiredSuccesses(int count) {
        mutable(); require(count >= 1, "requiredSuccesses must be at least 1");
        successes = count; return this;
    }
    /** How many seeds {@link #requiredSuccesses} tries at most. */
    public TestDefinition attempts(int count) {
        mutable(); require(count >= 1 && count <= 1000, "attempts must be between 1 and 1000");
        attempts = count; return this;
    }
    /** Marks a test that plays sequences of a model; {@link #actions(int)} changes how long they get. */
    TestDefinition stateful() { actions = 30; return this; }
    /** The most actions in one sequence of a {@code stateful} test: 30 unless set. */
    public TestDefinition actions(int count) {
        mutable(); require(count >= 1 && count <= 1000, "actions must be between 1 and 1000");
        require(actions > 0, "actions(n) is for a stateful test");
        actions = count; return this;
    }
    public TestDefinition timeout(long millis) {
        mutable(); require(millis >= 1 && millis <= 7_200_000L, "invalid timeout");
        timeoutMillis = millis; return this;
    }
    public TestDefinition tag(String value) {
        mutable(); require(value != null && value.matches("[A-Za-z0-9._-]{1,64}"), "invalid tag");
        if (!tags.contains(value)) tags.add(value); return this;
    }
    void freeze() {
        frozen = true;
        if (actions > 0 && (retries > 0 || successes > 0 || attempts > 0))
            throw refused("a stateful test runs on many seeds already, without retry or requiredSuccesses");
        if (successes == 0 && attempts == 0) return;
        if (successes == 0 || attempts == 0) throw refused("requiredSuccesses(k) and attempts(n) go together");
        if (successes > attempts)
            throw refused(successes + " successes are more than the " + attempts + " attempts");
        if (retries > 0) throw refused("requiredSuccesses can't be combined with retry");
    }
    private IllegalStateException refused(String message) { return new IllegalStateException(name + ": " + message); }
    public TestBody body() { return body; }
    public TestLocation location() { return location; }
    public List<String> tags() { return Collections.unmodifiableList(tags); }
    public boolean skipped() { return skip; }
    public boolean todoMode() { return todo; }
    public boolean onlyMode() { return only; }
    public boolean concurrentMode() { return concurrent; }
    public boolean optionalMode() { return optional; }
    /** How many attempts must pass, or 0 for a test that runs on one seed. */
    public int requiredSuccesses() { return successes; }
    public int attempts() { return attempts; }
    /** The most actions in one sequence, or 0 for a test that is not {@code stateful}. */
    public int actions() { return actions; }
    public int retries() { return retries; }
    public long timeoutMillis() { return timeoutMillis; }
    private void mutable() { if (frozen) throw new IllegalStateException("test plan is frozen"); }
    private static void require(boolean value, String message) {
        if (!value) throw new IllegalArgumentException(message);
    }
}
