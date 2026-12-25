package org.lazuria.playtest;

/** One damage value of an item type. */
final class ItemVariant implements ItemType {
    private final ItemType base;
    private final int damage;

    ItemVariant(ItemType base, int damage) {
        if (base == null) throw new NullPointerException("base");
        if (damage < 0 || damage > Short.MAX_VALUE) throw new IllegalArgumentException("damage must be 0..32767");
        this.base = base; this.damage = damage;
    }

    @Override public String key() { return base.key(); }
    @Override public int legacyId() { return base.legacyId(); }
    @Override public int damage() { return damage; }
    @Override public boolean variant() { return true; }
    @Override public ItemType damage(int value) { return new ItemVariant(base, value); }
    @Override public boolean equals(Object other) {
        return other instanceof ItemVariant && ((ItemVariant) other).base.equals(base)
                && ((ItemVariant) other).damage == damage;
    }
    @Override public int hashCode() { return 31 * base.hashCode() + damage; }
    @Override public String toString() { return key() + " [" + legacyId() + ":" + damage + "]"; }
}
