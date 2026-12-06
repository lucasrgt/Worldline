import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Random;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.AnvilSaveHandler;
import net.minecraft.src.AxisAlignedBB;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.ConsoleCommandHandler;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityTracker;
import net.minecraft.src.Material;
import net.minecraft.src.MathHelper;
import net.minecraft.src.NetworkListenThread;
import net.minecraft.src.Packet4UpdateTime;
import net.minecraft.src.PropertyManager;
import net.minecraft.src.ServerConfigurationManager;
import net.minecraft.src.StatList;
import net.minecraft.src.ThreadedFileIOBase;
import net.minecraft.src.Vec3D;
import net.minecraft.src.World;
import net.minecraft.src.WorldInfo;
import net.minecraft.src.WorldManager;
import net.minecraft.src.WorldServer;
import net.minecraft.src.WorldServerMulti;
import net.minecraft.src.WorldSettings;
import net.minecraft.src.WorldType;

/**
 * Mapped 1.2.5 server world manager: reproduces MinecraftServer.startServer, initWorld (all three
 * Anvil dimensions: Overworld 0, Nether -1, End 1) and doTick without sockets or worker threads.
 */
final class MappedLockstepWorlds {
  MinecraftServer server;
  WorldServer world;
  LockstepScript script;
  private int ticks;

  void create(LockstepScript script, File directory) {
    this.script = script;
    StatList.func_27092_a(); // MinecraftServer.main offset 0, which runs Block and Item <clinit>
    server = new MinecraftServer();
    LockstepSeeds.write(server, MinecraftServer.class, "commandHandler", new ConsoleCommandHandler(server));
    server.propertyManagerObj = new PropertyManager(new File(directory, "server.properties"));
    LockstepSeeds.write(server, MinecraftServer.class, "hostname",
        server.propertyManagerObj.getStringProperty("server-ip", "")); // startServer offset 110
    server.onlineMode = server.propertyManagerObj.getBooleanProperty("online-mode", true);
    server.spawnPeacefulMobs = server.propertyManagerObj.getBooleanProperty("spawn-animals", true);
    server.field_44002_p = server.propertyManagerObj.getBooleanProperty("spawn-npcs", true);
    server.pvpOn = server.propertyManagerObj.getBooleanProperty("pvp", true);
    server.allowFlight = server.propertyManagerObj.getBooleanProperty("allow-flight", false);
    server.motd = server.propertyManagerObj.getStringProperty("motd", "A Minecraft Server");
    LockstepSeeds.writeInt(server, MinecraftServer.class, "serverPort",
        server.propertyManagerObj.getIntProperty("server-port", 25565)); // startServer offset 244
    NetworkListenThread listener = LockstepSeeds.allocate(NetworkListenThread.class);
    listener.mcServer = server;
    listener.isListening = true;
    LockstepSeeds.write(listener, NetworkListenThread.class, "pendingConnections", new ArrayList<>());
    LockstepSeeds.write(listener, NetworkListenThread.class, "playerList", new ArrayList<>());
    LockstepSeeds.write(listener, NetworkListenThread.class, "field_35506_i", new HashMap<>());
    server.networkServer = listener;
    server.configManager = new ServerConfigurationManager(server);
    server.entityTracker[0] = new EntityTracker(server, 0);
    server.entityTracker[1] = new EntityTracker(server, -1);
    server.entityTracker[2] = new EntityTracker(server, 1);
    String level = server.propertyManagerObj.getStringProperty("level-name", "world");
    String seedText = server.propertyManagerObj.getStringProperty("level-seed", "");
    String typeText = server.propertyManagerObj.getStringProperty("level-type", "DEFAULT");
    long seed;
    try {
      seed = Long.parseLong(seedText);
    } catch (NumberFormatException error) {
      seed = seedText.hashCode();
    }
    WorldType worldType = WorldType.parseWorldType(typeText);
    if (worldType == null)
      worldType = WorldType.DEFAULT;
    int limit = server.propertyManagerObj.getIntProperty("max-build-height", 256);
    server.buildLimit = MathHelper.clamp_int((limit + 8) / 16 * 16, 64, 256);
    server.propertyManagerObj.setProperty("max-build-height", Integer.valueOf(server.buildLimit));
    server.worldMngr = new WorldServer[3];
    server.field_40028_g = new long[3][100];
    int gameType = WorldSettings.validGameType(server.propertyManagerObj.getIntProperty("gamemode", 0));
    boolean structures = server.propertyManagerObj.getBooleanProperty("generate-structures", true);
    WorldSettings settings = new WorldSettings(seed, gameType, structures, false, worldType);
    AnvilSaveHandler save = new AnvilSaveHandler(directory, level, true);
    if (script.spawn != null) // the level.dat initWorld finds; every World constructor loads it
      save.saveWorldInfoAndPlayer(levelDat(script, settings, level), new java.util.ArrayList<>());
    int difficulty = server.propertyManagerObj.getIntProperty("difficulty", 1);
    boolean monsters = server.propertyManagerObj.getBooleanProperty("spawn-monsters", true);
    for (int index = 0; index < 3; index++) {
      int dim = index == 1 ? -1 : index == 2 ? 1 : 0;
      server.worldMngr[index] = index == 0 ? new WorldServer(server, save, level, dim, settings)
          : new WorldServerMulti(server, save, level, dim, settings, server.worldMngr[0]);
      server.worldMngr[index].addWorldAccess(new WorldManager(server, server.worldMngr[index]));
      server.worldMngr[index].difficultySetting = difficulty;
      server.worldMngr[index].setAllowedSpawnTypes(monsters, server.spawnPeacefulMobs);
      server.worldMngr[index].getWorldInfo().setGameType(gameType);
      server.configManager.setPlayerManager(server.worldMngr);
    }
    world = server.worldMngr[0];
  }

