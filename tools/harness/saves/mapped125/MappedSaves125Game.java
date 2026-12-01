import java.io.File;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.AnvilSaveHandler;
import net.minecraft.src.Block;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.ConsoleCommandHandler;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.EntityTracker;
import net.minecraft.src.ItemInWorldManager;
import net.minecraft.src.PropertyManager;
import net.minecraft.src.ServerConfigurationManager;
import net.minecraft.src.StatList;
import net.minecraft.src.ThreadedFileIOBase;
import net.minecraft.src.World;
import net.minecraft.src.WorldManager;
import net.minecraft.src.WorldServer;
import net.minecraft.src.WorldServerMulti;
import net.minecraft.src.WorldSettings;
import net.minecraft.src.WorldType;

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
    StatList.func_27092_a(); // MinecraftServer.main offset 0, which runs Block and Item <clinit>
    server = new MinecraftServer();
    SavesSeeds.writeObject(server, MinecraftServer.class, "commandHandler",
        new ConsoleCommandHandler(server));
    PropertyManager props = new PropertyManager(new File(runDirectory, "server.properties"));
    server.propertyManagerObj = props;
    // MinecraftServer.startServer (offsets 99-244) and initWorld read these from server.properties
    // (the cases set none of them, so they keep their defaults)
    SavesSeeds.writeObject(server, MinecraftServer.class, "hostname", props.getStringProperty("server-ip", ""));
    server.onlineMode = props.getBooleanProperty("online-mode", true);
    server.spawnPeacefulMobs = props.getBooleanProperty("spawn-animals", true);
    server.field_44002_p = props.getBooleanProperty("spawn-npcs", true);
    server.pvpOn = props.getBooleanProperty("pvp", true);
    server.allowFlight = props.getBooleanProperty("allow-flight", false);
    server.motd = props.getStringProperty("motd", "A Minecraft Server");
    SavesSeeds.writeObject(server, MinecraftServer.class, "serverPort", props.getIntProperty("server-port", 25565));
    server.buildLimit = 256; // max-build-height, read after level-type (offset 584)
    server.networkServer = MappedSaves125Net.createListenSink(server);
    server.configManager = new ServerConfigurationManager(server);
    server.entityTracker[0] = new EntityTracker(server, 0);
    server.entityTracker[1] = new EntityTracker(server, -1);
    server.entityTracker[2] = new EntityTracker(server, 1);
    server.worldMngr = new WorldServer[3];
    server.field_40028_g = new long[3][100];
    WorldSettings settings = new WorldSettings(worldSeed, 0, true, false, WorldType.DEFAULT);
    AnvilSaveHandler saveHandler = new AnvilSaveHandler(runDirectory, "world", true);
    overworld = new WorldServer(server, saveHandler, "world", 0, settings);
    initDim(0, overworld);
    nether = new WorldServerMulti(server, saveHandler, "world", -1, settings, overworld);
    initDim(1, nether);
    end = new WorldServerMulti(server, saveHandler, "world", 1, settings, overworld);
    initDim(2, end);
  }

  private void initDim(int index, WorldServer world) {
    server.worldMngr[index] = world;
    world.addWorldAccess(new WorldManager(server, world));
    world.difficultySetting = server.propertyManagerObj.getIntProperty("difficulty", 1);
    world.setAllowedSpawnTypes(server.propertyManagerObj.getBooleanProperty("spawn-monsters", true),
        server.spawnPeacefulMobs);
    world.getWorldInfo().setGameType(0);
    server.configManager.setPlayerManager(server.worldMngr);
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
    try {
      ThreadedFileIOBase.threadedIOInstance.waitForFinish();
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted waiting for File IO Thread", error);
    }
  }

  @Override
  public Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<String, String>();
    roles.put("net/minecraft/src/World", "world");
    roles.put("net/minecraft/src/Entity", "entity");
    roles.put("net/minecraft/src/BlockChest", "block");
    roles.put("net/minecraft/src/BlockFurnace", "block");
    roles.put("net/minecraft/src/BlockDispenser", "block");
    roles.put("net/minecraft/src/BlockBrewingStand", "block");
    roles.put("net/minecraft/src/Item", "item");
    roles.put("net/minecraft/src/TileEntityDispenser", "tile");
    roles.put("net/minecraft/src/TileEntityEnchantmentTable", "tile");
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
