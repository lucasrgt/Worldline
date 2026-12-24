import java.io.File;
import java.util.Random;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.AxisAlignedBB;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.ConsoleCommandHandler;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityTracker;
import net.minecraft.src.NetworkListenThread;
import net.minecraft.src.Packet4UpdateTime;
import net.minecraft.src.PropertyManager;
import net.minecraft.src.SaveOldDir;
import net.minecraft.src.ServerConfigurationManager;
import net.minecraft.src.StatList;
import net.minecraft.src.Vec3D;
import net.minecraft.src.World;
import net.minecraft.src.WorldInfo;
import net.minecraft.src.WorldManager;
import net.minecraft.src.WorldServer;
import net.minecraft.src.WorldServerMulti;

/**
 * Mapped half of the twin's server: builds the unstarted MinecraftServer and its worlds, runs the
 * doTick phases, and answers the world-level queries of the selected world.
 */
final class MappedLockstepWorlds {
  MinecraftServer server;
  WorldServer world;
  LockstepScript script;
  private int ticks;

  void create(LockstepScript script, File directory) {
    this.script = script;
    StatList.func_27092_a(); // MinecraftServer.main offset 0, which runs Block and Item <clinit>
    if (script.ownStart) {
      ownStart(script);
      return;
    }
    if (script.version >= 2) {
      createServer(script, directory);
      return;
    }
    server = new MinecraftServer();
    server.propertyManagerObj = new PropertyManager(new File(directory, "server.properties"));
    server.spawnPeacefulMobs = script.mobs;
    server.configManager = new ServerConfigurationManager(server);
    server.entityTracker[0] = new EntityTracker(server, 0);
    server.entityTracker[1] = new EntityTracker(server, -1);
    server.worldMngr = new WorldServer[2];
    world = new WorldServer(server, new SaveOldDir(directory, "world", true), "world", 0, script.seed);
    server.worldMngr[0] = world;
    world.addWorldAccess(new WorldManager(server, world));
    world.difficultySetting = script.mobs ? 1 : 0;
    world.setAllowedSpawnTypes(script.mobs, script.mobs);
    server.configManager.setPlayerManager(server.worldMngr);
  }

  /**
   * Version 2: MinecraftServer.startServer from server.properties (offline mode, so login never
   * reaches the session server), the NetworkListenThread without its ServerSocket and accept
   * thread, ConsoleCommandHandler, then initWorld's loop over both worlds.
   */
  private void createServer(LockstepScript script, File directory) {
    server = new MinecraftServer();
    LockstepSeeds.write(server, MinecraftServer.class, "commandHandler", new ConsoleCommandHandler(server));
    server.propertyManagerObj = new PropertyManager(new File(directory, "server.properties"));
    server.propertyManagerObj.getStringProperty("server-ip", ""); // startServer offset 110
    server.onlineMode = server.propertyManagerObj.getBooleanProperty("online-mode", true);
    server.spawnPeacefulMobs = server.propertyManagerObj.getBooleanProperty("spawn-animals", true);
    server.pvpOn = server.propertyManagerObj.getBooleanProperty("pvp", true);
    server.allowFlight = server.propertyManagerObj.getBooleanProperty("allow-flight", false);
    server.propertyManagerObj.getIntProperty("server-port", 25565); // startServer offset 192
    server.networkServer = listener(server);
    server.configManager = new ServerConfigurationManager(server);
    server.entityTracker[0] = new EntityTracker(server, 0);
    server.entityTracker[1] = new EntityTracker(server, -1);
    server.worldMngr = new WorldServer[2];
    String level = server.propertyManagerObj.getStringProperty("level-name", "world");
    String seedText = server.propertyManagerObj.getStringProperty("level-seed", "");
    long seed;
    try {
      seed = Long.parseLong(seedText);
    } catch (NumberFormatException error) {
      seed = seedText.hashCode();
    }
    SaveOldDir save = new SaveOldDir(directory, level, true);
    if (script.spawn != null) // the level.dat initWorld finds; every World constructor loads it
      save.func_22095_a(levelDat(script, seed, level), new java.util.ArrayList<>());
    LockstepFaults.beforeWorlds(); // tick-0 fault inputs, before any World reads the save
    for (int index = 0; index < 2; index++) {
      server.worldMngr[index] = index == 0 ? new WorldServer(server, save, level, 0, seed)
          : new WorldServerMulti(server, save, level, -1, seed, server.worldMngr[0]);
      server.worldMngr[index].addWorldAccess(new WorldManager(server, server.worldMngr[index]));
      boolean monsters = server.propertyManagerObj.getBooleanProperty("spawn-monsters", true);
      server.worldMngr[index].difficultySetting = monsters ? 1 : 0;
      server.worldMngr[index].setAllowedSpawnTypes(monsters, server.spawnPeacefulMobs);
      server.configManager.setPlayerManager(server.worldMngr);
    }
    world = server.worldMngr[0];
  }

  /** The NetworkListenThread without its ServerSocket and accept thread. */
  private static NetworkListenThread listener(MinecraftServer server) {
    NetworkListenThread listener = LockstepSeeds.allocate(NetworkListenThread.class);
    listener.mcServer = server;
    listener.field_973_b = true;
    LockstepSeeds.write(listener, NetworkListenThread.class, "pendingConnections", new java.util.ArrayList<>());
    LockstepSeeds.write(listener, NetworkListenThread.class, "playerList", new java.util.ArrayList<>());
    return listener;
  }

