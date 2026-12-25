package net.minecraft.src;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import worldline.b173.B173Terrain;

/**
 * The world a test starts in: flat stone up to y 64 over bedrock, as in the controlled client of the
 * adapter, the terrain of the seed, or air around one block of bedrock, on the save folder the loader
 * opened. What a test changes is saved there, so the world can be opened again; the end of the test
 * writes nothing more.
 */
final class ClientstepSpecWorld implements ISaveHandler {
  private static final int STONE_TOP = 64;
  private static final int GROUND = 8;
  private final WorldInfo info;
  private final Set<String> written = new HashSet<String>();
  private final B173Terrain terrain;
  private ISaveHandler save;
  private boolean over;
  private boolean reopened;

  ClientstepSpecWorld(ISaveHandler save, long seed, String name, B173Terrain terrain) {
    this.save = save;
    this.terrain = terrain;
    info = new WorldInfo(seed, name);
    if (terrain == B173Terrain.GENERATED)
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
      if (terrain == B173Terrain.GENERATED)
        return null; // the game generates it from the seed
      byte[] blocks = new byte[32768];
      if (terrain == B173Terrain.EMPTY && cx == 0 && cz == 0)
        blocks[GROUND << 11 | GROUND << 7 | STONE_TOP] = (byte) Block.bedrock.blockID;
      for (int column = 0; terrain == B173Terrain.FLAT && column < 256; column++)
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
