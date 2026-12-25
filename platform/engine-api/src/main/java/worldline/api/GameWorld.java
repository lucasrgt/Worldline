package worldline.api;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Stable neutral automation surface for a loaded world. */
public interface GameWorld {
    long time();

    BlockState block(BlockPosition position);

    boolean setBlock(BlockPosition position, BlockState state);

    List<GameEntity> entities();

    /** Read-only dropped-item and container totals. Not inventory manipulation. */
    ItemCensus items();

    /** Read-only loaded non-air block ID totals. Not world mutation. */
    ItemCensus blocks();

    /** Packed {@code (chunkX << 32) | (chunkZ & 0xffffffffL)} keys for loaded chunks. */
    default Set<Long> loadedChunks() {
        return Collections.emptySet();
    }

    /** Item totals whose entities or tile entities sit in {@code chunks}. */
    default ItemCensus itemsInChunks(Set<Long> chunks) {
        if (chunks == null) throw new NullPointerException("chunks");
        return ItemCensus.empty();
    }

    default ItemCensus blocksInChunks(Set<Long> chunks) {
        if (chunks == null) throw new NullPointerException("chunks");
        return ItemCensus.empty();
    }

    default WearCensus wear() {
        return WearCensus.empty();
    }

    /** True when hostile mobs do not spawn. Defaults to the controlled-client difficulty. */
    default boolean peaceful() {
        return true;
    }

    /**
     * Spawns one entity of a registered semantic type at {@code position} and
     * returns its live handle. Unsupported types fail closed.
     */
    default GameEntity spawn(String type, GamePosition position) {
        throw new UnsupportedOperationException("spawn is not supported by this runtime");
    }

    /** Removes a live entity from the world; returns false when it is already gone. */
    default boolean remove(GameEntity entity) {
        throw new UnsupportedOperationException("remove is not supported by this runtime");
    }

    /** Read-only item totals inside the container tile entity at {@code position}. */
    default ItemCensus itemsAt(BlockPosition position) {
        throw new UnsupportedOperationException("container reads are not supported by this runtime");
    }

    /** Slot count of the container block entity at {@code position}, or -1 when it has none. */
    default int containerSize(BlockPosition position) {
        throw new UnsupportedOperationException("container slots are not supported by this runtime");
    }

    /** The stack in one container slot, or null when the slot is empty. */
    default RemoteItemStack containerSlot(BlockPosition position, int slot) {
        throw new UnsupportedOperationException("container slots are not supported by this runtime");
    }

    /** Replaces one container slot; a null stack empties it. */
    default void setContainerSlot(BlockPosition position, int slot, RemoteItemStack stack) {
        throw new UnsupportedOperationException("container slots are not supported by this runtime");
    }

    /** The saved id of the block entity at {@code position}, such as {@code Furnace}, or null. */
    default String tileEntityId(BlockPosition position) {
        throw new UnsupportedOperationException("block entity reads are not supported by this runtime");
    }

    /**
     * What the block entity at {@code position} would save, or null when there is none: compounds are
     * maps in name order, lists are lists, byte, short and int are {@code Integer}, and the other tags
     * are {@code Long}, {@code Float}, {@code Double}, {@code String} and {@code byte[]}.
     */
    default Map<String, Object> savedData(BlockPosition position) {
        throw new UnsupportedOperationException("saved data reads are not supported by this runtime");
    }

    /** The same for what an entity of this world would save. */
    default Map<String, Object> savedData(GameEntity entity) {
        throw new UnsupportedOperationException("saved data reads are not supported by this runtime");
    }

    /** The sounds this world sent out since the test began, in order. */
    default List<WorldEffect> sounds() {
        throw new UnsupportedOperationException("sounds are not supported by this runtime");
    }

    /** The particles this world sent out since the test began, in order. */
    default List<WorldEffect> particles() {
        throw new UnsupportedOperationException("particles are not supported by this runtime");
    }

    /** Loads a chunk with its eight neighbours, so its trees, ores and lakes are all there. */
    default void loadChunk(int chunkX, int chunkZ) {
        throw new UnsupportedOperationException("chunk loading is not supported by this runtime");
    }

    /** The name of the biome at a block column, such as {@code Forest}. */
    default String biome(int x, int z) {
        throw new UnsupportedOperationException("biomes are not supported by this runtime");
    }

    /** Writes only the metadata of the block at {@code position}; the block is not placed again. */
    default boolean setMetadata(BlockPosition position, int metadata) {
        throw new UnsupportedOperationException("metadata writes are not supported by this runtime");
    }