  /**
   * {@code start server}: MinecraftServer.startServer itself, in the run directory, with the port the
   * system gives it. Its accept thread then ends, and the twin's socketless listener takes over.
   */
  private void ownStart(LockstepScript script) {
    server = new MinecraftServer();
    try {
      java.lang.reflect.Method start = MinecraftServer.class.getDeclaredMethod("startServer");
      start.setAccessible(true);
      LockstepScript.require((Boolean) start.invoke(server), "startServer failed");
      NetworkListenThread bound = server.networkServer;
      bound.field_973_b = false;
      ((java.net.ServerSocket) LockstepSeeds.read(bound, NetworkListenThread.class, "serverSocket")).close();
    } catch (java.lang.reflect.InvocationTargetException error) {
      if (error.getCause() instanceof IllegalArgumentException)
        throw (IllegalArgumentException) error.getCause();
      throw new IllegalStateException(error.getCause());
    } catch (ReflectiveOperationException | java.io.IOException error) {
      throw new IllegalStateException(error);
    }
    server.networkServer = listener(server);
    world = server.worldMngr[0];
  }

  /** MinecraftServer.stopServer: saves the players and both worlds and closes the region files. */
  void stop() {
    try {
      java.lang.reflect.Method stop = MinecraftServer.class.getDeclaredMethod("stopServer");
      stop.setAccessible(true);
      stop.invoke(server);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(error);
    }
  }

  /** A level.dat's world info: a new world's WorldInfo with the script's spawn, time and weather. */
  private static WorldInfo levelDat(LockstepScript script, long seed, String level) {
    WorldInfo info = new WorldInfo(seed, level);
    info.setSpawnPosition((int) script.spawn[0], (int) script.spawn[1], (int) script.spawn[2]);
    if (script.time != null)
      info.setWorldTime(script.time[0]);
    if (script.rain != null) {
      info.setRainTime((int) script.rain[0]);
      info.setIsRaining(script.rain[1] != 0);
    }
    if (script.thunder != null) {
      info.setThunderTime((int) script.thunder[0]);
      info.setIsThundering(script.thunder[1] != 0);
    }
    return info;
  }

  void select(int dimension) {
    if (script.version >= 2)
      world = server.worldMngr[dimension == 0 ? 0 : 1];
    else
      LockstepScript.require(dimension == 0, "a version-1 script has only the overworld");
  }

  void preload(int chunkX, int chunkZ) {
    world.chunkProviderServer.loadChunk(chunkX, chunkZ);
    while (world.func_6156_d()) {
    }
  }

  int[] spawn() {
    ChunkCoordinates spawn = world.getSpawnPoint();
    return new int[] {spawn.posX, spawn.posY, spawn.posZ};
  }

  void tickWorld() {
    AxisAlignedBB.clearBoundingBoxPool();
    Vec3D.initialize();
    if (script.version == 1) {
      world.tick();
      while (world.func_6156_d()) {
      }
      world.updateEntities();
      return;
    }
    ticks++; // MinecraftServer.deathTime
    for (int index = 0; index < (script.nether ? 2 : 1); index++) {
      WorldServer value = server.worldMngr[index];
      if (ticks % 20 == 0)
        server.configManager.sendPacketToAllPlayersInDimension(new Packet4UpdateTime(value.getWorldTime()),
            value.worldProvider.worldType);
      value.tick();
      while (value.func_6156_d()) {
      }
      value.updateEntities();
    }
  }

  void tickTail() {
    server.configManager.onTick();
    for (EntityTracker tracker : server.entityTracker)
      tracker.updateTrackedEntities();
    if (script.version >= 2)
      server.commandLineParser();
  }

  void network() {
    server.networkServer.handleNetworkListenThread();
  }

  int cell(int dimension, int x, int y, int z) {
    WorldServer value = server.worldMngr[dimension == 0 ? 0 : 1];
    if (y < 0 || y >= 128)
      return 0;
    if (!value.chunkProviderServer.chunkExists(x >> 4, z >> 4)) // never load a chunk for the client
      return 1;
    net.minecraft.src.Material material = value.getBlockMaterial(x, y, z);
    return material.isSolid() ? 1 : material.getIsLiquid() ? 2 : 0;
  }

  int height(int x, int z) {
    return world.getHeightValue(x, z);
  }

  long time() {
    return world.getWorldTime();
  }

  Random rand() {
    return world.rand;
  }

  int distHash() {
    return LockstepSeeds.readInt(world, World.class, "distHashCounter");
  }

  int ambient() {
    return LockstepSeeds.readInt(world, World.class, "ambientTickCountdown");
  }

  int[] weather() {
    WorldInfo info = world.getWorldInfo();
    return new int[] {info.getRainTime(), info.getIsRaining() ? 1 : 0, info.getThunderTime(),
        info.getIsThundering() ? 1 : 0};
  }

  int nextEntityId() {
    return LockstepSeeds.readInt(null, Entity.class, "nextEntityID");
  }
}
