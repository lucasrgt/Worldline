package org.lazuria.playtest;

import worldline.api.BlockPosition;

/** Short spec-facing name for a block position; prints as {@code (x, y, z)}. */
public final class Pos extends BlockPosition implements Place {
    public Pos(int x, int y, int z) { super(x, y, z); }

    @Override public Pos pos() { return this; }

    @Override public String toString() { return "(" + x() + ", " + y() + ", " + z() + ")"; }
}
