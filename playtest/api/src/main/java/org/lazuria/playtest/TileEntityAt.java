package org.lazuria.playtest;

import worldline.api.GameWorld;

/** The block entity at one position, read when asked. */
public final class TileEntityAt {
    private final GameWorld world;
    private final Pos position;

    TileEntityAt(GameWorld world, Pos position) { this.world = world; this.position = position; }

    /** The saved id of the block entity, such as {@code Furnace}, or null when there is none. */
    public String id() { return world.tileEntityId(position); }
    public boolean exists() { return id() != null; }

    @Override public String toString() {
        String id = id();
        return id == null ? "no block entity at " + position : id + " at " + position;
    }
}
