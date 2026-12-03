import java.io.File;
import java.util.Map;
import net.minecraft.server.MinecraftServer;

/**
 * Official-JAR twin of MappedSaves125Game against the untouched Minecraft 1.2.5 dedicated server
 * JAR. Every obfuscated symbol matches RetroMCP conf/mappings.tiny.
 */
final class OfficialSaves125Game implements SavesGame {
  private MinecraftServer server;
  private gp overworld; // WorldServer
  private gp nether; // WorldServerMulti
  private gp end; // WorldServerMulti

  @Override
  public boolean is125() {
    return true;
  }

  @Override
  public void create(File runDirectory, long worldSeed) {
    ky.a();
    server = new MinecraftServer();
    gp[] dims = OfficialSaves125SetupOps.createWorlds(server, runDirectory, worldSeed);
    overworld = dims[0];
    nether = dims[1];
    end = dims[2];
  }

  private gp world(int dimension) {
    gp target = dimension == NETHER ? nether : (dimension == END ? end : overworld);
    if (target == null) {
      throw new IllegalStateException("dimension not initialized: " + dimension);
    }
    return target;
  }

  @Override
  public int[] spawnPoint(int dimension) {
    cf spawn = world(dimension).p(); // getSpawnPoint
    return new int[] {spawn.a, spawn.b, spawn.c};
  }

  @Override
  public void preloadChunk(int dimension, int chunkX, int chunkZ) {
    world(dimension).G.c(chunkX, chunkZ); // chunkProviderServer.loadChunk
    drainLighting(dimension);
  }

  @Override
  public void drainLighting(int dimension) {
    gp w = world(dimension);
    while (w.z()) { // updatingLighting
    }
  }

  @Override
  public void setWorldTime(int dimension, long time) {
    for (gp value : server.e) // the console "time set": every world, pending ticks shifted
      value.b(time); // advanceTime
  }

  @Override
  public long worldTime(int dimension) {
    return world(dimension).o(); // getWorldTime
  }

  @Override
  public void setBlock(int dimension, int x, int y, int z, int blockId, int meta) {
    world(dimension).b(x, y, z, blockId, meta); // setBlockAndMetadataWithNotify
  }

  @Override
  public void scheduleBlockTick(int dimension, int x, int y, int z, int blockId, int delay) {
    world(dimension).c(x, y, z, blockId, delay); // scheduleBlockUpdate
  }

  @Override
  public void setChestSlot(int d, int x, int y, int z, int s, int id, int c, int dmg) {
    OfficialSaves125WorldOps.setChestSlot(world(d), x, y, z, s, id, c, dmg, null);
  }

  @Override
  public void setChestSlotEnchanted(int d, int x, int y, int z, int s, int id, int c, int dmg,
      int[][] enchants) {
    OfficialSaves125WorldOps.setChestSlot(world(d), x, y, z, s, id, c, dmg, enchants);
  }

  @Override
  public void configureFurnace(int d, int x, int y, int z, int burn, int curBurn, int cook) {
    OfficialSaves125WorldOps.configureFurnace(world(d), x, y, z, burn, curBurn, cook);
  }

  @Override
  public void setFurnaceSlot(int d, int x, int y, int z, int s, int id, int c, int dmg) {
    OfficialSaves125WorldOps.setFurnaceSlot(world(d), x, y, z, s, id, c, dmg);
  }

  @Override
  public void configureSign(int d, int x, int y, int z, String[] lines) {
    OfficialSaves125WorldOps.configureSign(world(d), x, y, z, lines);
  }

  @Override
  public void configureSpawner(int d, int x, int y, int z, String mobId, int delay) {
    OfficialSaves125WorldOps.configureSpawner(world(d), x, y, z, mobId, delay);
  }

  @Override
  public void setDispenserSlot(int d, int x, int y, int z, int s, int id, int c, int dmg) {
    OfficialSaves125WorldOps.setDispenserSlot(world(d), x, y, z, s, id, c, dmg);
  }

  @Override
  public void configureNoteBlock(int d, int x, int y, int z, byte note) {
    OfficialSaves125WorldOps.configureNoteBlock(world(d), x, y, z, note);
  }

  @Override
  public void configureJukebox(int d, int x, int y, int z, int recordId) {
    OfficialSaves125WorldOps.configureJukebox(world(d), x, y, z, recordId);
  }

  @Override
  public void configureBrewingStand(int d, int x, int y, int z, int brewTime) {
    OfficialSaves125WorldOps.configureBrewingStand(world(d), x, y, z, brewTime);
  }

