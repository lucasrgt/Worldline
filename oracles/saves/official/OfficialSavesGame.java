import java.io.File;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;

/**
 * Official-JAR twin of MappedSavesGame against the untouched Beta 1.7.3 dedicated server JAR.
 * Every obfuscated symbol matches RetroMCP conf/mappings.tiny.
 */
final class OfficialSavesGame implements SavesGame {
  private MinecraftServer server;
  private dp overworld; // WorldServer
  private dp nether; // WorldServerMulti

  @Override
  public void create(File runDirectory, long worldSeed) {
    gg.a(); // StatList.func_27092_a: MinecraftServer.main offset 0, which runs Block and Item <clinit>
    server = new MinecraftServer();
    SavesSeeds.writeObject(server, MinecraftServer.class, "p", new mc(server)); // commandHandler
    server.d = new ky(new File(runDirectory, "server.properties")); // propertyManagerObj
    // MinecraftServer.startServer (offsets 106-200) and initWorld read these from server.properties
    // (the cases set none of them, so they keep their defaults)
    server.d.a("server-ip", ""); // getStringProperty
    server.l = server.d.a("online-mode", true); // onlineMode, getBooleanProperty
    server.m = server.d.a("spawn-animals", true); // spawnPeacefulMobs
    server.n = server.d.a("pvp", true); // pvpOn
    server.o = server.d.a("allow-flight", false); // allowFlight
    server.d.a("server-port", 25565); // getIntProperty
    boolean monsters = server.d.a("spawn-monsters", true);
    server.c = OfficialSavesNet.createListenSink(server); // networkServer
    server.f = new fc(server); // configManager
    server.k[0] = new nl(server, 0); // entityTracker
    server.k[1] = new nl(server, -1);
    server.e = new dp[2]; // worldMngr
    ie saveHandler = new ie(runDirectory, "world", true); // SaveOldDir
    overworld = new dp(server, saveHandler, "world", 0, worldSeed);
    server.e[0] = overworld;
    overworld.a(new dm(server, overworld)); // addWorldAccess(WorldManager)
    overworld.q = monsters ? 1 : 0; // difficultySetting
    overworld.a(monsters, server.m); // setAllowedSpawnTypes
    server.f.a(server.e); // setPlayerManager
    nether = new eg(server, saveHandler, "world", -1, worldSeed, overworld); // WorldServerMulti
    server.e[1] = nether;
    nether.a(new dm(server, nether));
    nether.q = monsters ? 1 : 0;
    nether.a(monsters, server.m);
    server.f.a(server.e);
  }

  private dp world(int dimension) {
    dp target = dimension == NETHER ? nether : overworld;
    if (target == null) {
      throw new IllegalStateException("dimension not initialized: " + dimension);
    }
    return target;
  }

  @Override
  public int[] spawnPoint(int dimension) {
    ay spawn = world(dimension).n(); // getSpawnPoint
    return new int[] {spawn.a, spawn.b, spawn.c};
  }

  @Override
  public void preloadChunk(int dimension, int chunkX, int chunkZ) {
    world(dimension).C.c(chunkX, chunkZ); // chunkProviderServer.loadChunk
    drainLighting(dimension);
  }

  @Override
  public void drainLighting(int dimension) {
    dp w = world(dimension);
    while (w.f()) { // func_6156_d
    }
  }

  @Override
  public void setWorldTime(int dimension, long time) {
    for (dp value : server.e) // the console "time set": every world, pending ticks shifted
      value.b(time); // func_32005_b
  }

  @Override
  public long worldTime(int dimension) {
    return world(dimension).m(); // getWorldTime
  }

  @Override
  public void setBlock(int dimension, int x, int y, int z, int blockId, int meta) {
    world(dimension).b(x, y, z, blockId, meta); // setBlockAndMetadataWithNotify
  }

  @Override
  public void setChestSlot(int dim, int x, int y, int z, int slot, int itemId, int count, int dmg) {
    OfficialSavesWorldOps.setChestSlot(world(dim), x, y, z, slot, itemId, count, dmg);
  }

  @Override
  public void configureFurnace(int dim, int x, int y, int z, int burnTime, int currentBurnTime,
      int cookTime) {
    OfficialSavesWorldOps.configureFurnace(world(dim), x, y, z, burnTime, currentBurnTime,
        cookTime);
  }

