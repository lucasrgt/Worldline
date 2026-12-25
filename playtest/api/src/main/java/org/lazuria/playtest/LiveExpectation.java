package org.lazuria.playtest;

/** Assertions on {@code expect(() -> value)}, which reads the value again after every tick it waits. */
public final class LiveExpectation<T> extends Matchers<T, LiveExpectation<T>> {
    LiveExpectation(CheckedValue<T> value) { super(value, true); }

    @Override LiveExpectation<T> self() { return this; }
    @Override LiveExpectation<T> live() { return this; }

    /** Ticks until the checks pass, at most {@code ticks} times; they run before the first tick too. */
    public LiveExpectation<T> within(int ticks) { return waitWithin(ticks); }

    /** Checks now and after each of {@code ticks} ticks, and fails at the first tick that breaks a check. */
    public LiveExpectation<T> throughout(int ticks) { return waitThroughout(ticks); }

    /** Checks at once, also where auto-tick would wait. */
    public LiveExpectation<T> now() { return passNow(); }

    /** The value before and after an action: {@code toChange().from(1).to(2).when(() -> ...)}. */
    public Change<T> toChange() {
        return new Change<>(this::value, java.util.Objects::deepEquals, SemanticSelectors::describe);
    }

    public void toChange(TestContext.CheckedStep action) throws Exception { toChange().when(action); }

    /** The same as {@code toChange().from(before).to(after).when(action)}. */
    public void toChangeFromTo(T before, T after, TestContext.CheckedStep action) throws Exception {
        toChange().from(before).to(after).when(action);
    }
}
