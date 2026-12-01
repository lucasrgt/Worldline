import java.io.File;
import java.util.HashMap;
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
    ky.a(); // StatList.func_27092_a: MinecraftServer.main offset 0, which runs Block and Item <clinit>
    server = new MinecraftServer();
    SavesSeeds.writeObject(server, MinecraftServer.class, "A", new un(server)); // commandHandler
    server.d = new sv(new File(runDirectory, "server.properties")); // propertyManagerObj
    // MinecraftServer.startServer (offsets 99-244) and initWorld read these from server.properties
    // (the cases set none of them, so they keep their defaults)
    SavesSeeds.writeObject(server, MinecraftServer.class, "y", server.d.a("server-ip", "")); // hostname
    server.n = server.d.a("online-mode", true); // onlineMode, getBooleanProperty
    server.o = server.d.a("spawn-animals", true); // spawnPeacefulMobs
    server.p = server.d.a("spawn-npcs", true); // field_44002_p
    server.q = server.d.a("pvp", true); // pvpOn
    server.r = server.d.a("allow-flight", false); // allowFlight
    server.s = server.d.a("motd", "A Minecraft Server"); // motd
    SavesSeeds.writeObject(server, MinecraftServer.class, "z", server.d.a("server-port", 25565)); // serverPort
    server.t = 256; // buildLimit: max-build-height, read after level-type (offset 584)
    server.c = OfficialSaves125Net.createListenSink(server); // networkServer
    server.h = new jg(server); // configManager
    server.m[0] = new xa(server, 0); // entityTracker
    server.m[1] = new xa(server, -1);
    server.m[2] = new xa(server, 1);
    server.e = new gp[3]; // worldMngr
    server.g = new long[3][100]; // field_40028_g
    ip settings = new ip(worldSeed, 0, true, false, ej.b); // WorldSettings(WorldType.DEFAULT)
    ux saveHandler = new ux(runDirectory, "world", true); // AnvilSaveHandler
    overworld = new gp(server, saveHandler, "world", 0, settings);
    initDim(0, overworld);
    nether = new hy(server, saveHandler, "world", -1, settings, overworld); // WorldServerMulti
    initDim(1, nether);
    end = new hy(server, saveHandler, "world", 1, settings, overworld);
    initDim(2, end);
  }

  private void initDim(int index, gp world) {
    server.e[index] = world;
    world.a(new gk(server, world)); // addWorldAccess(WorldManager)
    world.q = server.d.a("difficulty", 1); // difficultySetting, getIntProperty
    world.a(server.d.a("spawn-monsters", true), server.o); // setAllowedSpawnTypes
    world.s().d(0); // getWorldInfo().setGameType(0)
    server.h.a(server.e); // configManager.setPlayerManager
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
    Map<String, String> roles = new HashMap<String, String>();
    roles.put("ge", "world"); // World
    roles.put("tv", "entity"); // Entity
    roles.put("f", "block"); // BlockChest
    roles.put("uf", "block"); // BlockFurnace
    roles.put("zz", "block"); // BlockDispenser
    roles.put("gd", "block"); // BlockBrewingStand
    roles.put("id", "item"); // Item
    roles.put("bm", "tile"); // TileEntityDispenser
    roles.put("db", "tile"); // TileEntityEnchantmentTable
    roles.put("sb", "explosion"); // Explosion
    return roles;
  }

  @Override
  public int entityId(Object entity) {
    return ((tv) entity).bd; // Entity.entityId
  }

  @Override
  public int blockId(Object block) {
    return ((vz) block).bO; // Block.blockID
  }
}
