package org.lazuria.playtest.vanilla;

import org.lazuria.playtest.ContainerSlot;
import worldline.api.BlockState;

/** The slots of a dispenser, from 0 to 8. */
public final class Dispenser implements ContainerSlot {
    private static final int SIZE = 9;
    private final int index;

    private Dispenser(int index) { this.index = index; }

    public static ContainerSlot slot(int index) {
        if (index < 0 || index >= SIZE)
            throw new IllegalArgumentException("a dispenser has slots 0 to " + (SIZE - 1) + ", not " + index);
        return new Dispenser(index);
    }

    @Override public int index() { return index; }
    @Override public String container() { return Blocks.DISPENSER.key(); }
    @Override public boolean belongsTo(BlockState block) { return Blocks.DISPENSER.matches(block); }
    @Override public String toString() { return "Dispenser.slot(" + index + ")"; }
}
