package org.lazuria.playtest;

import java.nio.file.Path;
import worldline.api.AutomatedMinecraftRuntime;
import worldline.api.GamePosition;
import worldline.api.GameUi;
import worldline.api.GameUiImage;
import worldline.api.GameUiQuery;

/** The half of {@link GameContext} that belongs to the test run: its report, its files and its steps. */
abstract class RunContext {
    TestContext context;

    RunContext(TestContext context) {
        if (context == null) throw new NullPointerException("context");
        this.context = context;
    }

    abstract GameContext self();
    abstract void flush();
    abstract void tick();

    public long seed() { return context.seed(); }
    public int attempt() { return context.attempt(); }
    public AutomatedMinecraftRuntime runtime() { return context.runtime(); }
    public <T> T capability(Class<T> type) { return context.capability(type); }
    public Path artifactDirectory() { return context.artifactDirectory(); }
    public void attach(String name, String text) { context.attach(name, text); }
    public void attach(String name, byte[] bytes) { context.attach(name, bytes); }
    public void skip(String reason) { flush(); context.skip(reason); }

    /** The underlying test context, for code that takes one. */
    public TestContext testContext() { flush(); return context; }

    /** A named part of the test, which the report and a minimized failure keep. */
    public void step(String name, PlainBody part) throws Exception {
        if (part == null) throw new NullPointerException("part");
        step(name, ctx -> part.run());
    }

    public void step(String name, GameBody part) throws Exception {
        if (part == null) throw new NullPointerException("part");
        flush();
        context.step(name, ignored -> { part.run(self()); flush(); });
    }

    /** Runs {@code hook} after this attempt, whether it passed or not. */
    public void onFinished(GameBody hook) { context.onFinished(GameContext.hook(hook)); }

    /** Runs {@code hook} when this attempt fails, while the world is as the failure left it. */
    public void onFailed(GameBody hook) { context.onFailed(GameContext.hook(hook)); }

    public GameUi ui() { flush(); return context.ui(); }
    public GameUiImage screenshot(String name) { flush(); return context.screenshot(name); }
    public GameUiQuery awaitUi(GameUiQuery query, int maximumTicks) {
        return awaitUi(query, maximumTicks, GameUiQuery::shouldExist);
    }
    public GameUiQuery awaitUi(GameUiQuery query, int maximumTicks, UiAssertion assertion) {
        if (query == null || assertion == null) throw new NullPointerException("UI wait");
        if (maximumTicks < 0) throw new IllegalArgumentException("maximum UI wait ticks must not be negative");
        for (int elapsed = 0;; elapsed++) {
            try { assertion.verify(query); return query; }
            catch (AssertionError failure) {
                if (elapsed == maximumTicks) throw new AssertionError(
                        "UI assertion did not pass within " + maximumTicks + " ticks", failure);
            }
            tick();
        }
    }

    public int health() { flush(); return context.health(); }
    public int selectedHotbarSlot() { flush(); return context.selectedHotbarSlot(); }
    public GamePosition position() { flush(); return context.position(); }
}
