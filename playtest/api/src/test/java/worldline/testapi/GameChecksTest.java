package worldline.testapi;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.GameBody;
import org.lazuria.playtest.GameCaseBuilder;
import org.lazuria.playtest.GameContext;
import org.lazuria.playtest.TestContext;
import org.lazuria.playtest.TestHook;
import org.lazuria.playtest.WorldlineAssertionError;
import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.AutomatedMinecraftRuntime;
import worldline.api.BlockPosition;
import worldline.api.BlockState;
import worldline.api.GameEntity;
import worldline.api.GamePlayer;
import worldline.api.GameWorld;
import worldline.api.ItemCensus;
import worldline.api.RuntimeState;
import worldline.api.WorldSource;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Expect.expectAtEnd;
import static org.lazuria.playtest.Expect.given;
import static org.lazuria.playtest.Expect.softly;
import static org.lazuria.playtest.Playtest.game;
import static org.lazuria.playtest.Playtest.pos;

/** When checks run, wait and fail, against a world whose blocks turn from stone to glass at tick 5 and to air at 8. */
public final class GameChecksTest {
    private GameChecksTest() {}

    public static void main(String[] arguments) throws Exception {
        waiting();
        atTheEnd();
        many();
        System.out.println("GameChecksTest passed");
    }

    private static void waiting() throws Exception {
        passes(ctx -> {
            expect(block(ctx)).toBe(Blocks.GLASS).within(9);
            require(ctx.ticks() == 5, "within stops at the tick that passes");
            expect(block(ctx)).toBe(Blocks.GLASS).throughout(2);
            require(ctx.ticks() == 7, "throughout runs all its ticks");
            expect(() -> ctx.ticks()).toBe(9).within(2);
        });
        fails(ctx -> expect(block(ctx)).toBe(Blocks.AIR).within(3),
                "did not pass within 3 ticks: block at (0, 0, 0) is not b1.7.3:air at tick 3");
        fails(ctx -> expect(block(ctx)).toBe(Blocks.STONE).because("glass breaks").throughout(6),
                "broke at tick 5 of 6: block at (0, 0, 0) is not b1.7.3:stone at tick 5, because glass breaks");
        fails(ctx -> expect(() -> ctx.ticks()).notToEqual(0).within(3),
                "a check that something is not there cannot wait: use throughout(3)");
        fails(ctx -> {
            expect(block(ctx)).toBe(Blocks.GLASS);
            require(false, "the check before this line failed first");
        }, "block at (0, 0, 0) is not b1.7.3:glass at tick 0");
        passes(ctx -> expect(block(ctx)).toPassThrough(Blocks.STONE, Blocks.GLASS, Blocks.AIR).within(20));
        fails(ctx -> expect(block(ctx)).toPassThrough(Blocks.STONE, Blocks.AIR).within(20),
                "block at (0, 0, 0) left the states at tick 5");
        WorldlineAssertionError stuck = fails(ctx -> expect(block(ctx))
                .toPassThrough(Blocks.STONE, Blocks.GLASS, Blocks.AIR).within(6), null);
        require(stuck.received().equals("b1.7.3:stone at tick 0, b1.7.3:glass at tick 5, then not b1.7.3:air"),
                stuck.received());
        run(game().autoTick(), ctx -> {
            expect(block(ctx)).toBe(Blocks.GLASS);
            expect(block(ctx)).toBe(Blocks.AIR);
            require(ctx.ticks() == 8, "auto-tick waits for each check: " + ctx.ticks());
        });
        fails(game().autoTick(), ctx -> expect(block(ctx)).toBe(Blocks.GLASS).now(),
                "block at (0, 0, 0) is not b1.7.3:glass at tick 0");
        fails(ctx -> ctx.sequence().idle(2).waitUntil(() -> expect(block(ctx)).toBe(Blocks.AIR), 4),
                "step 2 (waitUntil) did not pass within 4 ticks: block at (0, 0, 0) is not b1.7.3:air at tick 6");
        fails(ctx -> ctx.onEachTick(() -> ctx.tick()), null, false);
    }

    private static void atTheEnd() throws Exception {
        passes(ctx -> {
            expectAtEnd(block(ctx)).toBe(Blocks.AIR);
            ctx.tick(8);
        });
        fails(ctx -> expectAtEnd(block(ctx)).toBe(Blocks.AIR), "block at (0, 0, 0) is not b1.7.3:air at tick 0");
        fails(ctx -> {
            ctx.onEachTick(() -> expect(block(ctx)).toBe(Blocks.STONE));
            ctx.tick(300);
        }, "onEachTick broke at tick 5: block at (0, 0, 0) is not b1.7.3:stone at tick 5");
        fails(ctx -> given(ctx.region(pos(0, 0, 0), pos(1, 0, 2))).isAll(Blocks.AIR),
                "Setup failed: region (0, 0, 0) to"
                + " (1, 0, 2) is not all b1.7.3:air: expected b1.7.3:air, was 6 of 6 blocks differ: (0, 0, 0)"
                + " b1.7.3:stone [1:0], (1, 0, 0) b1.7.3:stone [1:0], (0, 0, 1) b1.7.3:stone [1:0], (1, 0, 1)"
                + " b1.7.3:stone [1:0], (0, 0, 2) b1.7.3:stone [1:0], (1, 0, 2) b1.7.3:stone [1:0]");
    }

