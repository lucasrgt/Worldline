package org.lazuria.playtest;

import org.lazuria.playtest.vanilla.Entities;
import worldline.api.GamePosition;
import worldline.api.RemoteItemStack;

/** An item entity about to be spawned; nothing is in the world before {@link #at(Place)}. */
public final class ItemSpawn {
    private final GameContext context;
    private final ItemType item;
    private int count = 1;

    ItemSpawn(GameContext context, ItemType item) {
        if (context == null || item == null) throw new NullPointerException("item spawn");
        this.context = context; this.item = item;
    }

    public ItemSpawn count(int value) {
        if (value < 1 || value > 64) throw new IllegalArgumentException("count must be 1..64");
        count = value;
        return this;
    }

    public Entity at(int x, int y, int z) { return at(new Pos(x, y, z)); }

    /** Spawns the item entity at the centre of a block. */
    public Entity at(Place place) {
        Pos pos = place.pos();
        context.flush();
        return new Entity(context, Entities.ITEM, context.runtime().world().spawnItem(
                new RemoteItemStack(item.legacyId(), count, item.damage()),
                new GamePosition(pos.x() + 0.5D, pos.y() + 0.5D, pos.z() + 0.5D)));
    }
}
