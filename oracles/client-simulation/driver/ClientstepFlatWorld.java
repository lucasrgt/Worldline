package net.minecraft.src;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * Save handler for {@code world flat}: the vanilla on-disk SaveHandler, except that a surface
 * chunk missing from disk is built as a flat, already-populated chunk (bedrock 0, stone 1-59,
 * dirt 60-62, grass 63, sand at column 0,0 so the vanilla spawn search ends at once). Other
 * dimensions are generated normally.
 */
final class ClientstepFlatWorld implements ISaveHandler {
  private final ISaveHandler save;

  ClientstepFlatWorld(ISaveHandler save) {
    this.save = save;
  }

  public WorldInfo loadWorldInfo() {
    return save.loadWorldInfo();
  }

  public void func_22150_b() {
    save.func_22150_b();
  }

  public IChunkLoader getChunkLoader(WorldProvider provider) {
    IChunkLoader loader = save.getChunkLoader(provider);
    return provider.worldType == 0 ? new FlatLoader(loader) : loader;
  }

  @SuppressWarnings("rawtypes")
  public void saveWorldInfoAndPlayer(WorldInfo info, List players) {
    save.saveWorldInfoAndPlayer(info, players);
  }

  public void saveWorldInfo(WorldInfo info) {
    save.saveWorldInfo(info);
  }

  public File func_28113_a(String name) {
    return save.func_28113_a(name);
  }

  /**
   * The save format of a {@code world flat} script: the vanilla McRegion format, whose save
   * handlers build missing surface chunks flat. Minecraft.startWorld and GuiSelectWorld load the
   * world through it exactly as through the vanilla converter.
   */
  static final class Saves extends SaveConverterMcRegion {
    Saves(File directory) {
      super(directory);
    }

    @Override
    public ISaveHandler getSaveLoader(String name, boolean flag) {
      return new ClientstepFlatWorld(super.getSaveLoader(name, flag));
    }
  }

  private static final class FlatLoader implements IChunkLoader {
    private final IChunkLoader loader;

    FlatLoader(IChunkLoader loader) {
      this.loader = loader;
    }

    public Chunk loadChunk(World world, int cx, int cz) throws IOException {
      Chunk chunk = loader.loadChunk(world, cx, cz);
      if (chunk != null)
        return chunk;
      byte[] blocks = new byte[32768];
      for (int x = 0; x < 16; x++)
        for (int z = 0; z < 16; z++)
          for (int y = 0; y <= 63; y++) {
            int id = y == 0 ? Block.bedrock.blockID : y < 60 ? Block.stone.blockID
                : y < 63 ? Block.dirt.blockID : cx == 0 && cz == 0 && x == 0 && z == 0
                ? Block.sand.blockID : Block.grass.blockID;
            blocks[x << 11 | z << 7 | y] = (byte) id;
          }
      chunk = ClientstepLoaderHooks.flatChunk(world, blocks, cx, cz);
      chunk.isTerrainPopulated = true;
      chunk.func_1024_c();
      return chunk;
    }

    public void saveChunk(World world, Chunk chunk) throws IOException {
      loader.saveChunk(world, chunk);
    }

    public void saveExtraChunkData(World world, Chunk chunk) throws IOException {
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
