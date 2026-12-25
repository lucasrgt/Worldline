package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.List;
import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.BlockState;

/** A block on its way through a list of states; {@link #within} gives it the ticks to do so. */
public final class PassThrough extends Checks<PassThrough> {
    private final BlockAt block;
    private final BlockType[] states;
    private final List<Integer> reached = new ArrayList<>();
    private boolean strayed;

    PassThrough(BlockAt block, BlockType... states) {
        super(true);
        if (states.length < 2) throw new IllegalArgumentException("toPassThrough needs at least 2 states");
        for (int index = 0; index < states.length; index++) {
            if (states[index] == null) throw new NullPointerException("state");
            if (index > 0 && states[index].equals(states[index - 1]))
                throw new IllegalArgumentException("state " + (index + 1) + " is the same as the one before it");
        }
        this.block = block; this.states = states.clone();
    }

    PassThrough start() { return check(this::read); }

    /** Ticks until the block has shown the last state, at most {@code ticks} times. */
    public PassThrough within(int ticks) { return waitWithin(ticks); }

    @Override PassThrough self() { return this; }
    @Override boolean hopeless() { return strayed; }

    private void read() {
        BlockState state = block.state();
        int next = reached.size(), tick = block.context().ticks();
        if (next < states.length && states[next].matches(state)) { reached.add(tick); next++; }
        else if (next == 0 || !states[next - 1].matches(state)) {
            strayed = true;
            throw new WorldlineAssertionError("block at " + block.pos() + " left the states at tick " + tick,
                    next == 0 ? states[0].toString() : states[next - 1] + " or " + states[next],
                    Blocks.describe(state));
        }
        if (next < states.length) throw new WorldlineAssertionError("block at " + block.pos()
                + " did not pass through every state", path(states.length), path(next) + ", then not " + states[next]);
    }

    private String path(int count) {
        List<String> names = new ArrayList<>();
        for (int index = 0; index < count; index++)
            names.add(states[index] + (index < reached.size() ? " at tick " + reached.get(index) : ""));
        return String.join(", ", names);
    }
}
