package org.lazuria.playtest.vanilla;

import worldline.api.BlockState;
import org.lazuria.playtest.ContainerSlot;

/** The slots of a furnace, lit or idle. */
public enum Furnace implements ContainerSlot {
    INPUT(0), FUEL(1), OUTPUT(2);

    private final int index;

    Furnace(int index) { this.index = index; }

    @Override public int index() { return index; }
    @Override public String container() { return Blocks.FURNACE.key(); }
    @Override public boolean belongsTo(BlockState block) {
        return Blocks.FURNACE.matches(block) || Blocks.LIT_FURNACE.matches(block);
    }
    @Override public String toString() { return "Furnace." + name(); }
}
