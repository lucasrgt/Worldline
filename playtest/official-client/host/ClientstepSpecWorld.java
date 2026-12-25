package net.minecraft.src;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * The world a test starts in: flat stone up to y 64 over bedrock, as in the controlled client of the
 * adapter, on the save folder the loader opened. Nothing of the surface is read from disk or written.
 */
final class ClientstepSpecWorld implements ISaveHandler {
  private static final int STONE_TOP = 64;
  private final ISaveHandler save;
  private final WorldInfo info;

  ClientstepSpecWorld(ISaveHandler save, long seed, String name) {
    this.save = save;
    info = new WorldInfo(seed, name);
    info.setSpawn(8, STONE_TOP + 1, 8);
  }

  public WorldInfo loadWorldInfo() {
    return info;
  }

  public void func_22150_b() {
    save.func_22150_b();
  }

  public IChunkLoader getChunkLoader(WorldProvider provider) {
    IChunkLoader loader = save.getChunkLoader(provider);
    return provider.worldType == 0 ? new Surface(loader) : loader;
  }

  public void saveWorldInfoAndPlayer(WorldInfo value, List players) {
    save.saveWorldInfoAndPlayer(value, players);
  }

  public void saveWorldInfo(WorldInfo value) {
    save.saveWorldInfo(value);
  }

  public File func_28113_a(String name) {
    return save.func_28113_a(name);
  }

  private static final class Surface implements IChunkLoader {
    private final IChunkLoader loader;

    Surface(IChunkLoader loader) {
      this.loader = loader;
    }

    public Chunk loadChunk(World world, int cx, int cz) {
      byte[] blocks = new byte[32768];
      for (int column = 0; column < 256; column++)
        for (int y = 0; y <= STONE_TOP; y++)
          blocks[column << 7 | y] = (byte) (y == 0 ? Block.bedrock.blockID : Block.stone.blockID);
      Chunk chunk = ClientstepLoaderHooks.flatChunk(world, blocks, cx, cz);
      chunk.isTerrainPopulated = true;
      chunk.neverSave = true;
      chunk.func_1024_c();
      return chunk;
    }

    public void saveChunk(World world, Chunk chunk) {
      // the chunks of a test last as long as the test
    }

    public void saveExtraChunkData(World world, Chunk chunk) {
      // nothing follows a chunk that is not written
    }

    public void func_814_a() {
      loader.func_814_a();
    }

    public void saveExtraData() {
      loader.saveExtraData();
    }
  }
}
