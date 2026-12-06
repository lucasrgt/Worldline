package org.lazuria.playtest;

/** A named slot of one container type, such as the fuel slot of a furnace. */
public interface ContainerSlot {
    /** Slot index inside the container. */
    int index();
    /** The container type, for messages, such as {@code b1.7.3:furnace}. */
    String container();
    /** True when this slot belongs to the block at the container's position. */
    boolean belongsTo(worldline.api.BlockState block);
}
