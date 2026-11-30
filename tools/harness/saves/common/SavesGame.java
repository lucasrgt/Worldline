import java.io.File;
import java.util.Map;

/**
 * Name-independent boundary between the save-oracle cases and either Beta 1.7.3 server twin
 * (RetroMCP-mapped classes or the untouched official obfuscated server JAR).
 */
interface SavesGame {
  int OVERWORLD = 0;
  int NETHER = -1;

  void create(File runDirectory, long worldSeed, boolean withNether);

  int[] spawnPoint(int dimension);

  void preloadChunk(int dimension, int chunkX, int chunkZ);

  void drainLighting(int dimension);

  void setWorldTime(int dimension, long time);

  long worldTime(int dimension);

  void setBlock(int dimension, int x, int y, int z, int blockId, int meta);

  void setChestSlot(int dimension, int x, int y, int z, int slot, int itemId, int count, int dmg);

  void configureFurnace(int dimension, int x, int y, int z, int burnTime, int currentBurnTime,
      int cookTime);

  void setFurnaceSlot(int dimension, int x, int y, int z, int slot, int itemId, int count, int dmg);

  void configureSign(int dimension, int x, int y, int z, String[] lines);

  void configureSpawner(int dimension, int x, int y, int z, String mobId, int delay);

  void setDispenserSlot(int dimension, int x, int y, int z, int slot, int itemId, int count,
      int dmg);

  void configureNoteBlock(int dimension, int x, int y, int z, byte note);

  void configureJukebox(int dimension, int x, int y, int z, int recordId);

  void spawnDroppedItem(int dimension, double x, double y, double z, int itemId, int count,
      int damage, int age, int pickupDelay);

  void spawnArrow(int dimension, double x, double y, double z, double mx, double my, double mz,
      boolean playerPickup, int shake);

  void spawnMinecart(int dimension, double x, double y, double z, int type, int fuel,
      double pushX, double pushZ, int[][] cargoSlots);

  void spawnMob(int dimension, String entityName, double x, double y, double z, float yaw,
      int health, boolean saddled);

  void createAndLoginPlayer(String username, double x, double y, double z, float yaw, float pitch,
      double mx, double my, double mz, int health, float fallDistance, int[] bedSpawn,
      int[][] mainSlots, int[][] armorSlots);

  void reloadAndLoginPlayer(String username);

  void tick(boolean withNether);

  void queueChunkUnload(int dimension, int chunkX, int chunkZ);

  boolean chunkLoaded(int dimension, int chunkX, int chunkZ);

  void markChunkModified(int dimension, int chunkX, int chunkZ);

  void savePlayers();

  void saveDimension(int dimension, boolean fullSave);

  void closeRegionFiles();

  Map<String, String> randomRoles();

  int entityId(Object entity);

  int blockId(Object block);
}
