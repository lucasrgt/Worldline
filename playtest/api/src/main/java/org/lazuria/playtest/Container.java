package org.lazuria.playtest;

import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.BlockState;
import worldline.api.GameWorld;
import worldline.api.RemoteItemStack;

/** The container block entity at one position: a furnace, a chest or a dispenser. */
public final class Container {
    private final GameWorld world;
    private final Pos position;

    Container(GameWorld world, Pos position) {
        if (world == null || position == null) throw new NullPointerException("container");
        if (world.containerSize(position) < 0) throw new IllegalStateException("no container at "
                + position + ": found " + Blocks.keyOf(world.block(position)));
        this.world = world; this.position = position;
    }

    public Container put(ContainerSlot slot, ItemType item) { return put(slot, item, 1); }
    public Container put(ContainerSlot slot, ItemType item, int count) {
        return put(index(slot), item, count);
    }
    public Container put(int slot, ItemType item) { return put(slot, item, 1); }
    public Container put(int slot, ItemType item, int count) {
        if (item == null) throw new NullPointerException("item");
        world.setContainerSlot(position, range(slot), new RemoteItemStack(item.legacyId(), count, item.damage()));
        return this;
    }

    /** The stack in a slot, or null when it is empty. */
    public Stack get(ContainerSlot slot) { return get(index(slot)); }
    public Stack get(int slot) { return Stack.from(world.containerSlot(position, range(slot))); }

    RemoteItemStack stack(int slot) { return world.containerSlot(position, range(slot)); }
    void stack(int slot, RemoteItemStack stack) { world.setContainerSlot(position, range(slot), stack); }

    int index(ContainerSlot slot) {
        if (slot == null) throw new NullPointerException("slot");
        BlockState block = world.block(position);
        if (!slot.belongsTo(block)) throw new IllegalArgumentException(slot + " belongs to "
                + slot.container() + ", not " + Blocks.keyOf(block) + " at " + position);
        GameContext game = GameContext.active();
        return game == null ? slot.index() : slot.index(new BlockAt(game, position));
    }

    private int range(int slot) {
        int size = world.containerSize(position);
        if (slot < 0 || slot >= size) throw new IllegalArgumentException("slot " + slot + " is outside "
                + Blocks.keyOf(world.block(position)) + " at " + position
                + ", which has " + size + " slots");
        return slot;
    }
}
