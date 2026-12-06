import java.io.File;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.Block;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.ItemInWorldManager;
import net.minecraft.src.StatList;
import net.minecraft.src.WorldServer;

/** RetroMCP-mapped implementation of SavesGame over real Minecraft 1.2.5 server save paths. */
final class MappedSaves125Game implements SavesGame {
  private MinecraftServer server;
  private WorldServer overworld;
  private WorldServer nether;
  private WorldServer end;

  @Override
  public boolean is125() {
    return true;
  }

  @Override
  public void create(File runDirectory, long worldSeed) {
    StatList.func_27092_a();
    server = new MinecraftServer();
    WorldServer[] dims = MappedSaves125SetupOps.createWorlds(server, runDirectory, worldSeed);
    overworld = dims[0];
    nether = dims[1];
    end = dims[2];
  }

  private WorldServer world(int dimension) {
    WorldServer target = dimension == NETHER ? nether : (dimension == END ? end : overworld);
    if (target == null) {
      throw new IllegalStateException("dimension not initialized: " + dimension);
    }
    return target;
  }

  @Override
  public int[] spawnPoint(int dimension) {
    ChunkCoordinates spawn = world(dimension).getSpawnPoint();
    return new int[] {spawn.posX, spawn.posY, spawn.posZ};
  }

  @Override
  public void preloadChunk(int dimension, int chunkX, int chunkZ) {
    world(dimension).chunkProviderServer.loadChunk(chunkX, chunkZ);
    drainLighting(dimension);
  }

  @Override
  public void drainLighting(int dimension) {
    WorldServer w = world(dimension);
    while (w.updatingLighting()) {
    }
  }

  @Override
  public void setWorldTime(int dimension, long time) {
    for (WorldServer value : server.worldMngr) // the console "time set": every world, pending ticks shifted
      value.advanceTime(time);
  }

  @Override
  public long worldTime(int dimension) {
    return world(dimension).getWorldTime();
  }

  @Override
  public void setBlock(int dimension, int x, int y, int z, int blockId, int meta) {
    world(dimension).setBlockAndMetadataWithNotify(x, y, z, blockId, meta);
  }

  @Override
  public void scheduleBlockTick(int dimension, int x, int y, int z, int blockId, int delay) {
    world(dimension).scheduleBlockUpdate(x, y, z, blockId, delay);
  }

  @Override
  public void setChestSlot(int d, int x, int y, int z, int s, int id, int c, int dmg) {
    MappedSaves125WorldOps.setChestSlot(world(d), x, y, z, s, id, c, dmg, null);
  }

  @Override
  public void setChestSlotEnchanted(int d, int x, int y, int z, int s, int id, int c, int dmg,
      int[][] enchants) {
    MappedSaves125WorldOps.setChestSlot(world(d), x, y, z, s, id, c, dmg, enchants);
  }

  @Override
  public void configureFurnace(int d, int x, int y, int z, int burn, int curBurn, int cook) {
    MappedSaves125WorldOps.configureFurnace(world(d), x, y, z, burn, curBurn, cook);
  }

  @Override
  public void setFurnaceSlot(int d, int x, int y, int z, int s, int id, int c, int dmg) {
    MappedSaves125WorldOps.setFurnaceSlot(world(d), x, y, z, s, id, c, dmg);
  }

  @Override
  public void configureSign(int d, int x, int y, int z, String[] lines) {
    MappedSaves125WorldOps.configureSign(world(d), x, y, z, lines);
  }

  @Override
  public void configureSpawner(int d, int x, int y, int z, String mobId, int delay) {
    MappedSaves125WorldOps.configureSpawner(world(d), x, y, z, mobId, delay);
  }

  @Override
  public void setDispenserSlot(int d, int x, int y, int z, int s, int id, int c, int dmg) {
    MappedSaves125WorldOps.setDispenserSlot(world(d), x, y, z, s, id, c, dmg);
  }

  @Override
  public void configureNoteBlock(int d, int x, int y, int z, byte note) {
    MappedSaves125WorldOps.configureNoteBlock(world(d), x, y, z, note);
  }

  @Override
  public void configureJukebox(int d, int x, int y, int z, int recordId) {
    MappedSaves125WorldOps.configureJukebox(world(d), x, y, z, recordId);
  }

  @Override
  public void configureBrewingStand(int d, int x, int y, int z, int brewTime) {
    MappedSaves125WorldOps.configureBrewingStand(world(d), x, y, z, brewTime);
  }

