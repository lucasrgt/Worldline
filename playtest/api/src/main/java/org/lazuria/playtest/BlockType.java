package org.lazuria.playtest;

import worldline.api.BlockState;

/** A block a spec can place and compare; metadata -1 matches every variant. */
public interface BlockType {
    String key();
    int legacyId();
    default int metadata() { return -1; }

    /** The same block with one metadata value. */
    default BlockType meta(int value) { return new BlockVariant(this, value); }

    default boolean matches(BlockState state) {
        return state != null && state.legacyId() == legacyId()
                && (metadata() < 0 || state.metadata() == metadata());
    }

    /** The state {@code setBlock} writes: metadata 0 when no variant was chosen. */
    default BlockState state() { return new BlockState(legacyId(), Math.max(metadata(), 0)); }
}
