package org.lazuria.playtest;

import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.BlockState;

/** A precondition on the block at one position; a miss is a setup failure, not a test failure. */
public final class GivenBlock {
    private final BlockAt subject;

    GivenBlock(BlockAt subject) {
        if (subject == null) throw new NullPointerException("subject");
        this.subject = subject;
    }

    public GivenBlock is(BlockType expected) {
        if (expected == null) throw new NullPointerException("expected");
        subject.context().flush();
        BlockState actual = subject.state();
        if (expected.matches(actual)) return this;
        IllegalStateException failure = new IllegalStateException("Setup failed: " + subject.pos() + " was "
                + Blocks.describe(actual) + ", expected " + expected);
        failure.setStackTrace(GameContext.origin());
        throw failure;
    }
}
