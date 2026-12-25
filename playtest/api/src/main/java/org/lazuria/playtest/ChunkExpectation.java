package org.lazuria.playtest;

/** Assertions on the blocks of a chunk. */
public final class ChunkExpectation {
    private final ChunkAt actual;

    ChunkExpectation(ChunkAt actual) {
        if (actual == null) throw new NullPointerException("actual");
        this.actual = actual;
    }

    public ChunkExpectation toContain(BlockType type) { return toContain(type, 1); }

    /** Passes when the chunk holds at least {@code count} blocks of the kind. */
    public ChunkExpectation toContain(BlockType type, int count) {
        if (actual.count(type) >= count) return this;
        throw new WorldlineAssertionError(actual + " does not contain " + type, "at least " + count + " " + type,
                actual.blocks().toString());
    }

    public ChunkExpectation notToContain(BlockType type) {
        if (actual.count(type) == 0) return this;
        throw new WorldlineAssertionError(actual + " contains " + type, "no " + type, actual.blocks().toString());
    }
}
