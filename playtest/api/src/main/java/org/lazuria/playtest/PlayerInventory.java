package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.List;
import worldline.api.GamePlayer;
import worldline.api.ItemCensus;

/** The player's inventory, armor and cursor; every read sees them as they are now. */
public final class PlayerInventory {
    private final GameContext context;

    PlayerInventory(GameContext context) { this.context = context; }

    /** How many of the item the player holds, added up over every slot; without a damage value, every variant. */
    public int count(ItemType item) {
        if (item == null) throw new NullPointerException("item");
        context.flush();
        if (!item.variant()) return player().items().count(item.legacyId());
        int total = 0;
        for (int slot = 0; slot < player().slots().size(); slot++) {
            Stack stack = get(slot);
            if (stack != null && stack.is(item)) total += stack.count();
        }
        return total;
    }

    /** The stack in a slot, or null: 0 to 8 are the hotbar, 9 to 35 the rows above it, 36 to 39 the armor. */
    public Stack get(int slot) {
        context.flush();
        int size = player().slots().size();
        if (slot < 0 || slot >= size) throw new IllegalArgumentException("the inventory has slots 0 to " + (size - 1));
        return Stack.from(player().slots().get(slot));
    }

    /** Puts a stack into a slot, in place of what it held. */
    public PlayerInventory put(int slot, ItemType item, int count) {
        if (item == null) throw new NullPointerException("item");
        context.flush();
        player().setSlot(slot, new worldline.api.RemoteItemStack(item.legacyId(), count, item.damage()));
        return this;
    }

    /** The slots that hold the item, such as {@code slot 0: 3}. */
    String where(ItemType item) {
        List<String> found = new ArrayList<>();
        for (int slot = 0; slot < player().slots().size(); slot++) {
            Stack stack = Stack.from(player().slots().get(slot));
            if (stack != null && stack.is(item)) found.add("slot " + slot + ": " + stack.count());
        }
        return found.isEmpty() ? "" : " (" + String.join(", ", found) + ")";
    }

    private GamePlayer player() { return context.runtime().player(); }

    @Override public String toString() {
        ItemCensus items = player().items();
        if (items.total() == 0) return "empty inventory";
        List<String> names = new ArrayList<>();
        for (worldline.api.RemoteItemStack stack : player().slots())
            if (stack != null) names.add(Stack.from(stack).toString());
        return names.isEmpty() ? items.toString() : String.join(", ", names);
    }
}
