package org.lazuria.playtest;

import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.BlockState;

/** Assertions on the block at one position. */
public final class BlockExpectation extends LiveChecks<BlockExpectation> {
    private final BlockAt actual;

    BlockExpectation(BlockAt actual) {
        if (actual == null) throw new NullPointerException("subject");
        this.actual = actual;
    }

    @Override BlockExpectation self() { return this; }

    /** Checks for this exact state, such as {@code block("examplemod:ruby_block")}. */
    public BlockExpectation toBe(BlockState expected) { return toBe(StateBlock.of(expected)); }

    public BlockExpectation toBe(BlockType expected) {
        if (expected == null) throw new NullPointerException("expected");
        return check(() -> {
            BlockState state = actual.state();
            if (!expected.matches(state)) throw new WorldlineAssertionError("block at "
                    + actual.context().name(actual.pos()) + " is not "
                    + expected + " at tick " + actual.context().ticks(), expected.toString(), Blocks.describe(state));
        });
    }

    /** The name {@link #toBe} has after {@code given}. */
    public BlockExpectation is(BlockType expected) { return toBe(expected); }
    public BlockExpectation is(BlockState expected) { return toBe(expected); }

    /**
     * The block shows each of these states in this order, and no other one in between:
     * {@code toPassThrough(a, b, c).within(400)}. The first is the state it is in now.
     */
    public PassThrough toPassThrough(BlockType... states) { return new PassThrough(actual, states).start(); }

    /** The block before and after an action: {@code toChange().from(a).to(b).when(() -> ...)}. */
    public Change<BlockType> toChange() {
        return new Change<>(actual::state, (type, state) -> type.matches((BlockState) state),
                state -> state instanceof BlockState ? Blocks.describe((BlockState) state) : String.valueOf(state));
    }

    /**
     * Ticks until the test is at tick {@code tick}, then checks.
     *
     * @deprecated an assertion that moves time hides a side effect; call
     *     {@link GameContext#tickTo(int)} in the act step and assert after it.
     */
    @Deprecated
    public void atTick(int tick) { passAt(tick); }
}
