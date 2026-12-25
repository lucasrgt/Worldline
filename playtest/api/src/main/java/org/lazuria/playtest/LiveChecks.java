package org.lazuria.playtest;

/** Checks on something in the game, which reads it again after every tick it waits. */
public abstract class LiveChecks<S extends LiveChecks<S>> extends Checks<S> {
    LiveChecks() { super(true); }

    /** Ticks until the checks pass, at most {@code ticks} times; they run before the first tick too. */
    public final S within(int ticks) { return waitWithin(ticks); }

    /** Checks now and after each of {@code ticks} ticks, and fails at the first tick that breaks a check. */
    public final S throughout(int ticks) { return waitThroughout(ticks); }

    /** Checks at once, also where auto-tick would wait. */
    public final S now() { return passNow(); }
}