    private static void many() throws Exception {
        WorldlineAssertionError soft = fails(ctx -> softly(s -> {
            s.expect(1 + 1).toBe(3);
            s.expect(block(ctx)).toBe(Blocks.STONE);
            s.expect(block(ctx)).toBe(Blocks.GLASS);
        }), null);
        require(soft.getMessage().startsWith("2 of 3 soft assertions failed\n   1) values are not equal\n")
                && soft.getMessage().contains("Source  GameChecksTest.java:"), soft.getMessage());
        passes(ctx -> expect(block(ctx)).toChange().from(Blocks.STONE).to(Blocks.GLASS).when(() -> ctx.tick(5)));
        fails(ctx -> expect(block(ctx)).toChange().when(() -> ctx.tick(4)), "value did not change");
        List<Integer> numbers = java.util.Arrays.asList(4, 5);
        expect(numbers).toContainExactly(4, 5).toContain(5).extracting(value -> value + 1)
                .toAllMatch(value -> value > 4);
        try { expect(numbers).toAllMatch(value -> value == 4); }
        catch (WorldlineAssertionError failure) {
            require(failure.received().equals("element 2 of 2: 5"), failure.received());
            return;
        }
        throw new AssertionError("toAllMatch passed");
    }

    private static BlockAt block(GameContext ctx) { return ctx.block(0, 0, 0); }

    private static void passes(GameBody body) throws Exception { run(game(), body); }

    private static void run(GameCaseBuilder game, GameBody body) throws Exception {
        game.run(body).run(new Context());
    }

    private static WorldlineAssertionError fails(GameBody body, String message) throws Exception {
        return fails(game(), body, message);
    }

    private static void fails(GameBody body, String message, boolean ticked) throws Exception {
        try { run(game(), ctx -> { body.run(ctx); ctx.tick(); }); }
        catch (IllegalStateException failure) {
            require(failure.getMessage().endsWith("a check cannot tick the game"), failure.getMessage());
            return;
        }
        throw new AssertionError("a rule ticked the game");
    }

    private static WorldlineAssertionError fails(GameCaseBuilder game, GameBody body, String message) throws Exception {
        try { run(game, body); }
        catch (WorldlineAssertionError | IllegalStateException failure) {
            require(message == null || message.equals(failure.getMessage()), failure.getMessage());
            require(failure.getStackTrace()[0].getFileName().equals("GameChecksTest.java")
                    || message != null && message.startsWith("a check"), "failure source");
            return failure instanceof WorldlineAssertionError ? (WorldlineAssertionError) failure : null;
        }
        throw new AssertionError("expected: " + message);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class World implements AutomatedMinecraftRuntime, GameWorld {
        private int ticks;

        @Override public void tick() { ticks++; }
        @Override public BlockState block(BlockPosition position) {
            return new BlockState(ticks < 5 ? 1 : ticks < 8 ? 20 : 0, 0);
        }
        @Override public GameWorld world() { return this; }
        @Override public boolean setBlock(BlockPosition position, BlockState state) { return true; }
        @Override public long time() { return ticks; }
        @Override public List<GameEntity> entities() { return Collections.unmodifiableList(new ArrayList<>()); }
        @Override public ItemCensus items() { return ItemCensus.empty(); }
        @Override public ItemCensus blocks() { return ItemCensus.empty(); }
        @Override public GamePlayer player() { throw new UnsupportedOperationException(); }
        @Override public void bootHeadless() {}
        @Override public void loadWorld(WorldSource source) {}
        @Override public RuntimeState state() { return RuntimeState.WORLD_LOADED; }
        @Override public void close() {}
    }

    private static final class Context implements TestContext {
        private final World world = new World();

        @Override public AutomatedMinecraftRuntime runtime() { return world; }
        @Override public long seed() { return 1; }
        @Override public int attempt() { return 1; }
        @Override public Path artifactDirectory() { throw new UnsupportedOperationException(); }
        @Override public void attach(String name, byte[] bytes) {}
        @Override public void skip(String reason) {}
        @Override public void step(String name, TestAction action) throws Exception { action.run(this); }
        @Override public void onFinished(TestHook hook) {}
        @Override public void onFailed(TestHook hook) {}
    }
}
