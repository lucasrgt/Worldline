package org.lazuria.playtest;

/** Assertions on the player's inventory. */
public final class PlayerInventoryExpectation extends LiveChecks<PlayerInventoryExpectation> {
    private final PlayerInventory actual;

    PlayerInventoryExpectation(PlayerInventory actual) {
        if (actual == null) throw new NullPointerException("actual");
        this.actual = actual;
    }

    @Override PlayerInventoryExpectation self() { return this; }
    @Override String subject() { return "inventory"; }

    public PlayerInventoryExpectation contains(ItemType item) { return contains(item, 1); }

    /** Passes when the inventory holds at least {@code count} of the item over every slot. */
    public PlayerInventoryExpectation contains(ItemType item, int count) {
        if (item == null) throw new NullPointerException("item");
        return check(() -> {
            int held = actual.count(item);
            if (held < count) throw new WorldlineAssertionError("inventory has too few " + item.key(),
                    "at least " + count, held + (held == 0 ? " (" + actual + ")" : actual.where(item)));
        });
    }

    public PlayerInventoryExpectation doesNotContain(ItemType item) {
        if (item == null) throw new NullPointerException("item");
        return checkNot(() -> {
            int held = actual.count(item);
            if (held > 0) throw new WorldlineAssertionError("inventory has " + item.key(), "none",
                    held + actual.where(item));
        });
    }

    public PlayerInventoryExpectation isEmpty() {
        return check(() -> {
            String items = actual.toString();
            if (!items.equals("empty inventory"))
                throw new WorldlineAssertionError("the inventory is not empty", "no items", items);
        });
    }
}