  @Override
  public void setBrewingSlot(int d, int x, int y, int z, int s, int id, int c, int dmg) {
    OfficialSaves125WorldOps.setBrewingSlot(world(d), x, y, z, s, id, c, dmg);
  }

  @Override
  public void placeMovingPiston(int d, int x, int y, int z, int storedId, int storedMeta,
      int facing, boolean extending, boolean renderHead, float progress) {
    OfficialSaves125WorldOps.placeMovingPiston(world(d), x, y, z, storedId, storedMeta, facing,
        extending, renderHead, progress);
  }

  @Override
  public void spawnDroppedItem(int d, double x, double y, double z, int id, int c, int dmg,
      int age, int delay) {
    OfficialSaves125WorldOps.spawnDroppedItem(world(d), x, y, z, id, c, dmg, age, delay, null);
  }

  @Override
  public void spawnDroppedItemEnchanted(int d, double x, double y, double z, int id, int c,
      int dmg, int age, int delay, int[][] enchants) {
    OfficialSaves125WorldOps.spawnDroppedItem(world(d), x, y, z, id, c, dmg, age, delay, enchants);
  }

  @Override
  public void spawnArrow(int d, double x, double y, double z, double mx, double my, double mz,
      boolean pickup, int shake) {
    OfficialSaves125WorldOps.spawnArrow(world(d), x, y, z, mx, my, mz, pickup, shake);
  }

  @Override
  public void spawnMinecart(int d, double x, double y, double z, int type, int fuel, double px,
      double pz, int[][] cargo) {
    OfficialSaves125WorldOps.spawnMinecart(world(d), x, y, z, type, fuel, px, pz, cargo);
  }

  @Override
  public void spawnMob(int d, String name, double x, double y, double z, float yaw, int health,
      boolean saddled) {
    OfficialSaves125WorldOps.spawnMob(world(d), name, x, y, z, yaw, health, saddled);
  }

  @Override
  public void spawn125Entity(int d, String name, double x, double y, double z, float yaw,
      int health, int variant, String owner) {
    OfficialSaves125WorldOps.spawn125Entity(world(d), name, x, y, z, yaw, health, variant, owner);
  }

  @Override
  public void createAndLoginPlayer(String user, double x, double y, double z, float yaw,
      float pitch, double mx, double my, double mz, int health, float fall, int[] bed,
      int[][] main, int[][] armor) {
    OfficialSaves125PlayerOps.createAndLogin(server, overworld, user, x, y, z, yaw, pitch, mx, my,
        mz, health, fall, bed, main, armor);
  }

  @Override
  public void configure125Player(String user, int food, float sat, float exh, int timer,
      int xpLvl, int xpTot, float xpP, int mode, boolean allowFly, boolean flying,
      int[][] enchants, int[][] potions) {
    OfficialSaves125PlayerOps.configure125(server, user, food, sat, exh, timer, xpLvl, xpTot, xpP,
        mode, allowFly, flying, enchants, potions);
  }

  @Override
  public void createMapData(int d, int cx, int cz, byte mapDim, byte scale, byte[] colors) {
    OfficialSaves125PlayerOps.createMapData(world(d), cx, cz, mapDim, scale, colors);
  }

  @Override
  public void reloadMapData(int d, String mapName) {
    OfficialSaves125PlayerOps.reloadMapData(world(d), mapName);
  }

  @Override
  public void convertMcRegionToAnvil(File runDirectory) {
    OfficialSaves125PlayerOps.convertMcRegionToAnvil(runDirectory);
  }

  @Override
  public void reloadAndLoginPlayer(String username) {
    gi player = new gi(server, overworld, username, new wd(overworld));
    player.a = OfficialSaves125Net.create();
    server.h.b(player); // readPlayerDataFromFile
    server.h.c(player); // playerLoggedIn
  }

  @Override
  public void logoutPlayer(String username) {
    gi player = server.h.i(username); // getPlayerEntity
    if (player == null) {
      throw new IllegalStateException("player not logged in: " + username);
    }
    server.h.e(player); // playerLoggedOut
  }

  @Override
  public void tickServer() {
    SavesSeeds.invokeNoArg(server, MinecraftServer.class, "w"); // doTick
    drainIo();
  }

  @Override
  public void queueChunkUnload(int d, int cx, int cz) {
    world(d).G.d(cx, cz); // dropChunk
  }

  @Override
  public boolean chunkLoaded(int d, int cx, int cz) {
    return world(d).G.a(cx, cz); // chunkExists
  }

