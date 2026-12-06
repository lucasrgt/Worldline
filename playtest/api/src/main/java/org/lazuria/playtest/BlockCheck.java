package org.lazuria.playtest;

import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.BlockState;

/** One block check, run now or at a chosen tick of the test. */
public final class BlockCheck {
    private final BlockAt subject;
    private final BlockType expected;
    private final StackTraceElement[] origin;

    BlockCheck(BlockAt subject, BlockType expected, StackTraceElement[] origin) {
        this.subject = subject; this.expected = expected; this.origin = origin;
    }

    /**
     * Ticks until the test is at tick {@code tick}, then checks.
     *
     * @deprecated an assertion that moves time hides a side effect; call
     *     {@link GameContext#tickTo(int)} in the act step and assert after it.
     */
    @Deprecated
    public void atTick(int tick) {
        GameContext context = subject.context();
        context.claim(this);
        context.advanceTo(tick, origin);
        run();
    }

    void run() {
        BlockState actual = subject.state();
        if (expected.matches(actual)) return;
        WorldlineAssertionError failure = new WorldlineAssertionError("block at "
                + subject.pos() + " is not " + expected + " at tick "
                + subject.context().ticks(), expected.toString(), Blocks.describe(actual));
        failure.setStackTrace(origin);
        throw failure;
    }
}
