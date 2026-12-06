package worldline.test;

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
    public BlockCheck toBe(BlockType expected) {
        if (expected == null) throw new NullPointerException("expected");
        BlockCheck check = new BlockCheck(subject, expected, GameContext.origin());
        subject.context().defer(check);
        return check;
    }
}
