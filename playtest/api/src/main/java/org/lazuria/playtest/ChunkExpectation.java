package org.lazuria.playtest;

/** Assertions on the blocks of a chunk. */
public final class ChunkExpectation extends LiveChecks<ChunkExpectation> {
    private final ChunkAt actual;

    ChunkExpectation(ChunkAt actual) {
        if (actual == null) throw new NullPointerException("actual");
        this.actual = actual;
    }

    @Override ChunkExpectation self() { return this; }
    @Override String subject() { return actual.toString(); }

    public ChunkExpectation toContain(BlockType type) { return toContain(type, 1); }

    /** Passes when the chunk holds at least {@code count} blocks of the kind. */
    public ChunkExpectation toContain(BlockType type, int count) {
        return check(() -> {
            if (actual.count(type) < count) throw new WorldlineAssertionError(actual + " does not contain " + type,
                    "at least " + count + " " + type, actual.blocks().toString());
        });
    }

    public ChunkExpectation notToContain(BlockType type) {
        return checkNot(() -> {
            if (actual.count(type) > 0) throw new WorldlineAssertionError(actual + " contains " + type, "no " + type,
                    actual.blocks().toString());
        });
    }
}
