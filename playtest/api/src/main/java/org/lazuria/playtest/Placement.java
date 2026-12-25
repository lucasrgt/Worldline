package org.lazuria.playtest;

import org.lazuria.playtest.vanilla.Facing;

/** A block about to be placed; nothing is in the world before {@link #at(Pos)}. */
public final class Placement {
    private final GameContext context;
    private final BlockType type;
    private Integer metadata;

    Placement(GameContext context, BlockType type) {
        if (context == null || type == null) throw new NullPointerException("placement");
        this.context = context; this.type = type;
    }

    public Placement facing(Facing facing) {
        if (facing == null) throw new NullPointerException("facing");
        return meta(facing.metadataFor(type));
    }

    public Placement meta(int value) {
        if (value < 0 || value > 15) throw new IllegalArgumentException("metadata must be 0..15");
        if (metadata != null) throw new IllegalStateException("facing or meta is already set");
        metadata = value;
        return this;
    }

    public BlockAt at(int x, int y, int z) { return at(new Pos(x, y, z)); }

    /** Places the block, then writes the chosen metadata over what the block chose on placement. */
    public BlockAt at(Place place) {
        Pos pos = place.pos();
        BlockAt block = context.block(pos);
        block.set(metadata == null ? type : type.meta(metadata));
        if (metadata != null && block.state().metadata() != metadata
                && !context.runtime().world().setMetadata(pos, metadata))
            throw new IllegalStateException("runtime rejected metadata write at " + pos);
        return block;
    }
}
