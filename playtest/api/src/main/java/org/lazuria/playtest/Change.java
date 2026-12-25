package org.lazuria.playtest;

import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Supplier;

/** A value read before and after one action. */
public final class Change<E> {
    private final Supplier<Object> read;
    private final BiPredicate<E, Object> same;
    private final Function<Object, String> text;
    private E before, after;
    private boolean from, to;

    Change(Supplier<Object> read, BiPredicate<E, Object> same, Function<Object, String> text) {
        this.read = read; this.same = same; this.text = text;
    }

    /** What the value is before the action. */
    public Change<E> from(E value) { before = value; from = true; return this; }

    /** What the value is right after the action. */
    public Change<E> to(E value) { after = value; to = true; return this; }

    /** Runs the action once, without ticking the game, and checks the value on both sides of it. */
    public void when(TestContext.CheckedStep action) throws Exception {
        if (action == null) throw new NullPointerException("action");
        Object first = read.get();
        if (from && !same.test(before, first)) throw wrong("the value was not as expected before the action",
                before, first);
        action.run();
        GameContext context = GameContext.active();
        if (context != null) context.flush();
        Object second = read.get();
        if (java.util.Objects.deepEquals(first, second))
            throw wrong("value did not change", to ? after : "different from " + text.apply(first), second);
        if (to && !same.test(after, second)) throw wrong("value changed to something else", after, second);
    }

    private WorldlineAssertionError wrong(String message, Object expected, Object received) {
        WorldlineAssertionError failure =
                new WorldlineAssertionError(message, String.valueOf(expected), text.apply(received));
        failure.setStackTrace(GameContext.origin());
        return failure;
    }
}
