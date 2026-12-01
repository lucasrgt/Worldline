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
    dl player = new dl(server, overworld, username, new pu(overworld)); // EntityPlayerMP
    player.a = OfficialSavesNet.create(); // playerNetServerHandler
    player.c(x, y, z, yaw, pitch); // setLocationAndAngles
    player.aS = mx;
    player.aT = my;
    player.aU = mz;
    player.ab = health;
    player.ba = true; // onGround
    SavesSeeds.writeFloat(player, lq.class, "bn", fallDistance); // fallDistance
    if (bedSpawn != null) {
      player.a(new ay(bedSpawn[0], bedSpawn[1], bedSpawn[2])); // setSpawnChunk
    }
    for (int[] s : mainSlots) {
      player.i.a[s[0]] = new fy(s[1], s[2], s[3]); // inventory.mainInventory
    }
    for (int[] s : armorSlots) {
      player.i.b[s[0]] = new fy(s[1], s[2], s[3]); // inventory.armorInventory
    }
    server.f.c(player); // playerLoggedIn
  }

  @Override
  public void reloadAndLoginPlayer(String username) {
    dl player = new dl(server, overworld, username, new pu(overworld));
    player.a = OfficialSavesNet.create();
    server.f.b(player); // readPlayerDataFromFile
    server.f.c(player); // playerLoggedIn
  }

  @Override
  public void logoutPlayer(String username) {
    dl player = server.f.i(username); // getPlayerEntity
    if (player == null) {
      throw new IllegalStateException("player not logged in: " + username);
    }
    server.f.e(player); // playerLoggedOut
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
}
