package org.lazuria.playtest;

/** Assertions on the player's inventory. */
public final class PlayerInventoryExpectation {
    private final PlayerInventory actual;

    PlayerInventoryExpectation(PlayerInventory actual) {
        if (actual == null) throw new NullPointerException("actual");
        this.actual = actual;
    }

    public PlayerInventoryExpectation contains(ItemType item) { return contains(item, 1); }

    /** Passes when the inventory holds at least {@code count} of the item over every slot. */
    public PlayerInventoryExpectation contains(ItemType item, int count) {
        if (item == null) throw new NullPointerException("item");
        int held = actual.count(item);
        if (held >= count) return this;
        throw new WorldlineAssertionError("inventory has too few " + item.key(),
                "at least " + count + " " + item.key(), held + " " + item.key() + " (" + actual + ")");
    }
}