  @Override
  public void setBrewingSlot(int d, int x, int y, int z, int s, int id, int c, int dmg) {
    MappedSaves125WorldOps.setBrewingSlot(world(d), x, y, z, s, id, c, dmg);
  }

  @Override
  public void placeMovingPiston(int d, int x, int y, int z, int storedId, int storedMeta,
      int facing, boolean extending, boolean renderHead, float progress) {
    MappedSaves125WorldOps.placeMovingPiston(world(d), x, y, z, storedId, storedMeta, facing,
        extending, renderHead, progress);
  }

  @Override
  public void spawnDroppedItem(int d, double x, double y, double z, int id, int c, int dmg,
      int age, int delay) {
    MappedSaves125WorldOps.spawnDroppedItem(world(d), x, y, z, id, c, dmg, age, delay, null);
  }

  @Override
  public void spawnDroppedItemEnchanted(int d, double x, double y, double z, int id, int c,
      int dmg, int age, int delay, int[][] enchants) {
    MappedSaves125WorldOps.spawnDroppedItem(world(d), x, y, z, id, c, dmg, age, delay, enchants);
  }

  @Override
  public void spawnArrow(int d, double x, double y, double z, double mx, double my, double mz,
      boolean pickup, int shake) {
    MappedSaves125WorldOps.spawnArrow(world(d), x, y, z, mx, my, mz, pickup, shake);
  }

  @Override
  public void spawnMinecart(int d, double x, double y, double z, int type, int fuel, double px,
      double pz, int[][] cargo) {
    MappedSaves125WorldOps.spawnMinecart(world(d), x, y, z, type, fuel, px, pz, cargo);
  }

  @Override
  public void spawnMob(int d, String name, double x, double y, double z, float yaw, int health,
      boolean saddled) {
    MappedSaves125WorldOps.spawnMob(world(d), name, x, y, z, yaw, health, saddled);
  }

  @Override
  public void spawn125Entity(int d, String name, double x, double y, double z, float yaw,
      int health, int variant, String owner) {
    MappedSaves125WorldOps.spawn125Entity(world(d), name, x, y, z, yaw, health, variant, owner);
  }

  @Override
  public void createAndLoginPlayer(String user, double x, double y, double z, float yaw,
      float pitch, double mx, double my, double mz, int health, float fall, int[] bed,
      int[][] main, int[][] armor) {
    MappedSaves125PlayerOps.createAndLogin(server, overworld, user, x, y, z, yaw, pitch, mx, my,
        mz, health, fall, bed, main, armor);
  }

  @Override
  public void configure125Player(String user, int food, float sat, float exh, int timer,
      int xpLvl, int xpTot, float xpP, int mode, boolean allowFly, boolean flying,
      int[][] enchants, int[][] potions) {
    MappedSaves125PlayerOps.configure125(server, user, food, sat, exh, timer, xpLvl, xpTot, xpP,
        mode, allowFly, flying, enchants, potions);
  }

  @Override
  public void createMapData(int d, int cx, int cz, byte mapDim, byte scale, byte[] colors) {
    MappedSaves125PlayerOps.createMapData(world(d), cx, cz, mapDim, scale, colors);
  }

  @Override
  public void reloadMapData(int d, String mapName) {
    MappedSaves125PlayerOps.reloadMapData(world(d), mapName);
  }

  @Override
  public void convertMcRegionToAnvil(File runDirectory) {
    MappedSaves125PlayerOps.convertMcRegionToAnvil(runDirectory);
  }

  @Override
  public void reloadAndLoginPlayer(String username) {
    EntityPlayerMP player =
        new EntityPlayerMP(server, overworld, username, new ItemInWorldManager(overworld));
    player.playerNetServerHandler = MappedSaves125Net.create();
    server.configManager.readPlayerDataFromFile(player);
    server.configManager.playerLoggedIn(player);
  }

  @Override
  public void logoutPlayer(String username) {
    EntityPlayerMP player = server.configManager.getPlayerEntity(username);
    if (player == null) {
      throw new IllegalStateException("player not logged in: " + username);
    }
    server.configManager.playerLoggedOut(player);
  }

  @Override
  public void tickServer() {
    SavesSeeds.invokeNoArg(server, MinecraftServer.class, "doTick");
    drainIo();
  }

  @Override
  public void queueChunkUnload(int d, int cx, int cz) {
    world(d).chunkProviderServer.dropChunk(cx, cz);
  }

  @Override
  public boolean chunkLoaded(int d, int cx, int cz) {
    return world(d).chunkProviderServer.chunkExists(cx, cz);
  }