  @Override
  public void setFurnaceSlot(int dim, int x, int y, int z, int slot, int itemId, int count,
      int dmg) {
    OfficialSavesWorldOps.setFurnaceSlot(world(dim), x, y, z, slot, itemId, count, dmg);
  }

  @Override
  public void configureSign(int dim, int x, int y, int z, String[] lines) {
    OfficialSavesWorldOps.configureSign(world(dim), x, y, z, lines);
  }

  @Override
  public void configureSpawner(int dim, int x, int y, int z, String mobId, int delay) {
    OfficialSavesWorldOps.configureSpawner(world(dim), x, y, z, mobId, delay);
  }

  @Override
  public void setDispenserSlot(int dim, int x, int y, int z, int slot, int itemId, int count,
      int dmg) {
    OfficialSavesWorldOps.setDispenserSlot(world(dim), x, y, z, slot, itemId, count, dmg);
  }

  @Override
  public void configureNoteBlock(int dim, int x, int y, int z, byte note) {
    OfficialSavesWorldOps.configureNoteBlock(world(dim), x, y, z, note);
  }

  @Override
  public void configureJukebox(int dim, int x, int y, int z, int recordId) {
    OfficialSavesWorldOps.configureJukebox(world(dim), x, y, z, recordId);
  }

  @Override
  public void spawnDroppedItem(int dim, double x, double y, double z, int itemId, int count,
      int damage, int age, int pickupDelay) {
    OfficialSavesWorldOps.spawnDroppedItem(world(dim), x, y, z, itemId, count, damage, age,
        pickupDelay);
  }

  @Override
  public void spawnArrow(int dim, double x, double y, double z, double mx, double my, double mz,
      boolean playerPickup, int shake) {
    OfficialSavesWorldOps.spawnArrow(world(dim), x, y, z, mx, my, mz, playerPickup, shake);
  }

  @Override
  public void spawnMinecart(int dim, double x, double y, double z, int type, int fuel,
      double pushX, double pushZ, int[][] cargoSlots) {
    OfficialSavesWorldOps.spawnMinecart(world(dim), x, y, z, type, fuel, pushX, pushZ, cargoSlots);
  }

  @Override
  public void spawnMob(int dim, String entityName, double x, double y, double z, float yaw,
      int health, boolean saddled) {
    OfficialSavesWorldOps.spawnMob(world(dim), entityName, x, y, z, yaw, health, saddled);
  }

  @Override
  public void createAndLoginPlayer(String username, double x, double y, double z, float yaw,
      float pitch, double mx, double my, double mz, int health, float fallDistance, int[] bedSpawn,
      int[][] mainSlots, int[][] armorSlots) {
    OfficialSavesWorldOps.createAndLoginPlayer(server, overworld, username, x, y, z, yaw, pitch,
        mx, my, mz, health, fallDistance, bedSpawn, mainSlots, armorSlots);
  }

  @Override
  public void reloadAndLoginPlayer(String username) {
    OfficialSavesWorldOps.reloadAndLoginPlayer(server, overworld, username);
  }

  @Override
  public void logoutPlayer(String username) {
    OfficialSavesWorldOps.logoutPlayer(server, username);
  }

  @Override
  public void tickServer() {
    SavesSeeds.invokeNoArg(server, MinecraftServer.class, "h"); // doTick
  }

  @Override
  public void queueChunkUnload(int dimension, int chunkX, int chunkZ) {
    world(dimension).C.d(chunkX, chunkZ); // func_374_c
  }

  @Override
  public boolean chunkLoaded(int dimension, int chunkX, int chunkZ) {
    return world(dimension).C.a(chunkX, chunkZ); // chunkExists
  }

  @Override
  public void markChunkModified(int dimension, int chunkX, int chunkZ) {
    world(dimension).C.b(chunkX, chunkZ).f(); // provideChunk.setChunkModified
  }

  @Override
  public void runSaveAll() {
    server.a("save-all", server); // addCommand
    tickServer(); // the console command runs in doTick's commandLineParser
  }

  @Override
  public void stopServer() {
    server.a("stop", server); // addCommand
    tickServer(); // the console command runs in doTick's commandLineParser
    SavesSeeds.invokeNoArg(server, MinecraftServer.class, "g"); // stopServer
  }

