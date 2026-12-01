import java.io.File;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.Block;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.ConsoleCommandHandler;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.EntityTracker;
import net.minecraft.src.ItemInWorldManager;
import net.minecraft.src.ItemStack;
import net.minecraft.src.PropertyManager;
import net.minecraft.src.SaveOldDir;
import net.minecraft.src.ServerConfigurationManager;
import net.minecraft.src.StatList;
import net.minecraft.src.WorldManager;
import net.minecraft.src.WorldServer;
import net.minecraft.src.WorldServerMulti;

/** RetroMCP-mapped implementation of SavesGame over real Beta 1.7.3 server save paths. */
final class MappedSavesGame implements SavesGame {
  private MinecraftServer server;
  private WorldServer overworld;
  private WorldServer nether;

  @Override
  public void create(File runDirectory, long worldSeed) {
    StatList.func_27092_a(); // MinecraftServer.main offset 0, which runs Block and Item <clinit>
    server = new MinecraftServer();
    SavesSeeds.writeObject(server, MinecraftServer.class, "commandHandler",
        new ConsoleCommandHandler(server));
    PropertyManager properties = new PropertyManager(new File(runDirectory, "server.properties"));
    server.propertyManagerObj = properties;
    // MinecraftServer.startServer (offsets 106-200) and initWorld read these from server.properties
    // (the cases set none of them, so they keep their defaults)
    properties.getStringProperty("server-ip", "");
    server.onlineMode = properties.getBooleanProperty("online-mode", true);
    server.spawnPeacefulMobs = properties.getBooleanProperty("spawn-animals", true);
    server.pvpOn = properties.getBooleanProperty("pvp", true);
    server.allowFlight = properties.getBooleanProperty("allow-flight", false);
    properties.getIntProperty("server-port", 25565);
    boolean monsters = server.propertyManagerObj.getBooleanProperty("spawn-monsters", true);
    server.networkServer = MappedSavesNet.createListenSink(server);
    server.configManager = new ServerConfigurationManager(server);
    server.entityTracker[0] = new EntityTracker(server, 0);
    server.entityTracker[1] = new EntityTracker(server, -1);
    server.worldMngr = new WorldServer[2];
    SaveOldDir saveHandler = new SaveOldDir(runDirectory, "world", true);
    overworld = new WorldServer(server, saveHandler, "world", 0, worldSeed);
    server.worldMngr[0] = overworld;
    overworld.addWorldAccess(new WorldManager(server, overworld));
    overworld.difficultySetting = monsters ? 1 : 0;
    overworld.setAllowedSpawnTypes(monsters, server.spawnPeacefulMobs);
    server.configManager.setPlayerManager(server.worldMngr);
    nether = new WorldServerMulti(server, saveHandler, "world", -1, worldSeed, overworld);
    server.worldMngr[1] = nether;
    nether.addWorldAccess(new WorldManager(server, nether));
    nether.difficultySetting = monsters ? 1 : 0;
    nether.setAllowedSpawnTypes(monsters, server.spawnPeacefulMobs);
    server.configManager.setPlayerManager(server.worldMngr);
  }

  private WorldServer world(int dimension) {
    WorldServer target = dimension == NETHER ? nether : overworld;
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
    while (w.func_6156_d()) {
    }
  }