  /** A level.dat's world info: a new world's WorldInfo with the script's spawn, time and weather. */
  static WorldInfo levelDat(LockstepScript script, WorldSettings settings, String level) {
    WorldInfo info = new WorldInfo(settings, level);
    info.setSpawnPosition((int) script.spawn[0], (int) script.spawn[1], (int) script.spawn[2]);
    if (script.time != null)
      info.setWorldTime(script.time[0]);
    if (script.rain != null) {
      info.setRainTime((int) script.rain[0]);
      info.setRaining(script.rain[1] != 0);
    }
    if (script.thunder != null) {
      info.setThunderTime((int) script.thunder[0]);
      info.setThundering(script.thunder[1] != 0);
    }
    return info;
  }

  void select(int dimension) {
    world = server.getWorldManager(dimension);
  }

  /** initWorld preloads only dimension 0 ({@code for (i = 0; i < 1; i++)}). */
  int[] preloadDimensions() {
    return new int[] {0};
  }

  void preload(int chunkX, int chunkZ) {
    world.chunkProviderServer.loadChunk(chunkX, chunkZ);
    while (world.updatingLighting()) {
    }
  }

  int[] spawn() {
    ChunkCoordinates spawn = world.getSpawnPoint();
    return new int[] {spawn.posX, spawn.posY, spawn.posZ};
  }

  void tickWorld() {
    AxisAlignedBB.clearBoundingBoxPool();
    Vec3D.initialize();
    ticks++;
    for (int index = 0; index < server.worldMngr.length; index++) {
      if (index != 0 && !script.nether) // allow-nether gates the Nether and the End alike
        continue;
      WorldServer value = server.worldMngr[index];
      if (ticks % 20 == 0)
        server.configManager.sendPacketToAllPlayersInDimension(new Packet4UpdateTime(value.getWorldTime()),
            value.worldProvider.worldType);
      value.tick();
      while (value.updatingLighting()) {
      }
      value.updateEntities();
    }
    drainIo();
  }

  void drainIo() {
    try {
      ThreadedFileIOBase.threadedIOInstance.waitForFinish();
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted waiting for ThreadedFileIOBase", error);
    }
  }

  void tickTail() {
    server.configManager.onTick();
    for (EntityTracker tracker : server.entityTracker)
      tracker.updateTrackedEntities();
    server.commandLineParser();
  }

  void network() {
    server.networkServer.handleNetworkListenThread();
  }

  int cell(int dimension, int x, int y, int z) {
    WorldServer value = server.getWorldManager(dimension);
    if (y < 0 || y >= 256)
      return 0;
    if (!value.chunkProviderServer.chunkExists(x >> 4, z >> 4))
      return 1;
    Material material = value.getBlockMaterial(x, y, z);
    return material.isSolid() ? 1 : material.isLiquid() ? 2 : 0;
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
    return LockstepSeeds.readInt(world, World.class, "updateLCG");
  }

  int ambient() {
    return LockstepSeeds.readInt(world, World.class, "ambientTickCountdown");
  }

  int[] weather() {
    WorldInfo info = world.getWorldInfo();
    return new int[] {info.getRainTime(), info.isRaining() ? 1 : 0, info.getThunderTime(),
        info.isThundering() ? 1 : 0};
  }

  int nextEntityId() {
    return LockstepSeeds.readInt(null, Entity.class, "nextEntityID");
  }
}
