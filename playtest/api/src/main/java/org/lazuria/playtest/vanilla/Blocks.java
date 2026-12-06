package org.lazuria.playtest.vanilla;

import java.util.Locale;
import worldline.api.BlockState;
import org.lazuria.playtest.BlockType;

/**
 * Vanilla Beta 1.7.3 blocks. Hand-listed for now: only the blocks the furnace acceptance spec and
 * the docs need. The full list is generated from the census later.
 */
public enum Blocks implements BlockType {
    AIR(0), STONE(1), IRON_ORE(15), GLASS(20), CHEST(54), FURNACE(61), LIT_FURNACE(62);

    private final int legacyId;

    Blocks(int legacyId) { this.legacyId = legacyId; }

    @Override public String key() { return "b1.7.3:" + name().toLowerCase(Locale.ROOT); }
    @Override public int legacyId() { return legacyId; }
    @Override public String toString() { return key(); }

    /** The listed block with this id, or null. */
    public static Blocks byId(int legacyId) {
        for (Blocks value : values()) if (value.legacyId == legacyId) return value;
        return null;
    }

    /** The key of a listed block, such as {@code b1.7.3:stone}, or its ids when unlisted. */
    public static String keyOf(BlockState state) {
        Blocks known = state == null ? null : byId(state.legacyId());
        return known == null ? describe(state) : known.key();
    }

    /** A block state as {@code b1.7.3:lit_furnace [62:3]}, or {@code [62:3]} for an unlisted id. */
    public static String describe(BlockState state) {
        if (state == null) return "null";
        Blocks known = byId(state.legacyId());
        String ids = "[" + state.legacyId() + ":" + state.metadata() + "]";
        return known == null ? ids : known.key() + " " + ids;
    }
}