  @Override
  public void markChunkModified(int d, int cx, int cz) {
    world(d).G.b(cx, cz).e(); // provideChunk.setChunkModified
  }

  @Override
  public void runSaveAll() {
    server.a("save-all", server); // addCommand
    tickServer(); // the console command runs in doTick's commandLineParser
    drainIo();
  }

  @Override
  public void stopServer() {
    server.a("stop", server);
    tickServer(); // the console command runs in doTick's commandLineParser
    SavesSeeds.invokeNoArg(server, MinecraftServer.class, "v"); // stopServer
    drainIo();
  }

  @Override
  public void drainIo() {
    dk.a.a(); // ThreadedFileIOBase.threadedIOInstance.waitForFinish()
  }

  @Override
  public Map<String, String> randomRoles() {
    return OfficialSaves125SetupOps.randomRoles();
  }

  @Override
  public int entityId(Object entity) {
    return ((tv) entity).bd; // Entity.entityId
  }

  @Override
  public int blockId(Object block) {
    return ((vz) block).bO; // Block.blockID
  }

  @Override public int blockIdAt(int d, int x, int y, int z) {
    return world(d).a(x, y, z);
  }
  @Override public void configureNoteBlockEx(int d, int x, int y, int z, byte n, boolean pr) {
    OfficialSaves125GapOps.configureNoteBlockEx(world(d), x, y, z, n, pr);
  }
  @Override public void createAndLoginPlayerEx(int d, String u, double x, double y, double z,
      float yaw, float pitch, int hp, int fire, int air, float fall, boolean sl, int st,
      int[] bed, int[][] main, int[][] armor) {
    OfficialSaves125GapOps.createAndLoginPlayerEx(server, world(d), d, u, x, y, z, yaw, pitch,
        hp, fire, air, fall, sl, st, bed, main, armor);
  }
  @Override public void reloadAndLoginPlayerEx(String u) {
    OfficialSaves125GapOps.reloadAndLoginPlayerEx(server, overworld, u);
  }
  @Override public void updatePlayerHealthAndFire(String u, int hp, int fire) {
    OfficialSaves125GapOps.updatePlayerHealthAndFire(server, u, hp, fire);
  }
  @Override public String inspectPlayer(String u) {
    return OfficialSaves125InspectOps.inspectPlayer(server, u);
  }
  @Override public String inspectTileEntity(int d, int x, int y, int z) {
    return OfficialSaves125InspectOps.inspectTileEntity(world(d), x, y, z);
  }
  @Override public long probeSaveFormatWorldTime(File runDir, String name) {
    return OfficialSaves125GapOps.probeSaveFormatWorldTime(runDir, name);
  }
  @Override public String checkSessionLockGuard(boolean sa, boolean un, int d, int cx, int cz) {
    return OfficialSaves125GapOps.checkSessionLockGuard(this, world(d), sa, un, d, cx, cz);
  }
  @Override public int allocateMapId(int d) {
    return world(d).b("map");
  }
  @Override public void createAndUseMap(int d, int id, int xc, int zc, byte md, byte sc,
      byte[] c, String holder) {
    OfficialSaves125GapOps.createAndUseMap(server, world(d), id, xc, zc, md, sc, c, holder);
  }
  @Override public String inspectMap(int d, String mapName) {
    return OfficialSaves125InspectOps.inspectMap(world(d), mapName);
  }
  @Override public void markMapDirty(int d, String mapName) {
    OfficialSaves125GapOps.markMapDirty(world(d), mapName);
  }
  @Override public void saveWorldInfoDirect(int d) {
    world(d).r().a(world(d).s()); // getSaveHandler().saveWorldInfo(getWorldInfo())
  }
  @Override public String probeSaveEdgeFailures(File tmpDir) {
    return OfficialSaves125GapOps.probeSaveEdgeFailures(overworld, tmpDir);
  }
  @Override public void useMapAndUpdate(int d, int mapId, String u, int upd, int pkts,
      boolean keepHeld) {
    OfficialSaves125GapOps.useMapAndUpdate(server, world(d), mapId, u, upd, pkts, keepHeld);
  }
  @Override public void triggerChunkQueueOverlap(int d, int startCx, int count, int cz) {
    OfficialSaves125GapOps.triggerChunkQueueOverlap(world(d), startCx, count, cz);
  }
  @Override public void convertMcRegionEdge(File runDir) {
    OfficialSaves125GapOps.convertMcRegionEdge(runDir);
  }
  @Override public SavesPersistExt persistExt() { return new OfficialSaves125PersistOps(server); }
}
