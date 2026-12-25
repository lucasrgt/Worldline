package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.List;
import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.BlockPosition;
import worldline.api.BlockState;

/** What a test asked for on every tick, on a later tick or at its end. */
final class Rules {
    private static final int NAMED = 5;
    private final GameContext context;
    private final List<Runnable> eachTick = new ArrayList<>();
    private Runnable seal;
    private final List<Checks<?>> last = new ArrayList<>();
    private final List<Pulse> pulses = new ArrayList<>();

    Rules(GameContext context) { this.context = context; }

    private static final class Pulse {
        final BlockPosition source;
        final int end;
        Pulse(BlockPosition source, int end) { this.source = source; this.end = end; }
    }

    void onEachTick(Runnable rule) {
        if (rule == null) throw new NullPointerException("rule");
        eachTick.add(rule);
    }

    /** A rule that is not the test's own: it fails under its own name. */
    void seal(Runnable rule) { seal = rule; }

    void atEnd(Checks<?> checks) { last.add(checks); }

    /** Takes the torch or lever at {@code source} away again when {@code ticks} ticks have run. */
    void pulse(BlockPosition source, int ticks) { pulses.add(new Pulse(source, context.ticks() + ticks)); }

    void ticked() {
        for (Pulse pulse : new ArrayList<>(pulses)) if (pulse.end <= context.ticks()) {
            pulses.remove(pulse);
            context.runtime().world().setBlock(pulse.source, new BlockState(0, 0));
        }
        sealed();
        for (Runnable rule : new ArrayList<>(eachTick)) {
            Throwable failure = context.probe(rule);
            if (failure == null) continue;
            eachTick.clear();
            GameContext.raise(GameContext.named(failure, "onEachTick broke at tick " + context.ticks()));
        }
    }

    /** The rules of one test end with it; a pulse it began does not. */
    void next() { eachTick.clear(); last.clear(); }

    private void sealed() {
        Throwable failure = seal == null ? null : context.probe(seal);
        if (failure == null) return;
        seal = null;
        GameContext.raise(GameContext.told(failure, failure.getMessage() + ", at tick " + context.ticks()));
    }

    void finish() { sealed(); for (Checks<?> checks : last) checks.last(); }

    /** Ticks until nothing in the world is due to change, and returns how many ticks that took. */
    int settle(int maximum) {
        if (maximum < 1) throw new IllegalArgumentException("settle needs at least 1 tick");
        for (int count = 0; ; count++) {
            List<String> moving = moving();
            if (moving.isEmpty()) return count;
            if (count == maximum) throw new WorldlineAssertionError("the world did not settle within " + maximum
                    + " ticks", "nothing moving", moving.size() + " moving: "
                    + String.join(", ", moving.subList(0, Math.min(NAMED, moving.size()))));
            context.step();
        }
    }

    /** Fire ticks for as long as it burns, so it does not count. */
    private List<String> moving() {
        List<String> names = new ArrayList<>();
        for (BlockPosition at : context.runtime().world().movingBlocks()) {
            BlockState block = context.runtime().world().block(at);
            if (block.legacyId() != Blocks.FIRE.legacyId())
                names.add(Blocks.describe(block) + " at " + GameContext.pos(at));
        }
        for (Entity entity : context.falling()) names.add(entity.toString());
        return names;
    }
}