  @Override
  public void markChunkModified(int d, int cx, int cz) {
    world(d).chunkProviderServer.provideChunk(cx, cz).setChunkModified();
  }

  @Override
  public void runSaveAll() {
    server.addCommand("save-all", server);
    tickServer(); // the console command runs in doTick's commandLineParser
    drainIo();
  }

  @Override
  public void stopServer() {
    server.addCommand("stop", server);
    tickServer(); // the console command runs in doTick's commandLineParser
    SavesSeeds.invokeNoArg(server, MinecraftServer.class, "stopServer");
    drainIo();
  }

  @Override
  public void drainIo() {
    MappedSaves125GapOps.drainIo();
  }

  @Override
  public Map<String, String> randomRoles() {
    return MappedSaves125SetupOps.randomRoles();
  }

  @Override
  public int entityId(Object entity) {
    return ((Entity) entity).entityId;
  }

  @Override
  public int blockId(Object block) {
    return ((Block) block).blockID;
  }

  @Override public int blockIdAt(int d, int x, int y, int z) {
    return world(d).getBlockId(x, y, z);
  }
  @Override public void configureNoteBlockEx(int d, int x, int y, int z, byte n, boolean pr) {
    MappedSaves125GapOps.configureNoteBlockEx(world(d), x, y, z, n, pr);
  }
  @Override public void createAndLoginPlayerEx(int d, String u, double x, double y, double z,
      float yaw, float pitch, int hp, int fire, int air, float fall, boolean sl, int st,
      int[] bed, int[][] main, int[][] armor) {
    MappedSaves125GapOps.createAndLoginPlayerEx(server, world(d), d, u, x, y, z, yaw, pitch,
        hp, fire, air, fall, sl, st, bed, main, armor);
  }
  @Override public void reloadAndLoginPlayerEx(String u) {
    MappedSaves125GapOps.reloadAndLoginPlayerEx(server, overworld, u);
  }
  @Override public void updatePlayerHealthAndFire(String u, int hp, int fire) {
    MappedSaves125GapOps.updatePlayerHealthAndFire(server, u, hp, fire);
  }
  @Override public String inspectPlayer(String u) {
    return MappedSaves125InspectOps.inspectPlayer(server, u);
  }
  @Override public String inspectTileEntity(int d, int x, int y, int z) {
    return MappedSaves125InspectOps.inspectTileEntity(world(d), x, y, z);
  }
  @Override public long probeSaveFormatWorldTime(File runDir, String name) {
    return MappedSaves125GapOps.probeSaveFormatWorldTime(runDir, name);
  }
  @Override public String checkSessionLockGuard(boolean sa, boolean un, int d, int cx, int cz) {
    return MappedSaves125GapOps.checkSessionLockGuard(this, world(d), sa, un, d, cx, cz);
  }
  @Override public int allocateMapId(int d) {
    return world(d).getUniqueDataId("map");
  }
  @Override public void createAndUseMap(int d, int id, int xc, int zc, byte md, byte sc,
      byte[] c, String holder) {
    MappedSaves125GapOps.createAndUseMap(server, world(d), id, xc, zc, md, sc, c, holder);
  }
  @Override public String inspectMap(int d, String mapName) {
    return MappedSaves125InspectOps.inspectMap(world(d), mapName);
  }
  @Override public void markMapDirty(int d, String mapName) {
    MappedSaves125GapOps.markMapDirty(world(d), mapName);
  }
  @Override public void saveWorldInfoDirect(int d) {
    world(d).getSaveHandler().saveWorldInfo(world(d).getWorldInfo());
  }
  @Override public String probeSaveEdgeFailures(File tmpDir) {
    return MappedSaves125GapOps.probeSaveEdgeFailures(overworld, tmpDir);
  }
  @Override public void useMapAndUpdate(int d, int mapId, String u, int upd, int pkts,
      boolean keepHeld) {
    MappedSaves125GapOps.useMapAndUpdate(server, world(d), mapId, u, upd, pkts, keepHeld);
  }
  @Override public void triggerChunkQueueOverlap(int d, int startCx, int count, int cz) {
    MappedSaves125GapOps.triggerChunkQueueOverlap(world(d), startCx, count, cz);
  }
  @Override public void convertMcRegionEdge(File runDir) {
    MappedSaves125GapOps.convertMcRegionEdge(runDir);
  }
  @Override public SavesPersistExt persistExt() { return new MappedSaves125PersistOps(server); }
}
