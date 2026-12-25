package worldline.testapi;

import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Facing;
import org.lazuria.playtest.vanilla.Furnace;
import org.lazuria.playtest.vanilla.Items;
import worldline.api.AutomatedMinecraftRuntime;
import worldline.api.BlockPosition;
import worldline.api.BlockState;
import worldline.api.GameEntity;
import worldline.api.GamePlayer;
import worldline.api.GameWorld;
import worldline.api.ItemCensus;
import worldline.api.RemoteItemStack;
import worldline.api.RuntimeState;
import worldline.api.WorldSource;
import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.BlockExpectation;
import org.lazuria.playtest.GameBody;
import org.lazuria.playtest.Pos;
import org.lazuria.playtest.Stack;
import org.lazuria.playtest.TestCase;
import org.lazuria.playtest.TestContext;
import org.lazuria.playtest.TestHook;
import org.lazuria.playtest.TestObservation;
import org.lazuria.playtest.WorldlineAssertionError;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Expect.given;
import static org.lazuria.playtest.Playtest.game;
import static org.lazuria.playtest.Playtest.pos;

/** Pos, vanilla types, block handles, containers, tickTo and atTick against a scripted furnace world. */
public final class GameContextTest {
    private GameContextTest() {}

    public static void main(String[] arguments) throws Exception {
        names();
        Pos spot = pos(8, 65, 8);
        run(ctx -> { // a stick lights the furnace on tick 1 and burns out on tick 101
            require(ctx.block(8, 65, 8).state().legacyId() == 0, "block() places nothing");
            BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
            require(furnace.state().equals(new BlockState(61, 3)), "the game chose the facing");
            furnace.container().put(Furnace.FUEL, Items.STICK).put(Furnace.INPUT, Blocks.IRON_ORE, 4);
            require(Stack.of(Blocks.IRON_ORE, 4).equals(furnace.container().get(Furnace.INPUT)), "get");
            require("4 b1.7.3:iron_ore".equals(ctx.container(spot).get(0).toString()), "stack text");
            require("Furnace".equals(furnace.tileEntity().id()) && !furnace.above().tileEntity().exists(),
                    "tile entity");
            given(furnace).is(Blocks.FURNACE);
            expect(furnace).toBe(Blocks.FURNACE);
            ctx.tick();
            ctx.tickTo(100);
            ctx.tickTo(100);
            require(ctx.ticks() == 100, "tickTo the current tick does not tick");
            expect(furnace).toBe(Blocks.LIT_FURNACE);
            ctx.tick();
            expect(ctx.at(spot)).toBe(Blocks.FURNACE);
            require(ctx.ticks() == 101 && furnace.container().get(Furnace.FUEL) == null, "ticks and fuel");
            require(furnace.north().pos().equals(pos(8, 65, 7)) && furnace.east().pos().equals(pos(9, 65, 8))
                    && furnace.below().offset(0, 2, 0).pos().equals(pos(8, 66, 8))
                    && furnace.south().west().pos().equals(pos(7, 65, 9)), "offsets");
        }, 100);
        run(ctx -> {
            BlockAt west = ctx.place(Blocks.FURNACE).facing(Facing.WEST).at(spot);
            require(west.state().equals(new BlockState(61, 4)), "facing writes metadata");
            expectFailure(() -> ctx.place(Blocks.FURNACE).facing(Facing.UP), "b1.7.3:furnace has no facing UP");
            expectFailure(() -> ctx.place(Blocks.GLASS).facing(Facing.NORTH), "b1.7.3:glass has no facing NORTH");
        }, 100);
        WorldlineAssertionError late = fails(WorldlineAssertionError.class, ctx -> {
            BlockAt furnace = ctx.block(spot);
            furnace.set(Blocks.FURNACE).container().put(Furnace.FUEL, Items.STICK);
            ctx.tickTo(101);
            expect(furnace).toBe(Blocks.FURNACE);
        }, 101);
        require(late.getMessage().equals("block at (8, 65, 8) is not b1.7.3:furnace at tick 101")
                && late.expected().equals("b1.7.3:furnace")
                && late.received().equals("b1.7.3:lit_furnace [62:3]"), "failure text: " + late.getMessage());
        require(late.divergence().tick() == 101 && late.divergence().field().equals("block[8,65,8]"),
                "divergence");
        require(late.getStackTrace()[0].getFileName().equals("GameContextTest.java"), "failure source");
        IllegalStateException past = fails(IllegalStateException.class, ctx -> {
            ctx.tick(10);
            ctx.tickTo(5);
        }, 100);
        require(past.getMessage().equals("tick 5 is in the past; the test is at tick 10"), "past tick");
        deprecatedAtTick(spot);
        WorldlineAssertionError deferred = fails(WorldlineAssertionError.class,
                ctx -> expect(ctx.block(spot)).toBe(Blocks.STONE), 100);
        require(deferred.getMessage().endsWith("is not b1.7.3:stone at tick 0"), "check at body end");
        IllegalStateException setup = fails(IllegalStateException.class,
                ctx -> given(ctx.block(spot)).is(Blocks.STONE), 100);
        require(setup.getMessage().equals("Setup failed: block at (8, 65, 8) is not b1.7.3:stone at tick 0: "
                + "expected b1.7.3:stone, was b1.7.3:air [0:0]"),
                setup.getMessage());
        IllegalStateException none = fails(IllegalStateException.class,
                ctx -> ctx.block(spot).set(Blocks.STONE).container(), 100);
        require(none.getMessage().equals("no container at (8, 65, 8): found b1.7.3:stone"), none.getMessage());
        IllegalArgumentException chest = fails(IllegalArgumentException.class,
                ctx -> ctx.block(spot).set(Blocks.CHEST).container().put(Furnace.FUEL, Items.COAL), 100);
        require(chest.getMessage().equals("Furnace.FUEL belongs to b1.7.3:furnace, not b1.7.3:chest at (8, 65, 8)"),
                chest.getMessage());
        IllegalArgumentException range = fails(IllegalArgumentException.class,
                ctx -> ctx.block(spot).set(Blocks.FURNACE).container().put(3, Items.COAL), 100);
        require(range.getMessage().equals(
                "slot 3 is outside b1.7.3:furnace at (8, 65, 8), which has 3 slots"), range.getMessage());
        System.out.println("GameContextTest passed");
    }

