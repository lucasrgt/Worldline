package org.lazuria.playtest;

/** Assertions on the block at one position. */
public final class BlockExpectation {
    private final BlockAt subject;

    BlockExpectation(BlockAt subject) {
        if (subject == null) throw new NullPointerException("subject");
        this.subject = subject;
    }

    /**
     * Checks that the block is {@code expected}. The check runs at the current tick unless
     * {@link BlockCheck#atTick(int)} follows, which moves it to that tick.
     */
    /** Checks for this exact state, such as {@code block("examplemod:ruby_block")}. */
    public BlockCheck toBe(worldline.api.BlockState expected) { return toBe(StateBlock.of(expected)); }

    public BlockCheck toBe(BlockType expected) {
        if (expected == null) throw new NullPointerException("expected");
        BlockCheck check = new BlockCheck(subject, expected, GameContext.origin());
        subject.context().defer(check);
        return check;
    }
}
