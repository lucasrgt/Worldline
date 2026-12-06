package net.minecraft.src;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;

/**
 * Anvil save handler for {@code world flat} in Minecraft 1.2.5: the vanilla {@code AnvilSaveHandler},
 * except that ungenerated Overworld chunks are synthesized flat
 * (bedrock y=0, stone 1..59, dirt 60..62, grass 63, sand at (0,0), plains biome, full skylight).
 * Nether and End generate normally.
 */
final class ClientstepFlatWorld extends AnvilSaveHandler {
  ClientstepFlatWorld(File saves, String name, boolean players) {
    super(saves, name, players);
  }

  @Override
  public IChunkLoader getChunkLoader(WorldProvider provider) {
    IChunkLoader loader = super.getChunkLoader(provider);
    return provider.worldType == 0 ? new FlatLoader(loader) : loader;
  }

  /**
   * The save format of a {@code world flat} script: the vanilla Anvil format, whose save handlers
   * build missing surface chunks flat. Minecraft.startWorld and GuiSelectWorld load the world
   * through it exactly as through the vanilla converter (AnvilSaveConverter.getSaveLoader).
   */
  static final class Saves extends AnvilSaveConverter {
    private final File directory;

    Saves(File directory) {
      super(directory);
      this.directory = directory;
    }

    @Override
    public ISaveHandler getSaveLoader(String name, boolean players) {
      return new ClientstepFlatWorld(directory, name, players);
    }
  }

  private static final class FlatLoader implements IChunkLoader {
    private final IChunkLoader loader;

    FlatLoader(IChunkLoader loader) {
      this.loader = loader;
    }

    public Chunk loadChunk(World world, int cx, int cz) throws IOException {
      Chunk chunk = loader.loadChunk(world, cx, cz);
      if (chunk != null) {
        return chunk;
      }
      byte[] blocks = new byte[32768];
      for (int x = 0; x < 16; x++) {
        for (int z = 0; z < 16; z++) {
          for (int y = 0; y <= 63; y++) {
            int id = y == 0 ? Block.bedrock.blockID
                : y < 60 ? Block.stone.blockID
                : y < 63 ? Block.dirt.blockID
                : cx == 0 && cz == 0 && x == 0 && z == 0 ? Block.sand.blockID
                : Block.grass.blockID;
            blocks[x << 11 | z << 7 | y] = (byte) id;
          }
        }
      }
      chunk = new Chunk(world, blocks, cx, cz);
      Arrays.fill(chunk.getBiomeArray(), (byte) BiomeGenBase.plains.biomeID);
      chunk.isTerrainPopulated = true;
      chunk.generateSkylightMap();
      return chunk;
    }

    public void saveChunk(World world, Chunk chunk) throws IOException {
      loader.saveChunk(world, chunk);
    }

    public void saveExtraChunkData(World world, Chunk chunk) throws IOException {
      loader.saveExtraChunkData(world, chunk);
    }

    public void chunkTick() {
      loader.chunkTick();
    }

    public void saveExtraData() {
      loader.saveExtraData();
    }
  }
}
