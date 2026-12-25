package worldline.testapi;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Items;
import worldline.api.AutomatedMinecraftRuntime;
import worldline.api.BlockPosition;
import worldline.api.BlockState;
import worldline.api.GameEntity;
import worldline.api.GamePlayer;
import worldline.api.GamePosition;
import worldline.api.GameWorld;
import worldline.api.ItemCensus;
import worldline.api.RemoteItemStack;
import worldline.api.RuntimeState;
import worldline.api.WorldSource;
import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.GameBody;
import org.lazuria.playtest.TestCase;
import org.lazuria.playtest.TestContext;
import org.lazuria.playtest.TestHook;
import org.lazuria.playtest.WorldlineAssertionError;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.block;
import static org.lazuria.playtest.Playtest.game;
import static org.lazuria.playtest.Playtest.item;

/** Mod keys, breaking, drops, item spawns and the player against a scripted world. */
public final class GameWorldActionsTest {
    private GameWorldActionsTest() {}

    public static void main(String[] arguments) throws Exception {
        expectThrown(() -> block("examplemod:ruby_block").legacyId(),
                "WLTEST E2101: no promoted mapping for examplemod:ruby_block");
        World world = run(ctx -> {
            require(block("examplemod:ruby_block").state().equals(new BlockState(200, 0))
                    && item("examplemod:ruby").legacyId() == 2000
                    && item("examplemod:ruby_block").legacyId() == 200, "mod keys resolve in the body");
            expectThrown(() -> item("examplemod:emerald"),
                    "WLTEST E2101: no promoted mapping or loaded mod key for examplemod:emerald");
            BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
            expect(ruby).toBe(block("examplemod:ruby_block"));
            ruby.breakWith(Items.IRON_PICKAXE);
            expect(ruby).toBe(Blocks.AIR);
            expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby"));
            require(ctx.droppedItems().count(item("examplemod:ruby")) == 1, "one ruby dropped");
            ctx.player().moveTo(8, 65, 10);
            ctx.spawnItem(item("examplemod:ruby")).count(2).at(8, 65, 10);
            ctx.tick();
            expect(ctx.player().inventory()).contains(item("examplemod:ruby"), 3);
            expectThrown(() -> ruby.breakByHand(), "no block to break at (8, 65, 8)");
        });
        require(world.tool == 257 && world.player.at.y() == 66.62 && world.player.at.x() == 8.5
                && world.spawnedAt.y() == 65.5, "tool, feet and item positions");
        try {
            run(ctx -> expect(ctx.player().inventory()).contains(Items.COAL));
            throw new AssertionError("empty inventory passed");
        } catch (WorldlineAssertionError failure) {
            require(failure.getMessage().equals("inventory has too few b1.7.3:coal")
                    && failure.received().equals("0 (empty inventory)"), failure.getMessage());
        }
        GameInputCases.run();
        System.out.println("GameWorldActionsTest passed");
    }

    private static World run(GameBody body) throws Exception {
        TestCase test = game().run(body);
        require("ticked".equals(test.runtimeOptions().get("player")), "game() ticks the player");
        World world = new World();
        test.run(new Context(world));
        return world;
    }

    private static void expectThrown(Runnable action, String message) {
        try { action.run(); }
        catch (RuntimeException failure) {
            require(message.equals(failure.getMessage()), failure.getMessage());
            return;
        }
        throw new AssertionError("expected: " + message);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    /** One block cell; ruby drops 2000; spawned items reach the player's inventory on the next tick. */
    private static final class World implements AutomatedMinecraftRuntime, GameWorld {
        final Player player = new Player();
        final List<RemoteItemStack> drops = new ArrayList<>();
        BlockState block = new BlockState(0, 0);
        GamePosition spawnedAt;
        int tool = -1;

        @Override public int blockId(String key) { return key.equals("examplemod:ruby_block") ? 200 : -1; }
        @Override public int itemId(String key) { return key.equals("examplemod:ruby") ? 2000 : -1; }
        @Override public BlockState block(BlockPosition position) { return block; }
        @Override public boolean setBlock(BlockPosition position, BlockState state) { block = state; return true; }
        @Override public boolean breakBlock(BlockPosition position, int toolItemId) {
            if (block.legacyId() == 0) return false;
            tool = toolItemId;
            if (block.legacyId() == 200) drops.add(new RemoteItemStack(2000, 1, 0));
            block = new BlockState(0, 0);
            return true;
        }
        @Override public List<RemoteItemStack> droppedItems() { return new ArrayList<>(drops); }
        @Override public GameEntity spawnItem(RemoteItemStack stack, GamePosition position) {
            spawnedAt = position; drops.add(stack); return null;
        }
        @Override public void tick() {
            for (RemoteItemStack stack : drops) player.items = player.items.plus(stack.legacyId(), stack.count());
            drops.clear();
        }
        @Override public long time() { return 0; }
        @Override public List<GameEntity> entities() { return Collections.emptyList(); }
        @Override public ItemCensus items() { return ItemCensus.empty(); }
        @Override public ItemCensus blocks() { return ItemCensus.empty(); }
        @Override public GameWorld world() { return this; }
        @Override public GamePlayer player() { return player; }
        @Override public void bootHeadless() {}
        @Override public void loadWorld(WorldSource source) {}
        @Override public RuntimeState state() { return RuntimeState.WORLD_LOADED; }
        @Override public void close() {}
    }

    private static final class Player implements GamePlayer {
        GamePosition at = new GamePosition(0, 0, 0);
        ItemCensus items = ItemCensus.empty();
        @Override public double eyeHeight() { return 1.62; }
        @Override public void teleport(GamePosition position) { at = position; }
        @Override public GamePosition position() { return at; }
        @Override public ItemCensus items() { return items; }
        @Override public String username() { return "test"; }
        @Override public int health() { return 20; }
        @Override public int selectedHotbarSlot() { return 0; }
        @Override public void selectHotbarSlot(int slot) {}
        @Override public int id() { return 1; }
        @Override public String type() { return "player"; }
        @Override public boolean alive() { return true; }
    }

    private static final class Context implements TestContext {
        private final World world;
        Context(World world) { this.world = world; }
        @Override public long seed() { return 1; }
        @Override public int attempt() { return 1; }
        @Override public AutomatedMinecraftRuntime runtime() { return world; }
        @Override public Path artifactDirectory() { throw new UnsupportedOperationException(); }
        @Override public void attach(String name, byte[] bytes) {}
        @Override public void skip(String reason) {}
        @Override public void step(String name, TestAction action) throws Exception { action.run(this); }
        @Override public void onFinished(TestHook hook) {}
        @Override public void onFailed(TestHook hook) {}
    }
}
