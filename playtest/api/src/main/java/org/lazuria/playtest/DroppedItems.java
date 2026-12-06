package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import worldline.api.RemoteItemStack;

/** The item entities lying in the world when they were read. */
public final class DroppedItems {
    private final List<Stack> stacks;

    DroppedItems(List<RemoteItemStack> stacks) {
        List<Stack> values = new ArrayList<>();
        for (RemoteItemStack stack : stacks) values.add(Stack.from(stack));
        this.stacks = Collections.unmodifiableList(values);
    }

    public List<Stack> stacks() { return stacks; }

    /** How many of {@code item} lie in the world, added up over every entity. */
    public int count(ItemType item) {
        int total = 0;
        for (Stack stack : stacks) if (stack.is(item)) total += stack.count();
        return total;
    }

    @Override public String toString() { return stacks.isEmpty() ? "no dropped items" : stacks.toString(); }
}
