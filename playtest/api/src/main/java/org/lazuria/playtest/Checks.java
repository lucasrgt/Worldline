package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.List;

/**
 * The checks of one {@code expect(...)}, in order: the chain stops at the first that fails. A check runs
 * where it is written. When it fails on something that can be read again, the failure waits for the next
 * call, which may be {@code within}.
 */
public abstract class Checks<S extends Checks<S>> {
    private final GameContext context = GameContext.active();
    private final List<Runnable> checks = new ArrayList<>();
    private final boolean live;
    private String reason;
    private Soft soft;
    private boolean setup, atEnd, once, reported;
    private StackTraceElement[] origin;
    private Throwable failure;

    /** {@code live} when a check reads its subject again each time it runs. */
    Checks(boolean live) { this.live = live; }

    abstract S self();

    /** What is checked, for the tick a failure reports. */
    String subject() { return "value"; }

    /** True once no later tick can make the checks pass. */
    boolean hopeless() { return false; }

    /** Adds the reason to the failure: the rule that a wrong value breaks. */
    public final S because(String why) {
        if (why == null || why.trim().isEmpty()) throw new IllegalArgumentException("the reason is blank");
        reason = why; return self();
    }

    final S check(Runnable check) {
        origin = GameContext.origin();
        checks.add(check);
        if (atEnd) return self();
        if (context != null) context.turn(this);
        if (failure == null && !reported) failure = attempt(check);
        if (context != null && live) context.pend(this);
        else if (failure != null) report(null);
        return self();
    }

    /** A check that something is not there: waiting for it would pass too early. */
    final S checkNot(Runnable check) { once = true; return check(check); }

    final S waitWithin(int ticks) {
        claim("within", ticks);
        if (once) throw new IllegalStateException("a check that something is not there cannot wait: "
                + "use throughout(" + ticks + ")");
        await(ticks);
        return self();
    }

    final S waitThroughout(int ticks) {
        claim("throughout", ticks);
        int last = context.ticks() + ticks;
        while (failure == null && context.ticks() < last) { context.step(); again(); }
        if (failure != null) report("broke at tick " + context.ticks() + " of " + last);
        return self();
    }

    final S passNow() {
        claim("now", 1);
        if (failure != null) report(null);
        return self();
    }

    final S passAt(int tick) {
        claim("atTick", 1);
        context.advanceTo(tick, origin);
        again();
        if (failure != null) report(null);
        return self();
    }

    /** Nothing waits on these checks: a failure is thrown, after the ticks of auto-tick. */
    void settle() {
        if (failure == null) return;
        if (context.autoTicks() > 0 && !once && !setup) await(context.autoTicks());
        else report(null);
    }

    /** Takes over the reason, the precondition and the soft list of the checks before these. */
    final S like(Checks<?> other) {
        reason = other.reason; soft = other.soft; setup = other.setup;
        return other.atEnd ? asLast() : self();
    }

    final S softly(Soft list) { soft = list; return self(); }
    final S asSetup() { setup = true; return self(); }
    final S asLast() {
        if (context == null) throw new IllegalStateException("expectAtEnd needs a running game");
        atEnd = true; context.rules().atEnd(this); return self();
    }

    void last() { again(); if (failure != null) report(null); }

    private void await(int ticks) {
        int last = context.ticks() + ticks;
        while (failure != null && !hopeless() && context.ticks() < last) { context.step(); again(); }
        if (failure != null) report(hopeless() ? null : "did not pass within " + ticks + " ticks");
    }

    private void again() {
        failure = null;
        for (Runnable check : checks) if ((failure = attempt(check)) != null) return;
    }

    private Throwable attempt(Runnable check) {
        if (context == null) return GameContext.failure(check);
        if (live) context.observe(subject(), "GAME_STATE");
        return context.probe(check);
    }

    private void claim(String wait, int ticks) {
        if (ticks < 1) throw new IllegalArgumentException(wait + " needs at least 1 tick");
        if (context == null) throw new IllegalStateException(wait + " needs a running game");
        if (!context.claim(this)) throw new IllegalStateException(wait + " must follow its check directly");
    }

    private void report(String wait) {
        Throwable thrown = failure;
        failure = null; reported = true;
        if (thrown instanceof WorldlineAssertionError) thrown = told((WorldlineAssertionError) thrown, wait);
        if (soft != null) soft.add(thrown);
        else GameContext.raise(thrown);
    }

    private Throwable told(WorldlineAssertionError error, String wait) {
        String message = (wait == null ? "" : wait + ": ") + error.getMessage()
                + (reason == null ? "" : ", because " + reason);
        Throwable result = setup ? new IllegalStateException("Setup failed: " + message + ": expected "
                + error.expected() + ", was " + error.received()) : error.told(message);
        result.setStackTrace(origin);
        return result;
    }
}