  @Override
  public void setWorldTime(int dimension, long time) {
    for (WorldServer value : server.worldMngr) // the console "time set": every world, pending ticks shifted
      value.func_32005_b(time);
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
  public void setChestSlot(int dim, int x, int y, int z, int slot, int itemId, int count, int dmg) {
    MappedSavesWorldOps.setChestSlot(world(dim), x, y, z, slot, itemId, count, dmg);
  }

  @Override
  public void configureFurnace(int dim, int x, int y, int z, int burnTime, int currentBurnTime,
      int cookTime) {
    MappedSavesWorldOps.configureFurnace(world(dim), x, y, z, burnTime, currentBurnTime, cookTime);
  }

  @Override
  public void setFurnaceSlot(int dim, int x, int y, int z, int slot, int itemId, int count,
      int dmg) {
    MappedSavesWorldOps.setFurnaceSlot(world(dim), x, y, z, slot, itemId, count, dmg);
  }

  @Override
  public void configureSign(int dim, int x, int y, int z, String[] lines) {
    MappedSavesWorldOps.configureSign(world(dim), x, y, z, lines);
  }

  @Override
  public void configureSpawner(int dim, int x, int y, int z, String mobId, int delay) {
    MappedSavesWorldOps.configureSpawner(world(dim), x, y, z, mobId, delay);
  }

  @Override
  public void setDispenserSlot(int dim, int x, int y, int z, int slot, int itemId, int count,
      int dmg) {
    MappedSavesWorldOps.setDispenserSlot(world(dim), x, y, z, slot, itemId, count, dmg);
  }

  @Override
  public void configureNoteBlock(int dim, int x, int y, int z, byte note) {
    MappedSavesWorldOps.configureNoteBlock(world(dim), x, y, z, note);
  }

  @Override
  public void configureJukebox(int dim, int x, int y, int z, int recordId) {
    MappedSavesWorldOps.configureJukebox(world(dim), x, y, z, recordId);
  }

  @Override
  public void spawnDroppedItem(int dim, double x, double y, double z, int itemId, int count,
      int damage, int age, int pickupDelay) {
    MappedSavesWorldOps.spawnDroppedItem(world(dim), x, y, z, itemId, count, damage, age,
        pickupDelay);
  }

  @Override
  public void spawnArrow(int dim, double x, double y, double z, double mx, double my, double mz,
      boolean playerPickup, int shake) {
    MappedSavesWorldOps.spawnArrow(world(dim), x, y, z, mx, my, mz, playerPickup, shake);
  }

  @Override
  public void spawnMinecart(int dim, double x, double y, double z, int type, int fuel,
      double pushX, double pushZ, int[][] cargoSlots) {
    MappedSavesWorldOps.spawnMinecart(world(dim), x, y, z, type, fuel, pushX, pushZ, cargoSlots);
  }

  @Override
  public void spawnMob(int dim, String entityName, double x, double y, double z, float yaw,
      int health, boolean saddled) {
    MappedSavesWorldOps.spawnMob(world(dim), entityName, x, y, z, yaw, health, saddled);
  }

  @Override
  public void createAndLoginPlayer(String username, double x, double y, double z, float yaw,
      float pitch, double mx, double my, double mz, int health, float fallDistance, int[] bedSpawn,
      int[][] mainSlots, int[][] armorSlots) {
    EntityPlayerMP player =
        new EntityPlayerMP(server, overworld, username, new ItemInWorldManager(overworld));
    player.playerNetServerHandler = MappedSavesNet.create();
    player.setLocationAndAngles(x, y, z, yaw, pitch);
    player.motionX = mx;
    player.motionY = my;
    player.motionZ = mz;
    player.health = health;
    player.onGround = true;
    SavesSeeds.writeFloat(player, Entity.class, "fallDistance", fallDistance);
    if (bedSpawn != null) {
      player.setSpawnChunk(new ChunkCoordinates(bedSpawn[0], bedSpawn[1], bedSpawn[2]));
    }
    for (int[] s : mainSlots) {
      player.inventory.mainInventory[s[0]] = new ItemStack(s[1], s[2], s[3]);
    }
    for (int[] s : armorSlots) {
      player.inventory.armorInventory[s[0]] = new ItemStack(s[1], s[2], s[3]);
    }
    server.configManager.playerLoggedIn(player);
  }

  @Override
  public void reloadAndLoginPlayer(String username) {
    EntityPlayerMP player =
        new EntityPlayerMP(server, overworld, username, new ItemInWorldManager(overworld));
    player.playerNetServerHandler = MappedSavesNet.create();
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
  }

  @Override
  public void queueChunkUnload(int dimension, int chunkX, int chunkZ) {
    world(dimension).chunkProviderServer.func_374_c(chunkX, chunkZ);
  }

  @Override
  public boolean chunkLoaded(int dimension, int chunkX, int chunkZ) {
    return world(dimension).chunkProviderServer.chunkExists(chunkX, chunkZ);
  }

  @Override
  public void markChunkModified(int dimension, int chunkX, int chunkZ) {
    world(dimension).chunkProviderServer.provideChunk(chunkX, chunkZ).setChunkModified();
  }

  @Override
  public void runSaveAll() {
    server.addCommand("save-all", server);
    tickServer(); // the console command runs in doTick's commandLineParser
  }

  @Override
  public void stopServer() {
    server.addCommand("stop", server);
    tickServer(); // the console command runs in doTick's commandLineParser
    SavesSeeds.invokeNoArg(server, MinecraftServer.class, "stopServer");
  }

  @Override
  public Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<>();
    roles.put("net/minecraft/src/World", "world");
    roles.put("net/minecraft/src/Entity", "entity");
    roles.put("net/minecraft/src/BlockChest", "block");
    roles.put("net/minecraft/src/BlockFurnace", "block");
    roles.put("net/minecraft/src/BlockDispenser", "block");
    roles.put("net/minecraft/src/Item", "item");
    roles.put("net/minecraft/src/TileEntityDispenser", "tile");
    roles.put("net/minecraft/src/Explosion", "explosion");
    return roles;
  }

  @Override
  public int entityId(Object entity) {
    return ((Entity) entity).entityId;
  }

  @Override
  public int blockId(Object block) {
    return ((Block) block).blockID;
  }
}
