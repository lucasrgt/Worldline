package org.lazuria.playtest.vanilla;

import org.lazuria.playtest.ContainerSlot;
import worldline.api.BlockState;

/** The slots of a chest, from 0 to 26. */
public final class Chest implements ContainerSlot {
    private static final int SIZE = 27;
    private final int index;

    private Chest(int index) { this.index = index; }

    public static ContainerSlot slot(int index) {
        if (index < 0 || index >= SIZE)
            throw new IllegalArgumentException("a chest has slots 0 to " + (SIZE - 1) + ", not " + index);
        return new Chest(index);
    }

    @Override public int index() { return index; }
    @Override public String container() { return Blocks.CHEST.key(); }
    @Override public boolean belongsTo(BlockState block) { return Blocks.CHEST.matches(block); }
    @Override public String toString() { return "Chest.slot(" + index + ")"; }
}
