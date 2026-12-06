package org.lazuria.playtest;

/** Base class for a collectable Java 8 Playtest spec. */
public abstract class PlaytestSpec {
    protected abstract void define();

    public final TestPlan collect() {
        Playtest.begin(getClass().getName());
        try { define(); return Playtest.end(); }
        catch (RuntimeException | Error failure) { Playtest.abort(); throw failure; }
    }
}
