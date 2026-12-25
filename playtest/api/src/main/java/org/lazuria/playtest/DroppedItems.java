package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import worldline.api.RemoteItemStack;

/** The item entities lying in the world; every read sees those of now. */
public final class DroppedItems {
    private final GameContext context;

    DroppedItems(GameContext context) { this.context = context; }

    public List<Stack> stacks() {
        context.flush();
        List<Stack> values = new ArrayList<>();
        for (RemoteItemStack stack : context.runtime().world().droppedItems()) values.add(Stack.from(stack));
        return Collections.unmodifiableList(values);
    }

    /** How many of {@code item} lie in the world, added up over every entity. */
    public int count(ItemType item) {
        int total = 0;
        for (Stack stack : stacks()) if (stack.is(item)) total += stack.count();
        return total;
    }

    @Override public String toString() { return stacks().isEmpty() ? "no dropped items" : stacks().toString(); }
}
