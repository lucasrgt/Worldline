import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * Name-independent interface implemented against RetroMCP mapped server classes and untouched
 * official server JARs for both Beta 1.7.3 and Minecraft 1.2.5.
 */
interface TerrainGame {
  /** Game version identifier: {@code "b1.7.3"} or {@code "1.2.5"}. */
  String gameId();

  /** Creates the unstarted MinecraftServer and WorldServer for the target seed and dimension. */
  void create(long seed, int dimension, String worldType, File directory);

  /** Creates fresh multi-dimension worlds exactly as MinecraftServer.initWorld does. */
  void createRealStart(long seed, File directory);

  /** Dimension IDs preloaded and recorded during real-start mode, in dimIndex order. */
  int[] realStartDims();

  /** Loads one chunk via ChunkProviderServer.loadChunk and drains all queued lighting updates. */
  void loadAndLight(int cx, int cz);

  /** Loads one chunk and drains lighting for dimension index. */
  void loadAndLight(int dimIndex, int cx, int cz);

  /** Reads raw chunk arrays and populated flag for an already-loaded chunk. */
  ChunkData chunk(int cx, int cz);

  /** Returns spawn coordinates {x, y, z} for dimension index. */
  int[] spawnPoint(int dimIndex);

  /** Returns every chunk currently held by ChunkProviderServer for dimension index. */
  List<ChunkData> loadedChunks(int dimIndex);

  /** Evaluates the 16x16 biome names via WorldChunkManager (used by Beta 1.7.3). */
  String[] biomes(int cx, int cz);

  /** Evaluates the 16x16 biome names for dimension index (used by Beta 1.7.3). */
  String[] biomes(int dimIndex, int cx, int cz);

  /** Evaluates 256 biome IDs from WorldChunkManager for Anvil cross-check (1.2.5). */
  byte[] biomeIds(int dimIndex, int cx, int cz);

  /** Resolves a biome ID byte to its biomeName (used by 1.2.5 biome summary). */
  String biomeNameForId(int id);

  /** Drains any asynchronous chunk I/O thread before exit (no-op for Beta 1.7.3). */
  void drainIo();

  /** Maps declaring class internal names to TerrainRandom roles. */
  Map<String, String> randomRoles();

  int entityId(Object entity);

  int blockId(Object block);

  /** Optional digest of worldgen entities in a loaded chunk; null when unsupported. */
  default String chunkEntities(int dimIndex, int cx, int cz) throws Exception {
    return null;
  }

  final class ChunkData {
    final int cx;
    final int cz;
    final boolean anvil;
    final int sectionMask;
    final byte[] blocks;
    final byte[] add;
    final byte[] meta;
    final byte[] skylight;
    final byte[] blocklight;
    final byte[] height;
    final byte[] biomeBytes;
    final boolean populated;

    /** Beta 1.7.3 McRegion chunk planes (height 128). */
    ChunkData(int cx, int cz, byte[] blocks, byte[] meta, byte[] skylight,
        byte[] blocklight, byte[] height, boolean populated) {
      this.cx = cx;
      this.cz = cz;
      this.anvil = false;
      this.sectionMask = 0;
      this.blocks = blocks;
      this.add = null;
      this.meta = meta;
      this.skylight = skylight;
      this.blocklight = blocklight;
      this.height = height;
      this.biomeBytes = null;
      this.populated = populated;
    }

    /** Minecraft 1.2.5 Anvil chunk planes (height 256 across 16 sections + 256-byte Biomes). */
    ChunkData(int cx, int cz, int sectionMask, byte[] blocks, byte[] add, byte[] meta,
        byte[] skylight, byte[] blocklight, byte[] height, byte[] biomeBytes, boolean populated) {
      this.cx = cx;
      this.cz = cz;
      this.anvil = true;
      this.sectionMask = sectionMask;
      this.blocks = blocks;
      this.add = add;
      this.meta = meta;
      this.skylight = skylight;
      this.blocklight = blocklight;
      this.height = height;
      this.biomeBytes = biomeBytes;
      this.populated = populated;
    }
  }
}
