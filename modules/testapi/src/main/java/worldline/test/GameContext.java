package worldline.test;

import java.nio.file.Path;
import worldline.api.AutomatedMinecraftRuntime;
import worldline.api.BlockPosition;
import worldline.api.GamePlayer;
import worldline.api.GameUi;

/**
 * The context of a {@code game().run(ctx -> ...)} body: blocks bound to this test's world, a tick
 * count and checks at a chosen tick. {@link #testContext()} reaches every {@link TestContext} method.
 */
public final class GameContext {
    private final TestContext context;
    private int ticks;
    private BlockCheck pending;

    GameContext(TestContext context) {
        if (context == null) throw new NullPointerException("context");
        this.context = context;
    }

    /** The block at a position, bound to this test's world. */
    public BlockAt block(int x, int y, int z) { return block(new Pos(x, y, z)); }
    public BlockAt block(BlockPosition position) { flush(); return new BlockAt(this, pos(position)); }

    /** A block to place: {@code ctx.place(Blocks.FURNACE).at(8, 65, 8)}. */
    public Placement place(BlockType type) { flush(); return new Placement(this, type); }

    /** The same handle as {@link #block(BlockPosition)}, for computed positions. */
    public BlockAt at(BlockPosition position) { return block(position); }

    /** The container block entity at a position; fails when the block there has none. */
    public Container container(BlockPosition position) { return block(position).container(); }

    public void setBlock(BlockPosition position, BlockType type) { block(position).set(type); }

    /** Ticks this test has run; 0 when the body starts. */
    public int ticks() { return ticks; }
    public void tick() { flush(); context.tick(); ticks++; }
    /** Ticks until {@link #ticks()} is {@code tick}; fails when that tick has already passed. */
    public void tickTo(int tick) {
        flush();
        if (tick < ticks)
            throw new IllegalStateException("tick " + tick + " is in the past; the test is at tick " + ticks);
        while (ticks < tick) tick();
    }
    public void tick(int count) {
        if (count < 0) throw new IllegalArgumentException("tick count must not be negative");
        for (int index = 0; index < count; index++) tick();
    }

    public long seed() { return context.seed(); }
    public int attempt() { return context.attempt(); }
    public AutomatedMinecraftRuntime runtime() { return context.runtime(); }
    public <T> T capability(Class<T> type) { return context.capability(type); }
    public GamePlayer player() { flush(); return context.player(); }
    public GameUi ui() { flush(); return context.ui(); }
    public Path artifactDirectory() { return context.artifactDirectory(); }
    public void attach(String name, String text) { context.attach(name, text); }
    public void skip(String reason) { flush(); context.skip(reason); }
    /** The underlying test context, for the methods this class does not repeat. */
    public TestContext testContext() { flush(); return context; }

    void defer(BlockCheck check) { flush(); pending = check; }

    void claim(BlockCheck check) {
        if (pending != check) throw new IllegalStateException("atTick must follow its toBe directly");
        pending = null;
    }

    void advanceTo(int tick, StackTraceElement[] origin) {
        try { tickTo(tick); }
        catch (IllegalStateException failure) { failure.setStackTrace(origin); throw failure; }
    }

    /** Runs a check left without atTick at the current tick. */
    void flush() {
        BlockCheck check = pending;
        pending = null;
        if (check != null) check.run();
    }

    void observe(BlockPosition position) {
        TestObservation.record(ticks, "block[" + position.x() + "," + position.y() + "," + position.z() + "]",
                "BLOCK_STATE");
    }

    static Pos pos(BlockPosition position) {
        if (position == null) throw new NullPointerException("position");
        return position instanceof Pos ? (Pos) position : new Pos(position.x(), position.y(), position.z());
    }

    /** Spec frames only: drops the Playtest frames above the caller. */
    static StackTraceElement[] origin() {
        StackTraceElement[] frames = new Throwable().getStackTrace();
        int start = 0;
        while (start < frames.length - 1 && frames[start].getClassName().startsWith("worldline.test.")) start++;
        return java.util.Arrays.copyOfRange(frames, start, frames.length);
    }
}
