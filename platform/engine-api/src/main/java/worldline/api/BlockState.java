package worldline.api;

/** Immutable block ID and metadata pair. The game itself has IDs up to 255; StationAPI gives mods higher ones. */
public final class BlockState {
    private static final int MAX_ID = 0xFFFF;
    private final int legacyId;
    private final int metadata;

    public BlockState(int legacyId, int metadata) {
        if (legacyId < 0 || legacyId > MAX_ID) throw new IllegalArgumentException("block ID must be 0.." + MAX_ID);
        if (metadata < 0 || metadata > 15) throw new IllegalArgumentException("metadata must be 0..15");
        this.legacyId = legacyId;
        this.metadata = metadata;
    }

    public int legacyId() { return legacyId; }

    public int metadata() { return metadata; }

    /** The same block with another metadata value. */
    public BlockState meta(int value) { return new BlockState(legacyId, value); }

    @Override public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof BlockState)) return false;
        BlockState value = (BlockState) other;
        return legacyId == value.legacyId && metadata == value.metadata;
    }

    @Override public int hashCode() { return 31 * legacyId + metadata; }

    @Override public String toString() { return "BlockState[" + legacyId + ":" + metadata + "]"; }
}
