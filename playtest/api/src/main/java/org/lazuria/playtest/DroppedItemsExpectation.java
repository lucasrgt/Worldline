package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/** Assertions on the items lying in the world. */
public final class DroppedItemsExpectation extends LiveChecks<DroppedItemsExpectation> {
    private final DroppedItems actual;

    DroppedItemsExpectation(DroppedItems actual) {
        if (actual == null) throw new NullPointerException("actual");
        this.actual = actual;
    }

    @Override DroppedItemsExpectation self() { return this; }
    @Override String subject() { return "dropped items"; }

    public DroppedItemsExpectation toContainItem(ItemType item) { return toContainItem(item, 1); }

    /** Passes when at least {@code count} of the item lie in the world. */
    public DroppedItemsExpectation toContainItem(ItemType item, int count) {
        if (item == null) throw new NullPointerException("item");
        return check(() -> {
            if (actual.count(item) < count) throw new WorldlineAssertionError("dropped items do not contain "
                    + item.key(), "at least " + count + " " + item.key(), actual.toString());
        });
    }

    /** Passes when these single items lie in the world, in the order they dropped, and nothing else. */
    public DroppedItemsExpectation toContainExactly(ItemType... items) {
        if (items == null) throw new NullPointerException("items");
        return check(() -> {
            List<Stack> singles = new ArrayList<>();
            for (Stack stack : actual.stacks()) for (int n = 0; n < stack.count(); n++) singles.add(stack);
            boolean same = singles.size() == items.length;
            for (int index = 0; same && index < items.length; index++) same = singles.get(index).is(items[index]);
            if (!same) throw new WorldlineAssertionError("dropped items are not exactly these",
                    Arrays.toString(items), actual.toString());
        });
    }

    public DroppedItemsExpectation toBeEmpty() {
        return check(() -> {
            if (!actual.stacks().isEmpty())
                throw new WorldlineAssertionError("items lie in the world", "no dropped items", actual.toString());
        });
    }

    /** Passes when every stack passes the test, and fails when none lies there. */
    public DroppedItemsExpectation toAllMatch(Predicate<Stack> test) {
        if (test == null) throw new NullPointerException("test");
        return check(() -> ListExpectation.allMatch(actual.stacks(), test));
    }

    /** Turns each stack that lies there now into the value to compare. */
    public <R> ListExpectation<R> extracting(Function<? super Stack, ? extends R> value) {
        return new ListExpectation<>(actual.stacks()).extracting(value);
    }
}
