package org.lazuria.playtest;

import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;

/** The checks for any Java value. */
public abstract class Matchers<T, S extends Matchers<T, S>> extends Checks<S> {
    private final CheckedValue<T> actual;

    Matchers(CheckedValue<T> actual, boolean live) {
        super(live);
        if (actual == null) throw new NullPointerException("actual");
        this.actual = actual;
    }

    final T value() {
        try { return actual.get(); }
        catch (RuntimeException failure) { throw failure; }
        catch (Exception failure) { throw new IllegalStateException("the value cannot be read: " + failure, failure); }
    }

    public final S toEqual(T expected) {
        return check(() -> require(Objects.deepEquals(value(), expected), "values are not equal", expected));
    }
    /** The same as {@link #toEqual}, under a shorter name. */
    public final S toBe(T expected) { return toEqual(expected); }

    /** Passes on a stack of this item, whatever its count. */
    public final S toBe(ItemType item) {
        if (item == null) throw new NullPointerException("item");
        return check(() -> require(value() instanceof Stack ? ((Stack) value()).is(item) : item.equals(value()),
                "not the item", item));
    }

    public final S notToEqual(T expected) {
        return checkNot(() -> require(!Objects.deepEquals(value(), expected), "values are equal", "not " + expected));
    }

    /** Passes when the number is at most {@code delta} away from {@code expected}. */
    public final S toBeCloseTo(double expected, double delta) {
        if (!(delta >= 0)) throw new IllegalArgumentException("delta must not be negative");
        return check(() -> {
            T found = value();
            double off = found instanceof Number ? Math.abs(((Number) found).doubleValue() - expected) : Double.NaN;
            if (!(off <= delta)) throw new WorldlineAssertionError("numbers are not close", expected + " \u00b1 "
                    + delta, found instanceof Number ? found + " (off by " + (float) off + ")" : found);
        });
    }

    public final S toBeTrue() {
        return check(() -> require(Boolean.TRUE.equals(value()), "value is not true", true));
    }
    public final S toBeFalse() {
        return check(() -> require(Boolean.FALSE.equals(value()), "value is not false", false));
    }
    public final S toBeNull() { return check(() -> require(value() == null, "value is not null", null)); }
    public final S notToBeNull() { return checkNot(() -> require(value() != null, "value is null", "non-null")); }

    /** Passes when a text holds this text, or a collection this element. */
    public final S toContain(Object part) {
        return check(() -> require(contains(value(), part), value() instanceof Collection
                ? "collection does not contain the element" : "string does not contain expected text", part));
    }
    public final S notToContain(Object part) {
        return checkNot(() -> require(holds(value()) && !contains(value(), part), value() instanceof Collection
                ? "collection contains the element" : "string contains forbidden text", "not containing " + part));
    }

    /** Passes when a collection or array holds these elements, in this order, and nothing else. */
    public final S toContainExactly(Object... elements) {
        if (elements == null) throw new NullPointerException("elements");
        return check(() -> {
            T found = value();
            Object[] values = found instanceof Collection ? ((Collection<?>) found).toArray()
                    : found instanceof Object[] ? (Object[]) found : null;
            if (values == null || !Arrays.deepEquals(values, elements)) throw new WorldlineAssertionError(
                    "not exactly these elements", Arrays.deepToString(elements),
                    values == null ? found : Arrays.deepToString(values));
        });
    }

    public final S toBeGreaterThan(long expected) {
        return check(() -> require(number() && whole() > expected, "number is not greater", "> " + expected));
    }
    public final S toBeGreaterThanOrEqual(long expected) {
        return check(() -> require(number() && whole() >= expected, "number is not greater or equal",
                ">= " + expected));
    }
    public final S toBeLessThan(long expected) {
        return check(() -> require(number() && whole() < expected, "number is not less", "< " + expected));
    }
    public final S toBeLessThanOrEqual(long expected) {
        return check(() -> require(number() && whole() <= expected, "number is not less or equal", "<= " + expected));
    }

