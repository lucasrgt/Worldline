package org.lazuria.playtest;

import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.BlockState;

/** One exact block state as a block type, named by the key it was selected with. */
final class StateBlock implements BlockType {
    private final BlockState state;
    private final String key;

    private StateBlock(BlockState state, String key) { this.state = state; this.key = key; }

    static BlockType of(BlockState state) {
        if (state == null) throw new NullPointerException("state");
        String key = TestMappingAccess.key(state);
        return new StateBlock(state, key == null ? Blocks.keyOf(state) : key);
    }

    @Override public String key() { return key; }
    @Override public int legacyId() { return state.legacyId(); }
    @Override public int metadata() { return state.metadata(); }
    @Override public String toString() { return key + " [" + state.legacyId() + ":" + state.metadata() + "]"; }
}
