package worldline.testkit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.lazuria.playtest.TestRuntimeProvider;
import org.lazuria.playtest.TestRuntimeRequest;
import org.lazuria.playtest.TestRuntimeSession;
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

/**
 * Worlds that hold what is written to them and a clock, and nothing else. The block {@code examplemod:pump} is a
 * machine with six slots and the saved numbers {@code water} and {@code energy}.
 */
final class BuildingRuntimeProvider implements TestRuntimeProvider {
    int opened, closed;

    @Override public String runtimeId() { return "b1.7.3"; }

    @Override public TestRuntimeSession open(TestRuntimeRequest request) {
        opened++;
        World world = new World();
        return new TestRuntimeSession() {
            @Override public AutomatedMinecraftRuntime runtime() { return world; }
            @Override public void close() { closed++; }
        };
    }

    private static final class World implements AutomatedMinecraftRuntime, GameWorld {
        private final Map<BlockPosition, BlockState> blocks = new HashMap<>();
        private final Map<String, RemoteItemStack> items = new HashMap<>();
        private final Map<String, Map<String, Object>> data = new HashMap<>();
        private final GamePlayer player = new Player();
        private long time;

        @Override public void bootHeadless() {}
        @Override public void loadWorld(WorldSource source) {}
        @Override public void tick() { time++; }
        @Override public RuntimeState state() { return RuntimeState.WORLD_LOADED; }
        @Override public GameWorld world() { return this; }
        @Override public GamePlayer player() { return player; }
        @Override public void close() {}

        @Override public int blockId(String key) {
            return key.equals("examplemod:pump") ? 200 : key.equals("examplemod:lamp") ? 201 : -1;
        }
        @Override public List<String> modNames() { return Arrays.asList("examplemod:lamp", "examplemod:pump"); }
        @Override public long time() { return time; }
        @Override public void setTime(long value) { time = value; }
        @Override public BlockState block(BlockPosition at) { return blocks.getOrDefault(at, new BlockState(0, 0)); }
        @Override public boolean setBlock(BlockPosition at, BlockState state) {
            return !state.equals(blocks.put(at, state));
        }
        @Override public List<BlockPosition> build(Map<BlockPosition, BlockState> structure) {
            blocks.putAll(structure);
            return Collections.emptyList();
        }
        @Override public List<BlockPosition> blocksOutside(BlockPosition low, BlockPosition high) {
            List<BlockPosition> found = new ArrayList<>();
            for (BlockPosition at : blocks.keySet())
                if (at.x() < low.x() || at.y() < low.y() || at.z() < low.z()
                        || at.x() > high.x() || at.y() > high.y() || at.z() > high.z()) found.add(at);
            return found;
        }
        @Override public int containerSize(BlockPosition at) { return block(at).legacyId() == 200 ? 6 : -1; }
        @Override public RemoteItemStack containerSlot(BlockPosition at, int slot) {
            return items.get(at + "#" + slot);
        }
        @Override public void setContainerSlot(BlockPosition at, int slot, RemoteItemStack stack) {
            items.put(at + "#" + slot, stack);
        }
        @Override public String tileEntityId(BlockPosition at) { return containerSize(at) < 0 ? null : "Pump"; }
        @Override public Map<String, Object> savedData(BlockPosition at) {
            if (containerSize(at) < 0) return null;
            return data.computeIfAbsent(at.toString(), key -> new TreeMap<>(Map.of("water", 0, "energy", 0)));
        }
        @Override public boolean setSavedData(BlockPosition at, Map<String, Object> values) {
            savedData(at).putAll(values);
            return true;
        }
        @Override public List<GameEntity> entities() { return Collections.emptyList(); }
        @Override public ItemCensus items() { return ItemCensus.empty(); }
        @Override public ItemCensus blocks() { return ItemCensus.empty(); }
    }

    private static final class Player implements GamePlayer {
        @Override public int id() { return 1; }
        @Override public String type() { return "player"; }
        @Override public String username() { return "Player"; }
        @Override public GamePosition position() { return new GamePosition(8, 64, 8); }
        @Override public void teleport(GamePosition position) {}
        @Override public boolean alive() { return true; }
        @Override public int health() { return 20; }
        @Override public int selectedHotbarSlot() { return 0; }
        @Override public void selectHotbarSlot(int slot) {}
        @Override public ItemCensus items() { return ItemCensus.empty(); }
    }
}