    public final S toHaveSize(int expected) { return check(() -> size("value does not have expected size", expected)); }
    public final S toBeEmpty() { return check(() -> size("value is not empty", 0)); }

    public final S toStartWith(String prefix) {
        return check(() -> require(prefix != null && value() instanceof String
                && ((String) value()).startsWith(prefix), "string does not start with expected text", prefix));
    }
    public final S toEndWith(String suffix) {
        return check(() -> require(suffix != null && value() instanceof String
                && ((String) value()).endsWith(suffix), "string does not end with expected text", suffix));
    }

    public final S toBeInstanceOf(Class<?> type) {
        return check(() -> require(type != null && type.isInstance(value()),
                "value is not an instance of expected type", type));
    }

    /** Passes when a {@link Matcher} of your own does: {@code to(EnergyMatchers::storesEnergy, 500)}. */
    public final LiveExpectation<T> to(MatcherMethod.None<? super T> matcher) {
        String call = MatcherMethod.call(matcher);
        return live().check(() -> MatchResult.require(true, matcher.match(value()), call));
    }
    public final <A> LiveExpectation<T> to(MatcherMethod.One<? super T, A> matcher, A first) {
        String call = MatcherMethod.call(matcher, first);
        return live().check(() -> MatchResult.require(true, matcher.match(value(), first), call));
    }
    public final <A, B> LiveExpectation<T> to(MatcherMethod.Two<? super T, A, B> matcher, A first, B second) {
        String call = MatcherMethod.call(matcher, first, second);
        return live().check(() -> MatchResult.require(true, matcher.match(value(), first, second), call));
    }

    /** Passes when the matcher fails. */
    public final LiveExpectation<T> notTo(MatcherMethod.None<? super T> matcher) {
        String call = MatcherMethod.call(matcher);
        return live().checkNot(() -> MatchResult.require(false, matcher.match(value()), call));
    }
    public final <A> LiveExpectation<T> notTo(MatcherMethod.One<? super T, A> matcher, A first) {
        String call = MatcherMethod.call(matcher, first);
        return live().checkNot(() -> MatchResult.require(false, matcher.match(value(), first), call));
    }
    public final <A, B> LiveExpectation<T> notTo(MatcherMethod.Two<? super T, A, B> matcher, A first, B second) {
        String call = MatcherMethod.call(matcher, first, second);
        return live().checkNot(() -> MatchResult.require(false, matcher.match(value(), first, second), call));
    }

    /** A matcher asks its value again after a tick, so the checks can wait from here on. */
    LiveExpectation<T> live() { return new LiveExpectation<>(actual).like(this); }

    public final S toMatchSnapshot(String name) { return check(() -> SnapshotExpectation.match(name, value())); }

    private boolean number() { return value() instanceof Number; }
    private long whole() { return ((Number) value()).longValue(); }

    private static boolean holds(Object value) { return value instanceof String || value instanceof Collection; }
    private static boolean contains(Object value, Object part) {
        return value instanceof Collection ? ((Collection<?>) value).contains(part)
                : value instanceof String && part instanceof String && ((String) value).contains((String) part);
    }

    private void size(String message, int expected) {
        Object found = value();
        Integer size = found instanceof Collection ? (Integer) ((Collection<?>) found).size()
                : found instanceof Map ? (Integer) ((Map<?, ?>) found).size()
                : found instanceof Object[] ? (Integer) ((Object[]) found).length
                : found instanceof String ? (Integer) ((String) found).length()
                : found instanceof DroppedItems ? (Integer) ((DroppedItems) found).stacks().size() : null;
        if (size == null || size != expected) throw new WorldlineAssertionError(message, expected, size);
    }

    private void require(boolean passed, String message, Object expected) {
        if (!passed) throw new WorldlineAssertionError(message, expected, value());
    }
}
