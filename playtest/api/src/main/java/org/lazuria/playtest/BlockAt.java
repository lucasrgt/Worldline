package org.lazuria.playtest;

import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.BlockState;

/** The block at one position of this test's world; every read sees the current block. */
public final class BlockAt implements Place {
    private final GameContext context;
    private final Pos pos;

    BlockAt(GameContext context, Pos pos) {
        if (context == null || pos == null) throw new NullPointerException("block");
        this.context = context; this.pos = pos;
    }

    @Override public Pos pos() { return pos; }

    /** The block here now. */
    public BlockState state() {
        context.observe(pos);
        return context.runtime().world().block(pos);
    }

    /** Whether the block here now is of this type; {@code expect(block).toBe(type)} checks it in a test. */
    public boolean is(BlockType type) {
        if (type == null) throw new NullPointerException("type");
        context.flush(); return type.matches(state());
    }

    public BlockAt set(BlockType type) {
        if (type == null) throw new NullPointerException("type");
        context.flush();
        if (!context.runtime().world().setBlock(pos, type.state()) // which also says no when nothing changes
                && !type.state().equals(context.runtime().world().block(pos)))
            throw new IllegalStateException("runtime rejected block write at " + pos);
        context.observe(pos);
        return this;
    }

    public BlockAt set(BlockState state) { return set(StateBlock.of(state)); }

    /** Breaks this block with an empty hand, as the player would; drops spawn as in the game. */
    public BlockAt breakByHand() { return breakWith(0); }

    /** Breaks this block holding {@code tool}, as the player would; drops spawn as in the game. */
    public BlockAt breakWith(ItemType tool) {
        if (tool == null) throw new NullPointerException("tool");
        return breakWith(tool.legacyId());
    }

    private BlockAt breakWith(int toolItemId) {
        context.flush();
        if (!context.runtime().world().breakBlock(pos, toolItemId))
            throw new IllegalStateException("no block to break at " + pos);
        context.observe(pos);
        return this;
    }

    /** The container block entity here; fails when the block has none. */
    public Container container() { context.flush(); return new Container(context.runtime().world(), pos); }

    /** The block entity here, which may be absent. */
    public TileEntityAt tileEntity() { context.flush(); return new TileEntityAt(context.runtime().world(), pos); }

    /** A tank of the machine here, as its machine map names it. */
    public Tank tank(String name) { return new Tank(this, name, false); }
    public Tank gas(String name) { return new Tank(this, name, true); }
    public EnergyPort energy() { return new EnergyPort(this); }

    public BlockAt offset(int dx, int dy, int dz) {
        return context.block(pos.x() + dx, pos.y() + dy, pos.z() + dz);
    }
    public BlockAt above() { return offset(0, 1, 0); }
    public BlockAt above(int blocks) { return offset(0, blocks, 0); }
    public BlockAt below() { return offset(0, -1, 0); }
    public BlockAt north() { return offset(0, 0, -1); }
    public BlockAt south() { return offset(0, 0, 1); }
    public BlockAt east() { return offset(1, 0, 0); }
    public BlockAt west() { return offset(-1, 0, 0); }

    GameContext context() { return context; }

    @Override public String toString() { return "block at " + context.name(pos) + ": " + Blocks.describe(state()); }
}
