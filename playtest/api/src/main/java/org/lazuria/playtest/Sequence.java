package org.lazuria.playtest;

/** Numbered steps, each of which runs as soon as it is chained; a failure names its step. */
public final class Sequence {
    private final GameContext context;
    private int step;

    Sequence(GameContext context) { this.context = context; }

    /** Runs an action without ticking. */
    public Sequence run(Runnable action) {
        if (action == null) throw new NullPointerException("action");
        step++;
        try { action.run(); context.flush(); }
        catch (AssertionError failure) { GameContext.raise(GameContext.named(failure, name("run") + " failed")); }
        return this;
    }

    /** Ticks {@code ticks} times. */
    public Sequence idle(int ticks) { step++; context.tick(ticks); return this; }

    /** Ticks until the check passes, at most {@code maximum} times. */
    public Sequence waitUntil(Runnable check, int maximum) {
        if (check == null) throw new NullPointerException("check");
        if (maximum < 1) throw new IllegalArgumentException("waitUntil needs at least 1 tick");
        step++;
        Throwable failure = context.probe(check);
        for (int count = 0; failure != null && count < maximum; count++) {
            context.step(); failure = context.probe(check);
        }
        if (failure != null) GameContext.raise(GameContext.named(failure,
                name("waitUntil") + " did not pass within " + maximum + " ticks"));
        return this;
    }

    /** Checks once, without ticking. */
    public Sequence thenExpect(Runnable check) {
        if (check == null) throw new NullPointerException("check");
        step++;
        Throwable failure = context.probe(check);
        if (failure != null) GameContext.raise(GameContext.named(failure, name("thenExpect") + " failed"));
        return this;
    }

    private String name(String kind) { return "step " + step + " (" + kind + ")"; }
}
