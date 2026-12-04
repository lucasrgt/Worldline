import java.io.File;
import java.util.Map;

/**
 * Name-independent boundary between the save-oracle cases and either server twin (RetroMCP-mapped
 * classes or the untouched official obfuscated server JAR) for Beta 1.7.3 and Minecraft 1.2.5.
 */
interface SavesGame {
  int OVERWORLD = 0;
  int NETHER = -1;
  int END = 1;

  void create(File runDirectory, long worldSeed);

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

  void logoutPlayer(String username);

  void tickServer();

  void queueChunkUnload(int dimension, int chunkX, int chunkZ);

  boolean chunkLoaded(int dimension, int chunkX, int chunkZ);

  void markChunkModified(int dimension, int chunkX, int chunkZ);

  void runSaveAll();

  void stopServer();

  Map<String, String> randomRoles();

  int entityId(Object entity);

  int blockId(Object block);

  default boolean is125() {
    return false;
  }

  default void configureBrewingStand(int dim, int x, int y, int z, int brewTime) {
    throw new UnsupportedOperationException("1.2.5 only");
  }

  default void setBrewingSlot(int dim, int x, int y, int z, int slot, int itemId, int count,
      int dmg) {
    throw new UnsupportedOperationException("1.2.5 only");
  }

  default void placeMovingPiston(int dim, int x, int y, int z, int storedBlockId, int storedMeta,
      int facing, boolean extending, boolean renderHead, float progress) {
    throw new UnsupportedOperationException("1.2.5 only");
  }

  default void scheduleBlockTick(int dim, int x, int y, int z, int blockId, int delay) {
    throw new UnsupportedOperationException("1.2.5 only");
  }

  default void setChestSlotEnchanted(int dim, int x, int y, int z, int slot, int itemId,
      int count, int dmg, int[][] enchants) {
    throw new UnsupportedOperationException("1.2.5 only");
  }

  default void spawnDroppedItemEnchanted(int dim, double x, double y, double z, int itemId,
      int count, int dmg, int age, int pickupDelay, int[][] enchants) {
    throw new UnsupportedOperationException("1.2.5 only");
  }

  default void spawn125Entity(int dim, String entityName, double x, double y, double z, float yaw,
      int health, int variant, String owner) {
    throw new UnsupportedOperationException("1.2.5 only");
  }

  default void configure125Player(String username, int foodLevel, float saturation,
      float exhaustion, int foodTimer, int xpLevel, int xpTotal, float xpProgress, int gameType,
      boolean allowFly, boolean flying, int[][] mainEnchants, int[][] potions) {
    throw new UnsupportedOperationException("1.2.5 only");
  }

  default void createMapData(int dim, int xCenter, int zCenter, byte mapDim, byte scale,
      byte[] colors) {
    throw new UnsupportedOperationException("1.2.5 only");
  }

  default void reloadMapData(int dim, String mapName) {
    throw new UnsupportedOperationException("1.2.5 only");
  }

  default void convertMcRegionToAnvil(File runDirectory) {
    throw new UnsupportedOperationException("1.2.5 only");
  }

  default void drainIo() {
  }

  default int blockIdAt(int dim, int x, int y, int z) {
    throw new UnsupportedOperationException("b1.7.3 gap op");
  }

  default void configureNoteBlockEx(int dim, int x, int y, int z, byte note, boolean prevRed) {
    throw new UnsupportedOperationException("b1.7.3 gap op");
  }

  default void placeMovingPistonB173(int dim, int x, int y, int z, int blockId, int meta,
      int facing, boolean extending, boolean renderHead, float progress) {
    throw new UnsupportedOperationException("b1.7.3 gap op");
  }

  default void createAndLoginPlayerEx(int dim, String username, double x, double y, double z,
      float yaw, float pitch, int health, int fire, int air, float fallDistance,
      boolean sleeping, int sleepTimer, int[] bedSpawn, int[][] mainSlots, int[][] armorSlots) {
    throw new UnsupportedOperationException("b1.7.3 gap op");
  }

  default void reloadAndLoginPlayerEx(String username) {
    throw new UnsupportedOperationException("b1.7.3 gap op");
  }

  default void updatePlayerHealthAndFire(String username, int health, int fire) {
    throw new UnsupportedOperationException("b1.7.3 gap op");
  }

  default String inspectPlayer(String username) {
    throw new UnsupportedOperationException("b1.7.3 gap op");
  }

  default String inspectTileEntity(int dim, int x, int y, int z) {
    throw new UnsupportedOperationException("b1.7.3 gap op");
  }

  default long probeSaveFormatWorldTime(File runDir, String worldName) {
    throw new UnsupportedOperationException("b1.7.3 gap op");
  }

  default void convertAlphaToMcRegion(File runDir) {
    throw new UnsupportedOperationException("b1.7.3 gap op");
  }

  default String checkSessionLockGuard(boolean viaSaveAll, boolean viaUnload, int dim,
      int cx, int cz) {
    throw new UnsupportedOperationException("b1.7.3 gap op");
  }

  default int allocateMapId(int dim) {
    throw new UnsupportedOperationException("b1.7.3 gap op");
  }

  default void createAndUseMap(int dim, int mapId, int xCenter, int zCenter, byte mapDim,
      byte scale, byte[] colors, String holderUsername) {
    throw new UnsupportedOperationException("b1.7.3 gap op");
  }

  default String inspectMap(int dim, String mapName) {
    throw new UnsupportedOperationException("b1.7.3 gap op");
  }

  default void markMapDirty(int dim, String mapName) {
    throw new UnsupportedOperationException("b1.7.3 gap op");
  }

  default void saveWorldInfoDirect(int dim) {
    throw new UnsupportedOperationException("saves gap op");
  }

  default String probeSaveEdgeFailures(File tmpDir) {
    throw new UnsupportedOperationException("saves gap op");
  }

  default void useMapAndUpdate(int dim, int mapId, String username, int updates, int packets,
      boolean keepHeld) {
    throw new UnsupportedOperationException("saves gap op");
  }

  default void triggerChunkQueueOverlap(int dim, int startCx, int count, int cz) {
  }

  default void convertMcRegionEdge(File runDir) {
    throw new UnsupportedOperationException("1.2.5 only");
  }

  default SavesPersistExt persistExt() {
    throw new UnsupportedOperationException("persist ext");
  }
}
