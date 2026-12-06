package org.lazuria.playtest;

import worldline.api.ItemCensus;

/** The player's main inventory, armor and cursor, as item totals read at one moment. */
public final class PlayerInventory {
    private final ItemCensus items;

    PlayerInventory(ItemCensus items) {
        if (items == null) throw new NullPointerException("items");
        this.items = items;
    }

    /** How many of the item the player holds, added up over every slot. */
    public int count(ItemType item) {
        if (item == null) throw new NullPointerException("item");
        return items.count(item.legacyId());
    }

    @Override public String toString() { return items.total() == 0 ? "empty inventory" : items.toString(); }
}
