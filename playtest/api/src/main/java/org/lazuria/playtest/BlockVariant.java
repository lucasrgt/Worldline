package org.lazuria.playtest;

/** One metadata variant of a block type. */
final class BlockVariant implements BlockType {
    private final BlockType base;
    private final int metadata;

    BlockVariant(BlockType base, int metadata) {
        if (base == null) throw new NullPointerException("base");
        if (metadata < 0 || metadata > 15) throw new IllegalArgumentException("metadata must be 0..15");
        this.base = base; this.metadata = metadata;
    }

    @Override public String key() { return base.key(); }
    @Override public int legacyId() { return base.legacyId(); }
    @Override public int metadata() { return metadata; }
    @Override public BlockType meta(int value) { return new BlockVariant(base, value); }
    @Override public boolean equals(Object other) {
        return other instanceof BlockVariant && ((BlockVariant) other).base.equals(base)
                && ((BlockVariant) other).metadata == metadata;
    }
    @Override public int hashCode() { return 31 * base.hashCode() + metadata; }
    @Override public String toString() { return key() + " [" + legacyId() + ":" + metadata + "]"; }
}
