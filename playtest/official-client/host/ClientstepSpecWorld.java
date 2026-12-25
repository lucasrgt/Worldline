package net.minecraft.src;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The world a test starts in: flat stone up to y 64 over bedrock, as in the controlled client of the
 * adapter, or the terrain of the seed, on the save folder the loader opened. What a test changes is saved there, so the world can be
 * opened again; the end of the test writes nothing more.
 */
final class ClientstepSpecWorld implements ISaveHandler {
  private static final int STONE_TOP = 64;
  private final WorldInfo info;
  private final Set<String> written = new HashSet<String>();
  private final boolean generated;
  private ISaveHandler save;
  private boolean over;
  private boolean reopened;

  ClientstepSpecWorld(ISaveHandler save, long seed, String name, boolean generated) {
    this.save = save;
    this.generated = generated;
    info = new WorldInfo(seed, name);
    if (generated)
      info.setSpawn(0, STONE_TOP, 0);
    else
      info.setSpawn(8, STONE_TOP + 1, 8);
  }

  /** The same world on the save folder opened again: the loader reads level.dat and the saved chunks. */
  ClientstepSpecWorld reopened(ISaveHandler folder) {
    save = folder;
    reopened = true;
    return this;
  }

  /** The test is over: the game may leave the world without writing its chunks. */
  void end() {
    over = true;
  }

  public WorldInfo loadWorldInfo() {
    return reopened ? save.loadWorldInfo() : info;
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

  private final class Surface implements IChunkLoader {
    private final IChunkLoader loader;

    Surface(IChunkLoader loader) {
      this.loader = loader;
    }

    public Chunk loadChunk(World world, int cx, int cz) throws IOException {
      if (written.contains(cx + "/" + cz))
        return loader.loadChunk(world, cx, cz);
      if (generated)
        return null; // the game generates it from the seed
      byte[] blocks = new byte[32768];
      for (int column = 0; column < 256; column++)
        for (int y = 0; y <= STONE_TOP; y++)
          blocks[column << 7 | y] = (byte) (y == 0 ? Block.bedrock.blockID : Block.stone.blockID);
      Chunk chunk = ClientstepLoaderHooks.flatChunk(world, blocks, cx, cz);
      chunk.isTerrainPopulated = true;
      chunk.func_1024_c();
      chunk.isModified = false;
      return chunk;
    }

    public void saveChunk(World world, Chunk chunk) throws IOException {
      if (over)
        return;
      loader.saveChunk(world, chunk);
      written.add(chunk.xPosition + "/" + chunk.zPosition);
    }

    public void saveExtraChunkData(World world, Chunk chunk) throws IOException {
      if (!over)
        loader.saveExtraChunkData(world, chunk);
    }

    public void func_814_a() {
      loader.func_814_a();
    }

    public void saveExtraData() {
      loader.saveExtraData();
    }
  }
}
