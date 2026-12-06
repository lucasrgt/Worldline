import java.nio.file.Path;
import java.util.Arrays;
import net.minecraft.src.Chunk;
import net.minecraft.src.ChunkProviderLoadOrGenerate;
import net.minecraft.src.SaveHandler;
import net.minecraft.src.TileEntityMobSpawner;
import net.minecraft.src.TileEntitySign;
import net.minecraft.src.World;
import net.minecraft.src.WorldInfo;
import net.minecraft.src.WorldProvider;

/** Mapped-twin world creation, chunk preloading, showcase edits, and weather/time setup. */
final class MappedRenderWorld {
  private MappedRenderWorld() {
  }

  static World loadWorld(Path runDir, RenderScene scene) {
    int dim = "nether".equals(scene.worldMode) ? -1 : 0;
    SaveHandler save = new SaveHandler(runDir.toFile(), "world", false);
    WorldProvider provider = WorldProvider.getProviderForDimension(dim);
    World world = new World(save, "world", provider, scene.seed);
    world.difficultySetting = 2;
    world.setAllowedMobSpawns(false, false);
    world.getWorldInfo().setSpawn(0, 64, 0);
    if (world.getIChunkProvider() instanceof ChunkProviderLoadOrGenerate) {
      // changeWorld:1304-1309 centres it on the player
      ((ChunkProviderLoadOrGenerate) world.getIChunkProvider())
          .setCurrentChunkOver((int) scene.camX >> 4, (int) scene.camZ >> 4);
    }
    int centerCx = (int) Math.floor(scene.camX) >> 4;
    int centerCz = (int) Math.floor(scene.camZ) >> 4;
    int halo = scene.preload + 1;
    for (int cx = centerCx - halo; cx <= centerCx + halo; cx++) {
      for (int cz = centerCz - halo; cz <= centerCz + halo; cz++) {
        world.getChunkFromChunkCoords(cx, cz);
        drainLighting(world);
      }
    }
    if ("flat".equals(scene.worldMode)) {
      flattenChunks(world, centerCx, centerCz, halo);
    }
    return world;
  }

  static void applyEdits(World world, RenderScene scene) {
    for (RenderScene.FillOp op : scene.fills) {
      int minX = Math.min(op.x1(), op.x2());
      int maxX = Math.max(op.x1(), op.x2());
      int minY = Math.min(op.y1(), op.y2());
      int maxY = Math.max(op.y1(), op.y2());
      int minZ = Math.min(op.z1(), op.z2());
      int maxZ = Math.max(op.z1(), op.z2());
      for (int x = minX; x <= maxX; x++) {
        for (int z = minZ; z <= maxZ; z++) {
          for (int y = minY; y <= maxY; y++) {
            world.setBlockAndMetadata(x, y, z, op.blockId(), op.meta());
          }
        }
      }
    }
    for (RenderScene.BlockOp op : scene.blocks) {
      world.setBlockAndMetadata(op.x(), op.y(), op.z(), op.blockId(), op.meta());
    }
    for (RenderScene.SignOp op : scene.signs) {
      int id = op.wall() ? 68 : 63;
      world.setBlockAndMetadata(op.x(), op.y(), op.z(), id, op.meta());
      TileEntitySign sign = (TileEntitySign) world.getBlockTileEntity(op.x(), op.y(), op.z());
      if (sign != null) {
        System.arraycopy(op.lines(), 0, sign.signText, 0, 4);
      }
    }
    for (RenderScene.SpawnerOp op : scene.spawners) {
      world.setBlockAndMetadata(op.x(), op.y(), op.z(), 52, 0);
      TileEntityMobSpawner spawner =
          (TileEntityMobSpawner) world.getBlockTileEntity(op.x(), op.y(), op.z());
      if (spawner != null) {
        spawner.setMobID(op.mobId());
      }
    }
    drainLighting(world);
  }

  static void applyTimeAndWeather(World world, RenderScene scene) {
    WorldInfo info = world.getWorldInfo();
    info.setWorldTime(scene.time);
    boolean raining = "rain".equals(scene.weather) || "thunder".equals(scene.weather);
    boolean thundering = "thunder".equals(scene.weather);
    info.setRaining(raining);
    info.setRainTime(raining ? 24000 : 120000);
    info.setThundering(thundering);
    info.setThunderTime(thundering ? 24000 : 120000);
    float rainVal = raining ? 1.0F : 0.0F;
    float thunderVal = thundering ? 1.0F : 0.0F;
    RenderReflect.setFloat(world, World.class, "prevRainingStrength", rainVal);
    RenderReflect.setFloat(world, World.class, "rainingStrength", rainVal);
    RenderReflect.setFloat(world, World.class, "prevThunderingStrength", thunderVal);
    RenderReflect.setFloat(world, World.class, "thunderingStrength", thunderVal);
    world.calculateInitialSkylight();
    drainLighting(world);
  }

  private static void flattenChunks(World world, int centerCx, int centerCz, int halo) {
    world.loadedEntityList.clear();
    world.loadedTileEntityList.clear();
    for (int cx = centerCx - halo; cx <= centerCx + halo; cx++) {
      for (int cz = centerCz - halo; cz <= centerCz + halo; cz++) {
        Chunk chunk = world.getChunkFromChunkCoords(cx, cz);
        Arrays.fill(chunk.blocks, (byte) 0);
        Arrays.fill(chunk.data.data, (byte) 0);
        Arrays.fill(chunk.skylightMap.data, (byte) 0);
        Arrays.fill(chunk.blocklightMap.data, (byte) 0);
        chunk.chunkTileEntityMap.clear();
        for (int s = 0; s < chunk.entities.length; s++) {
          chunk.entities[s].clear();
        }
        for (int lx = 0; lx < 16; lx++) {
          for (int lz = 0; lz < 16; lz++) {
            int col = (lx << 11) | (lz << 7);
            chunk.blocks[col] = 7;
            for (int y = 1; y <= 59; y++) {
              chunk.blocks[col + y] = 1;
            }
            for (int y = 60; y <= 62; y++) {
              chunk.blocks[col + y] = 3;
            }
            chunk.blocks[col + 63] = 2;
          }
        }
        chunk.isTerrainPopulated = true;
      }
    }
    for (int cx = centerCx - halo; cx <= centerCx + halo; cx++) {
      for (int cz = centerCz - halo; cz <= centerCz + halo; cz++) {
        world.getChunkFromChunkCoords(cx, cz).func_1024_c();
      }
    }
    drainLighting(world);
  }

  private static void drainLighting(World world) {
    int limit = 200_000;
    while (world.updatingLighting() && --limit > 0) {
      // Drain all queued sky/block lighting updates deterministically.
    }
  }
}