    /** The deprecated atTick still works; reflection keeps the deprecation lint out of this test. */
    private static void deprecatedAtTick(Pos spot) throws Exception {
        run(ctx -> {
            ctx.place(Blocks.FURNACE).at(spot).container().put(Furnace.FUEL, Items.STICK);
            atTick(expect(ctx.block(spot)).toBe(Blocks.LIT_FURNACE), 100);
            atTick(expect(ctx.block(spot)).toBe(Blocks.FURNACE), 101);
        }, 100);
        IllegalStateException past = fails(IllegalStateException.class, ctx -> {
            ctx.tick(10);
            atTick(expect(ctx.block(spot)).toBe(Blocks.AIR), 5);
        }, 100);
        require(past.getMessage().equals("tick 5 is in the past; the test is at tick 10")
                && past.getStackTrace()[0].getFileName().equals("GameContextTest.java"), "atTick past tick");
    }

    private static void atTick(BlockExpectation check, int tick) throws Exception {
        try { BlockExpectation.class.getMethod("atTick", int.class).invoke(check, tick); }
        catch (java.lang.reflect.InvocationTargetException failure) {
            if (failure.getCause() instanceof RuntimeException) throw (RuntimeException) failure.getCause();
            throw failure;
        }
    }

    private static void names() {
        Pos spot = pos(8, 65, 8);
        require(spot.toString().equals("(8, 65, 8)") && spot.equals(new BlockPosition(8, 65, 8))
                && new BlockPosition(8, 65, 8).equals(spot), "Pos is a BlockPosition");
        require(Blocks.LIT_FURNACE.key().equals("b1.7.3:lit_furnace") && Blocks.FURNACE.legacyId() == 61
                && Items.STICK.legacyId() == 280 && Blocks.IRON_ORE.legacyId() == 15, "vanilla ids");
        require(Blocks.FURNACE.matches(new BlockState(61, 3)) && !Blocks.FURNACE.meta(2).matches(new BlockState(61, 3))
                && Blocks.FURNACE.meta(3).matches(new BlockState(61, 3)), "metadata matching");
        require(Blocks.describe(new BlockState(62, 3)).equals("b1.7.3:lit_furnace [62:3]")
                && Blocks.describe(new BlockState(200, 0)).equals("[200:0]"), "block text");
        require(Furnace.FUEL.index() == 1 && Furnace.INPUT.index() == 0 && Furnace.OUTPUT.index() == 2, "slots");
    }

