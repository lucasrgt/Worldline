package org.lazuria.playtest;

/** Assertions on the items lying in the world. */
public final class DroppedItemsExpectation {
    private final DroppedItems actual;

    DroppedItemsExpectation(DroppedItems actual) {
        if (actual == null) throw new NullPointerException("actual");
        this.actual = actual;
    }

    public DroppedItemsExpectation toContainItem(ItemType item) { return toContainItem(item, 1); }

    /** Passes when at least {@code count} of the item lie in the world. */
    public DroppedItemsExpectation toContainItem(ItemType item, int count) {
        if (item == null) throw new NullPointerException("item");
        if (actual.count(item) >= count) return this;
        throw new WorldlineAssertionError("dropped items do not contain " + item.key(),
                "at least " + count + " " + item.key(), actual.toString());
    }
}
