package org.lazuria.playtest;

/** An item a spec can put into a container, give or compare. */
public interface ItemType {
    String key();
    int legacyId();
    default int damage() { return 0; }

    /** True when {@link #damage(int)} chose one variant; otherwise every variant and wear counts as this item. */
    default boolean variant() { return false; }

    /** The same item with a damage value: the wear of a tool, or the colour of wool and dye. */
    default ItemType damage(int value) { return new ItemVariant(this, value); }
}