    private static void run(GameBody body, int burn) throws Exception {
        TestCase test = game().seed(1).run(body);
        TestObservation.clear();
        test.run(new Context(new Runtime(burn)));
    }

    private static <T extends Throwable> T fails(Class<T> type, GameBody body, int burn) throws Exception {
        try { run(body, burn); }
        catch (Throwable failure) {
            if (type.isInstance(failure)) return type.cast(failure);
            throw new AssertionError("unexpected " + failure, failure);
        }
        throw new AssertionError("expected " + type.getSimpleName());
    }

    private static void expectFailure(Runnable action, String message) {
        try { action.run(); }
        catch (IllegalArgumentException failure) {
            require(message.equals(failure.getMessage()), failure.getMessage());
            return;
        }
        throw new AssertionError("expected: " + message);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    /** A furnace at (8, 65, 8): fuel lights it on the next tick and burns {@code burn} ticks. */
    private static final class Runtime implements AutomatedMinecraftRuntime, GameWorld {
        private final int burn;
        private final Map<Integer, RemoteItemStack> slots = new HashMap<>();
        private BlockState block = new BlockState(0, 0);
        private int left;

        Runtime(int burn) { this.burn = burn; }

        @Override public void tick() {
            if (left > 0 && --left == 0) block = new BlockState(61, block.metadata());
            if (left == 0 && furnace() && slots.get(1) != null) {
                slots.remove(1); left = burn; block = new BlockState(62, block.metadata());
            }
        }
        private boolean furnace() { return block.legacyId() == 61 || block.legacyId() == 62; }
        @Override public BlockState block(BlockPosition position) {
            return position.equals(pos(8, 65, 8)) ? block : new BlockState(0, 0);
        }
        @Override public boolean setBlock(BlockPosition position, BlockState state) {
            block = state.legacyId() == 61 ? new BlockState(61, 3) : state; slots.clear(); return true;
        }
        @Override public boolean setMetadata(BlockPosition position, int metadata) {
            block = new BlockState(block.legacyId(), metadata); return true;
        }
        @Override public int containerSize(BlockPosition position) {
            return block.legacyId() == 54 ? 27 : furnace() ? 3 : -1;
        }
        @Override public RemoteItemStack containerSlot(BlockPosition position, int slot) { return slots.get(slot); }
        @Override public String tileEntityId(BlockPosition position) {
            return position.equals(pos(8, 65, 8)) && containerSize(position) > 0 ? "Furnace" : null;
        }
        @Override public void setContainerSlot(BlockPosition position, int slot, RemoteItemStack stack) {
            slots.put(slot, stack);
        }
        @Override public long time() { return 0; }
        @Override public List<GameEntity> entities() { return Collections.emptyList(); }
        @Override public ItemCensus items() { return ItemCensus.empty(); }
        @Override public ItemCensus blocks() { return ItemCensus.empty(); }
        @Override public GameWorld world() { return this; }
        @Override public GamePlayer player() { throw new UnsupportedOperationException(); }
        @Override public void bootHeadless() {}
        @Override public void loadWorld(WorldSource source) {}
        @Override public RuntimeState state() { return RuntimeState.WORLD_LOADED; }
        @Override public void close() {}
    }

    private static final class Context implements TestContext {
        private final Runtime runtime;
        Context(Runtime runtime) { this.runtime = runtime; }
        @Override public long seed() { return 1; }
        @Override public int attempt() { return 1; }
        @Override public AutomatedMinecraftRuntime runtime() { return runtime; }
        @Override public Path artifactDirectory() { throw new UnsupportedOperationException(); }
        @Override public void attach(String name, byte[] bytes) {}
        @Override public void skip(String reason) {}
        @Override public void step(String name, TestAction action) throws Exception { action.run(this); }
        @Override public void onFinished(TestHook hook) {}
        @Override public void onFailed(TestHook hook) {}
    }
}
