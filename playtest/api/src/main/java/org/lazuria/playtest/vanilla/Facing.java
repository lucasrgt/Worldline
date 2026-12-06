package org.lazuria.playtest.vanilla;

import org.lazuria.playtest.BlockType;

/** The direction a block faces, mapped to each block's Beta metadata. */
public enum Facing {
    NORTH(2), SOUTH(3), WEST(4), EAST(5), UP(-1), DOWN(-1);

    private final int horizontal;

    Facing(int horizontal) { this.horizontal = horizontal; }

    /** The metadata that makes {@code block} face this way; fails for a block without that facing. */
    public int metadataFor(BlockType block) {
        if (block == null) throw new NullPointerException("block");
        boolean furnace = block.legacyId() == Blocks.FURNACE.legacyId()
                || block.legacyId() == Blocks.LIT_FURNACE.legacyId();
        if (!furnace || horizontal < 0)
            throw new IllegalArgumentException(block.key() + " has no facing " + name());
        return horizontal;
    }
}
