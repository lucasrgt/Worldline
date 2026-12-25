package worldline.b173;

import net.minecraft.client.Minecraft;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.World;
import net.minecraft.src.WorldInfo;
import worldline.api.BlockPosition;

/** Time, weather, difficulty and spawn point of a world, as if it had been saved with them. */
final class B173Conditions {
    private static final String THUNDER = "@f:net/minecraft/src/World:thunderingStrength";
    private static final String LAST_THUNDER = "@f:net/minecraft/src/World:prevThunderingStrength";
    private static final int HARDEST = 3;

    private B173Conditions() {}

    static void time(World world, long time) {
        if (time < 0) throw new IllegalArgumentException("the time must not be negative");
        world.setWorldTime(time);
        world.calculateInitialSkylight();
    }

    /** Full strength at once, as in a world that was left in the rain; the game never changes it back. */
    static void weather(World world, boolean rain, boolean thunder) {
        if (thunder && !rain) throw new IllegalArgumentException("Beta thunders only while it rains");
        WorldInfo info = world.getWorldInfo();
        info.setRaining(rain); info.setRainTime(Integer.MAX_VALUE);
        info.setThundering(thunder); info.setThunderTime(Integer.MAX_VALUE);
        world.func_27158_h(rain ? 1.0F : 0.0F);
        B173Reflect.setFloat(World.class, THUNDER, world, thunder ? 1.0F : 0.0F);
        B173Reflect.setFloat(World.class, LAST_THUNDER, world, thunder ? 1.0F : 0.0F);
        world.calculateInitialSkylight();
    }

    static void difficulty(Minecraft client, int difficulty) {
        if (difficulty < 0 || difficulty > HARDEST) throw new IllegalArgumentException("difficulty must be 0..3");
        client.gameSettings.difficulty = difficulty;
        client.theWorld.difficultySetting = difficulty;
    }

    static BlockPosition spawnPoint(World world) {
        ChunkCoordinates at = world.getSpawnPoint();
        return new BlockPosition(at.x, at.y, at.z);
    }

    static void spawnPoint(World world, BlockPosition at) {
        world.setSpawnPoint(new ChunkCoordinates(at.x(), at.y(), at.z()));
    }
}
