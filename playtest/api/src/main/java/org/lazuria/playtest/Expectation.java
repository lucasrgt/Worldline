package org.lazuria.playtest;

/** Assertions on a value that was read once, before the first check. */
public final class Expectation<T> extends Matchers<T, Expectation<T>> {
    Expectation(T actual) { super(() -> actual, false); }

    @Override Expectation<T> self() { return this; }
}