  @Override
  public Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<>();
    roles.put("dj", "world"); // World
    roles.put("lq", "entity"); // Entity
    roles.put("e", "block"); // BlockChest
    roles.put("lz", "block"); // BlockFurnace
    roles.put("pa", "block"); // BlockDispenser
    roles.put("ej", "item"); // Item
    roles.put("ak", "tile"); // TileEntityDispenser
    roles.put("kh", "explosion"); // Explosion
    return roles;
  }

  @Override
  public int entityId(Object entity) {
    return ((lq) entity).aG;
  }

  @Override
  public int blockId(Object block) {
    return ((na) block).bn; // Block.blockID
  }

  @Override public int blockIdAt(int dim, int x, int y, int z) {
    return world(dim).a(x, y, z);
  }
  @Override public void configureNoteBlockEx(int dim, int x, int y, int z, byte n, boolean pr) {
    OfficialSavesGapOps.configureNoteBlockEx(world(dim), x, y, z, n, pr);
  }
  @Override public void placeMovingPistonB173(int dim, int x, int y, int z, int bid, int meta,
      int facing, boolean ext, boolean head, float prog) {
    OfficialSavesGapOps.placeMovingPiston(world(dim), x, y, z, bid, meta, facing, ext, head, prog);
  }
  @Override public void createAndLoginPlayerEx(int dim, String user, double x, double y, double z,
      float yaw, float pitch, int hp, int fire, int air, float fall, boolean sleep, int timer,
      int[] bed, int[][] main, int[][] armor) {
    OfficialSavesGapOps.createAndLoginPlayerEx(server, world(dim), dim, user, x, y, z, yaw, pitch,
        hp, fire, air, fall, sleep, timer, bed, main, armor);
  }
  @Override public void reloadAndLoginPlayerEx(String user) {
    OfficialSavesGapOps.reloadAndLoginPlayerEx(server, overworld, user);
  }
  @Override public void updatePlayerHealthAndFire(String user, int hp, int fire) {
    OfficialSavesGapOps.updatePlayerHealthAndFire(server, user, hp, fire);
  }
  @Override public String inspectPlayer(String user) {
    return OfficialSavesInspectOps.inspectPlayer(server, user);
  }
  @Override public String inspectTileEntity(int dim, int x, int y, int z) {
    return OfficialSavesInspectOps.inspectTileEntity(world(dim), x, y, z);
  }
  @Override public long probeSaveFormatWorldTime(File runDir, String worldName) {
    return OfficialSavesGapOps.probeSaveFormatWorldTime(runDir, worldName);
  }
  @Override public void convertAlphaToMcRegion(File runDir) {
    OfficialSavesGapOps.convertAlphaToMcRegion(runDir);
  }
  @Override public String checkSessionLockGuard(boolean saveAll, boolean unload, int dim,
      int cx, int cz) {
    return OfficialSavesGapOps.checkSessionLockGuard(this, world(dim), saveAll, unload,
        dim, cx, cz);
  }
  @Override public int allocateMapId(int dim) {
    return world(dim).b("map");
  }
  @Override public void createAndUseMap(int dim, int id, int xc, int zc, byte md, byte sc,
      byte[] colors, String holder) {
    OfficialSavesGapOps.createAndUseMap(server, world(dim), id, xc, zc, md, sc, colors, holder);
  }
  @Override public String inspectMap(int dim, String mapName) {
    return OfficialSavesInspectOps.inspectMap(world(dim), mapName);
  }
  @Override public void markMapDirty(int dim, String mapName) {
    OfficialSavesGapOps.markMapDirty(world(dim), mapName);
  }
  @Override public void saveWorldInfoDirect(int dim) {
    OfficialSavesGapOps.saveWorldInfoDirect(world(dim));
  }
  @Override public String probeSaveEdgeFailures(File tmpDir) {
    return OfficialSavesGapOps.probeSaveEdgeFailures(server, overworld, tmpDir);
  }
  @Override public void useMapAndUpdate(int dim, int mapId, String user, int updates, int packets,
      boolean keepHeld) {
    OfficialSavesGapOps.useMapAndUpdate(server, world(dim), mapId, user, updates, packets,
        keepHeld);
  }
  @Override public SavesPersistExt persistExt() { return new OfficialSavesPersistOps(server); }
}
