import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * Name-independent interface implemented once against the RetroMCP mapped server and once against
 * the untouched official Beta 1.7.3 server JAR.
 */
interface TerrainGame {
  /** Creates the unstarted MinecraftServer and WorldServer for the target seed and dimension. */
  void create(long seed, int dimension, File directory);

  /** Creates a fresh Overworld + Nether pair exactly as MinecraftServer.initWorld does. */
  void createRealStart(long seed, File directory);

  /** Loads one chunk via ChunkProviderServer.loadChunk and drains all queued lighting updates. */
  void loadAndLight(int cx, int cz);

  /** Loads one chunk and drains lighting for dimension index (0 = Overworld, 1 = Nether). */
  void loadAndLight(int dimIndex, int cx, int cz);

  /** Reads raw chunk arrays and populated flag for an already-loaded chunk. */
  ChunkData chunk(int cx, int cz);

  /** Returns spawn coordinates {x, y, z} for dimension index (0 = Overworld, 1 = Nether). */
  int[] spawnPoint(int dimIndex);

  /** Returns every chunk currently held by ChunkProviderServer for dimension index. */
  List<ChunkData> loadedChunks(int dimIndex);

  /** Evaluates the 16x16 biome names (lx outer 0..15, lz inner 0..15) via WorldChunkManager. */
  String[] biomes(int cx, int cz);

  /** Evaluates the 16x16 biome names for dimension index (0 = Overworld, 1 = Nether). */
  String[] biomes(int dimIndex, int cx, int cz);

  /** Maps declaring class internal names to TerrainRandom roles. */
  Map<String, String> randomRoles();

  int entityId(Object entity);

  int blockId(Object block);

  final class ChunkData {
    final int cx;
    final int cz;
    final byte[] blocks;
    final byte[] meta;
    final byte[] skylight;
    final byte[] blocklight;
    final byte[] height;
    final boolean populated;

    ChunkData(int cx, int cz, byte[] blocks, byte[] meta, byte[] skylight,
        byte[] blocklight, byte[] height, boolean populated) {
      this.cx = cx;
      this.cz = cz;
      this.blocks = blocks;
      this.meta = meta;
      this.skylight = skylight;
      this.blocklight = blocklight;
      this.height = height;
      this.populated = populated;
    }
  }
}