    /** The block id a mod registered under {@code key}, such as {@code examplemod:ruby_block}, or -1. */
    default int blockId(String key) {
        throw new UnsupportedOperationException("block keys are not supported by this runtime");
    }

    /**
     * Breaks the block at {@code position} as the local player holding {@code toolItemId}, or an
     * empty hand when it is 0: the block's own removal and harvest code runs, so drops spawn as
     * in the game. Returns false when there was no block.
     */
    default boolean breakBlock(BlockPosition position, int toolItemId) {
        throw new UnsupportedOperationException("block breaking is not supported by this runtime");
    }

    /** The stacks of the item entities lying in the world, in entity order. */
    default List<RemoteItemStack> droppedItems() {
        throw new UnsupportedOperationException("dropped item reads are not supported by this runtime");
    }

    /**
     * Right-clicks the block at {@code position} as the local player with what it holds, through the
     * client's own click code. A null face is the one the player sees, or the top one.
     */
    default void useBlock(BlockPosition position, BlockFace face) {
        throw new UnsupportedOperationException("using a block is not supported by this runtime");
    }

    /** Runs the random tick of the block at {@code position}; false when the block has none. */
    default boolean randomTick(BlockPosition position) {
        throw new UnsupportedOperationException("random ticks are not supported by this runtime");
    }

    /** Runs and removes the tick the block at {@code position} asked for; false when none is pending. */
    default boolean scheduledTick(BlockPosition position) {
        throw new UnsupportedOperationException("scheduled ticks are not supported by this runtime");
    }

    /** The blocks that still have a scheduled tick to come, and the pistons on the move. */
    default List<BlockPosition> movingBlocks() {
        throw new UnsupportedOperationException("scheduled ticks are not supported by this runtime");
    }

    /**
     * Powers an empty place or a solid block with a redstone torch or a lever, and returns where that
     * stands; null when neither fits.
     */
    default BlockPosition power(BlockPosition position) {
        throw new UnsupportedOperationException("redstone power is not supported by this runtime");
    }

    /** Sets the time of day in ticks, and the light of the sky with it. */
    default void setTime(long time) {
        throw new UnsupportedOperationException("setting the time is not supported by this runtime");
    }

    /** Rain, or rain with thunder, or neither, from now until it is set again. */
    default void setWeather(boolean rain, boolean thunder) {
        throw new UnsupportedOperationException("setting the weather is not supported by this runtime");
    }

    /** 0 peaceful, 1 easy, 2 normal or 3 hard, from now on. */
    default void setDifficulty(int difficulty) {
        throw new UnsupportedOperationException("setting the difficulty is not supported by this runtime");
    }

    /** Where a player without a bed appears. */
    default BlockPosition spawnPoint() {
        throw new UnsupportedOperationException("the spawn point is not supported by this runtime");
    }

    default void setSpawnPoint(BlockPosition position) {
        throw new UnsupportedOperationException("the spawn point is not supported by this runtime");
    }

    /**
     * Writes a structure as if the world had been saved with it: a block does not react before all of
     * them stand, and then each is told about its neighbours. Returns the positions of blocks the game
     * does not keep, such as a torch without a wall.
     */
    default List<BlockPosition> build(Map<BlockPosition, BlockState> blocks) {
        throw new UnsupportedOperationException("structures are not supported by this runtime");
    }

    /**
     * Writes these keys of the data that the block entity at {@code position} saves, in the form
     * {@link #savedData(BlockPosition)} returns; an {@code Integer} takes the type the key has in the
     * game. The other keys stay. Returns false when there is no block entity.
     */
    default boolean setSavedData(BlockPosition position, Map<String, Object> data) {
        throw new UnsupportedOperationException("saved data writes are not supported by this runtime");
    }

    /** The loaded blocks other than air that are outside the box between two corners. */
    default List<BlockPosition> blocksOutside(BlockPosition low, BlockPosition high) {
        throw new UnsupportedOperationException("block searches are not supported by this runtime");
    }

    /** The names installed mods gave their blocks and items, for the message of a key nobody registered. */
    default List<String> modNames() { return Collections.emptyList(); }

    /** How many of an item fit in one slot. */
    default int itemLimit(int itemId) {
        throw new UnsupportedOperationException("item limits are not supported by this runtime");
    }

    /** The item id a mod registered under {@code key}, such as {@code examplemod:ruby}, or -1. */
    default int itemId(String key) {
        throw new UnsupportedOperationException("item keys are not supported by this runtime");
    }

    /** Spawns an item entity holding {@code stack} at {@code position} and returns its handle. */
    default GameEntity spawnItem(RemoteItemStack stack, GamePosition position) {
        throw new UnsupportedOperationException("item spawning is not supported by this runtime");
    }
}
