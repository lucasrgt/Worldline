package org.lazuria.playtest;

import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Items;
import worldline.api.RemoteItemStack;

/** An item stack read from a container slot. */
public final class Stack {
    private final int legacyId, count, damage;

    private Stack(int legacyId, int count, int damage) {
        this.legacyId = legacyId; this.count = count; this.damage = damage;
    }

    public static Stack of(ItemType item, int count) {
        if (item == null) throw new NullPointerException("item");
        return from(new RemoteItemStack(item.legacyId(), count, item.damage()));
    }

    static Stack from(RemoteItemStack stack) {
        return stack == null ? null : new Stack(stack.legacyId(), stack.count(), stack.damage());
    }

    public int legacyId() { return legacyId; }
    public int count() { return count; }
    public int damage() { return damage; }
    public boolean is(ItemType item) {
        return item != null && item.legacyId() == legacyId && item.damage() == damage;
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof Stack)) return false;
        Stack value = (Stack) other;
        return legacyId == value.legacyId && count == value.count && damage == value.damage;
    }
    @Override public int hashCode() { return (31 * legacyId + count) * 31 + damage; }
    @Override public String toString() {
        ItemType known = legacyId < 256 ? Blocks.byId(legacyId) : Items.byId(legacyId);
        String ids = "[" + legacyId + ":" + damage + "]";
        return count + " " + (known == null ? ids : damage == 0 ? known.key() : known.key() + " " + ids);
    }
}
