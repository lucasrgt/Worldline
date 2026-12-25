package worldline.b173;

import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.src.World;
import worldline.api.BlockPosition;
import worldline.api.BlockState;
import worldline.api.GameWorld;

/** The half of {@link B173World} that puts a world as a test wants to find it. */
abstract class B173WorldSetup implements GameWorld {
    abstract Minecraft client();

    final World world() { return client().theWorld; }

    @Override public void setTime(long time) { B173Conditions.time(world(), time); }

    @Override public void setWeather(boolean rain, boolean thunder) {
        B173Conditions.weather(world(), rain, thunder);
    }

    @Override public void setDifficulty(int difficulty) { B173Conditions.difficulty(client(), difficulty); }

    @Override public BlockPosition spawnPoint() { return B173Conditions.spawnPoint(world()); }

    @Override public void setSpawnPoint(BlockPosition position) {
        require(position); B173Conditions.spawnPoint(world(), position);
    }

    @Override public List<BlockPosition> build(Map<BlockPosition, BlockState> blocks) {
        return B173Structures.build(world(), blocks);
    }

    @Override public boolean setSavedData(BlockPosition position, Map<String, Object> data) {
        require(position); return B173Containers.setSavedData(world(), position, data);
    }

    @Override public List<BlockPosition> blocksOutside(BlockPosition low, BlockPosition high) {
        require(low); require(high); return B173Structures.outside(world(), low, high);
    }

    static void require(BlockPosition position) {
        if (position == null) throw new NullPointerException("position");
    }
}
