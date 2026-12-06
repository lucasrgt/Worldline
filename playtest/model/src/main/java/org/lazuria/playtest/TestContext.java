package org.lazuria.playtest;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import worldline.api.AutomatedMinecraftRuntime;
import worldline.api.BlockPosition;
import worldline.api.BlockState;
import worldline.api.GamePlayer;
import worldline.api.GamePosition;
import worldline.api.GameUi;
import worldline.api.GameUiImage;
import worldline.api.GameUiQuery;
import worldline.api.UiMinecraftRuntime;

/** Capabilities and diagnostics owned by one isolated test attempt. */
public interface TestContext {
    long seed();
    int attempt();
    AutomatedMinecraftRuntime runtime();
    default <T> T capability(Class<T> type) {
        if (type == null) throw new NullPointerException("type");
        AutomatedMinecraftRuntime value = runtime();
        if (!type.isInstance(value)) {
            throw new IllegalStateException("test runtime does not expose capability " + type.getName());
        }
        return type.cast(value);
    }
    Path artifactDirectory();
    void attach(String name, byte[] bytes);
    void skip(String reason);
    void step(String name, TestAction action) throws Exception;
    void onFinished(TestHook hook);
    void onFailed(TestHook hook);

    default void attach(String name, String text) {
        attach(name, text.getBytes(StandardCharsets.UTF_8));
    }
    default void tick() { runtime().tick(); }
    default GameUi ui() {
        AutomatedMinecraftRuntime value = runtime();
        if (!(value instanceof UiMinecraftRuntime)) {
            throw new IllegalStateException("E2301 runtime does not expose semantic UI");
        }
        GameUi ui = ((UiMinecraftRuntime) value).ui();
        if (ui == null) throw new IllegalStateException("E2301 runtime returned no semantic UI");
        return ui;
    }
    default GameUiImage screenshot(String name) {
        if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException("screenshot name is blank");
        GameUiImage image = ui().screenshot();
        attach(name.trim() + ".ppm", image.ppm());
        return image;
    }
    default GameUiQuery awaitUi(GameUiQuery query, int maximumTicks) {
        return awaitUi(query, maximumTicks, GameUiQuery::shouldExist);
    }
    default GameUiQuery awaitUi(GameUiQuery query, int maximumTicks, UiAssertion assertion) {
        if (query == null || assertion == null) throw new NullPointerException("UI wait");
        if (maximumTicks < 0) throw new IllegalArgumentException("maximum UI wait ticks must not be negative");
        AssertionError last = null;
        for (int elapsed = 0; elapsed <= maximumTicks; elapsed++) {
            try { assertion.verify(query); return query; }
            catch (AssertionError failure) { last = failure; }
            if (elapsed < maximumTicks) tick();
        }
        throw new AssertionError("UI assertion did not pass within " + maximumTicks + " ticks", last);
    }
    default void tick(int count) { runtime().tick(count); }
    default GamePlayer player() { return runtime().player(); }
    default int health() { return player().health(); }
    default int selectedHotbarSlot() { return player().selectedHotbarSlot(); }
    default GamePosition position() { return player().position(); }
    default BlockState block(int x, int y, int z) {
        return block(new BlockPosition(x, y, z));
    }
    default BlockState block(BlockPosition position) { return runtime().world().block(position); }
    default void setBlock(BlockPosition position, BlockState state) {
        TestMappingAccess.requireWrite(state);
        if (!runtime().world().setBlock(position, state)) {
            throw new IllegalStateException("runtime rejected block write at " + position);
        }
    }
    default void step(String name, CheckedStep action) throws Exception {
        if (action == null) throw new NullPointerException("action");
        step(name, context -> action.run());
    }

    @FunctionalInterface interface CheckedStep { void run() throws Exception; }
    @FunctionalInterface interface TestAction { void run(TestContext context) throws Exception; }
}
