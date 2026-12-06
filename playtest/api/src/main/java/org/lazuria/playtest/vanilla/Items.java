package org.lazuria.playtest.vanilla;

import java.util.Locale;
import org.lazuria.playtest.ItemType;

/**
 * Vanilla Beta 1.7.3 items. Hand-listed for now: only the items the furnace acceptance spec
 * needs. The full list is generated from the census later.
 */
public enum Items implements ItemType {
    IRON_ORE(15), IRON_PICKAXE(257), COAL(263), IRON_INGOT(265), STICK(280);

    private final int legacyId;

    Items(int legacyId) { this.legacyId = legacyId; }

    @Override public String key() { return "b1.7.3:" + name().toLowerCase(Locale.ROOT); }
    @Override public int legacyId() { return legacyId; }
    @Override public String toString() { return key(); }

    /** The listed item with this id and damage 0, or null. */
    public static Items byId(int legacyId) {
        for (Items value : values()) if (value.legacyId == legacyId) return value;
        return null;
    }
}
