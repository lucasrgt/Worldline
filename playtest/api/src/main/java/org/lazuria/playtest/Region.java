package org.lazuria.playtest;

import worldline.api.BlockState;

/** The box of blocks between two corners, both included; every read sees the current blocks. */
public final class Region {
    private static final long LARGEST = 1_000_000;
    private final GameContext context;
    private final Pos from, to;

    Region(GameContext context, Pos one, Pos other) {
        this.context = context;
        from = new Pos(Math.min(one.x(), other.x()), Math.min(one.y(), other.y()), Math.min(one.z(), other.z()));
        to = new Pos(Math.max(one.x(), other.x()), Math.max(one.y(), other.y()), Math.max(one.z(), other.z()));
        if (size() > LARGEST) throw new IllegalArgumentException(this + " has more than " + LARGEST + " blocks");
    }

    public Pos from() { return from; }
    public Pos to() { return to; }

    public long size() {
        return (to.x() - from.x() + 1L) * (to.y() - from.y() + 1L) * (to.z() - from.z() + 1L);
    }

    /** How many blocks of the box are of this kind. */
    public int count(BlockType type) {
        if (type == null) throw new NullPointerException("type");
        context.flush();
        int[] total = new int[1];
        each((pos, block) -> { if (type.matches(block)) total[0]++; });
        return total[0];
    }

    /** Sets every block of the box. */
    public Region fill(BlockType type) {
        if (type == null) throw new NullPointerException("type");
        context.flush();
        each((pos, block) -> context.runtime().world().setBlock(pos, type.state()));
        return this;
    }

    interface Visitor { void visit(Pos pos, BlockState block); }

    /** From the lowest layer up, row by row. */
    void each(Visitor visitor) {
        for (int y = from.y(); y <= to.y(); y++) for (int z = from.z(); z <= to.z(); z++)
            for (int x = from.x(); x <= to.x(); x++) {
                Pos pos = new Pos(x, y, z);
                visitor.visit(pos, context.runtime().world().block(pos));
            }
    }

    @Override public String toString() { return "region " + from + " to " + to; }
}
