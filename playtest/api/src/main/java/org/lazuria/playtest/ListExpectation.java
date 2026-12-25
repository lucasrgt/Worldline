package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/** Assertions on the elements of a collection. */
public final class ListExpectation<E> extends Matchers<Collection<E>, ListExpectation<E>> {
    private final Collection<E> actual;

    ListExpectation(Collection<E> actual) { super(() -> actual, false); this.actual = actual; }

    @Override ListExpectation<E> self() { return this; }

    /** Turns each element into the value to compare. */
    public <R> ListExpectation<R> extracting(Function<? super E, ? extends R> value) {
        if (value == null) throw new NullPointerException("value");
        List<R> values = new ArrayList<>();
        for (E element : actual) values.add(value.apply(element));
        return new ListExpectation<>(values);
    }

    /** Passes when every element passes the test, and fails on an empty collection. */
    public ListExpectation<E> toAllMatch(Predicate<? super E> test) {
        if (test == null) throw new NullPointerException("test");
        return check(() -> allMatch(actual, test));
    }

    static <V> void allMatch(Collection<V> values, Predicate<? super V> test) {
        if (values.isEmpty()) throw new WorldlineAssertionError("there is no element to match", "elements", "none");
        int index = 0;
        for (V value : values) {
            index++;
            if (!test.test(value)) throw new WorldlineAssertionError("not every element matches",
                    "a match", "element " + index + " of " + values.size() + ": " + value);
        }
    }
}
