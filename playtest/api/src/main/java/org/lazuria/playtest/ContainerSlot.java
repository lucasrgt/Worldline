package org.lazuria.playtest;

/** A named slot of one container type, such as the fuel slot of a furnace. */
public interface ContainerSlot {
    /** Slot index inside the container. */
    int index();
    /** The same for the container of one block, when the block decides. */
    default int index(BlockAt block) { return index(); }
    /** The container type, for messages, such as {@code b1.7.3:furnace}. */
    String container();
    /** True when this slot belongs to the block at the container's position. */
    boolean belongsTo(worldline.api.BlockState block);
}
