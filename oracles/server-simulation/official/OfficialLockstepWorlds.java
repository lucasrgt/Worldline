import java.io.File;
import java.util.Random;
import net.minecraft.server.MinecraftServer;

/**
 * Official twin of MappedLockstepWorlds: builds the unstarted MinecraftServer and its worlds, runs
 * the doTick phases, and answers the world-level queries of the selected world.
 */
final class OfficialLockstepWorlds {
  MinecraftServer server;
  dp world; // WorldServer
  LockstepScript script;
  private int ticks;
  /** Counts tickWorld calls, so observation caches know when the world may have changed. */
  int generation;

  void create(LockstepScript script, File directory) {
    this.script = script;
    gg.a(); // StatList.func_27092_a: MinecraftServer.main offset 0, which runs Block and Item <clinit>
    if (script.ownStart) {
      ownStart(script);
      return;
    }
    if (script.version >= 2) {
      createServer(script, directory);
      return;
    }
    server = new MinecraftServer();
    LockstepLoaderHooks.init(server);
    server.d = new ky(new File(directory, "server.properties")); // propertyManagerObj
    server.m = script.mobs; // spawnPeacefulMobs
    server.f = new fc(server); // configManager
    server.k[0] = new nl(server, 0); // entityTracker
    server.k[1] = new nl(server, -1);
    LockstepLoaderHooks.trackers(server);
    LockstepLoaderHooks.beforeWorlds(server);
    server.e = new dp[2]; // worldMngr
    Object flattened = LockstepLoaderHooks.redirect(server, "stationapi_flatten", directory, "world", true);
    world = new dp(server, flattened != null ? (ie) flattened : new ie(directory, "world", true), "world", 0,
        script.seed); // SaveOldDir
    server.e[0] = world;
    world.a(new dm(server, world)); // addWorldAccess(WorldManager)
    world.q = script.mobs ? 1 : 0; // difficultySetting
    world.a(script.mobs, script.mobs); // setAllowedSpawnTypes
    server.f.a(server.e); // setPlayerManager
  }

  private void createServer(LockstepScript script, File directory) {
    server = new MinecraftServer();
    LockstepSeeds.write(server, MinecraftServer.class, "p", new mc(server)); // commandHandler
    LockstepLoaderHooks.init(server); // where a loader's patched startServer initializes it
    server.d = new ky(new File(directory, "server.properties")); // propertyManagerObj
    server.d.a("server-ip", ""); // startServer offset 110, read before online-mode
    server.l = server.d.a("online-mode", true); // onlineMode, getBooleanProperty
    server.m = server.d.a("spawn-animals", true); // spawnPeacefulMobs
    server.n = server.d.a("pvp", true); // pvpOn
    server.o = server.d.a("allow-flight", false); // allowFlight
    server.d.a("server-port", 25565); // startServer offset 192, the port NetworkListenThread would bind
    server.c = listener(server); // networkServer
    server.f = new fc(server); // configManager
    server.k[0] = new nl(server, 0); // entityTracker
    server.k[1] = new nl(server, -1);
    LockstepLoaderHooks.trackers(server);
    String level = server.d.a("level-name", "world"); // getStringProperty
    String seedText = server.d.a("level-seed", "");
    long seed;
    try {
      seed = Long.parseLong(seedText);
    } catch (NumberFormatException error) {
      seed = seedText.hashCode();
    }
    LockstepLoaderHooks.beforeWorlds(server);
    server.e = new dp[LockstepLoaderHooks.constant(server, "stationapi_modifyDimensionsSize", 2)]; // worldMngr
    Object flattened = LockstepLoaderHooks.redirect(server, "stationapi_flatten", directory, level, true);
    ie save = flattened != null ? (ie) flattened : new ie(directory, level, true); // SaveOldDir
    if (script.spawn != null) // the level.dat initWorld finds; every World constructor loads it
      save.a(levelDat(script, seed, level), new java.util.ArrayList<>()); // func_22095_a
    LockstepFaults.beforeWorlds(); // tick-0 fault inputs, before any World reads the save
    for (int index = 0; index < server.e.length; index++) {
      LockstepLoaderHooks.constant(server, "stationapi_captureDimensionIndex", index);
      Object other = index == 0 ? null : LockstepLoaderHooks.redirect(server,
          "stationapi_instantiateOtherServerWorld", server, save, level, -1, seed, server.e[0]);
      server.e[index] = index == 0
          ? new dp(server, save, level, LockstepLoaderHooks.constant(server, "stationapi_modifyOverworldId", 0), seed)
          : other != null ? (dp) other : new eg(server, save, level, -1, seed, server.e[0]); // WorldServerMulti
      server.e[index].a(new dm(server, server.e[index])); // addWorldAccess(WorldManager)
      boolean monsters = server.d.a("spawn-monsters", true);
      server.e[index].q = monsters ? 1 : 0; // difficultySetting
      server.e[index].a(monsters, server.m); // setAllowedSpawnTypes
      server.f.a(server.e); // setPlayerManager
    }
    world = server.e[0];
  }

  /** The NetworkListenThread without its ServerSocket and accept thread. */
  private static cu listener(MinecraftServer server) {
    cu listener = LockstepSeeds.allocate(cu.class); // NetworkListenThread
    listener.c = server; // mcServer
    listener.b = true; // field_973_b
    LockstepSeeds.write(listener, cu.class, "g", new java.util.ArrayList<>()); // pendingConnections
    LockstepSeeds.write(listener, cu.class, "h", new java.util.ArrayList<>()); // playerList
    return listener;
  }

  /**
   * {@code start server}: MinecraftServer.startServer itself, in the run directory, with the port the
   * system gives it. Its accept thread then ends, and the twin's socketless listener takes over.
   */
  private void ownStart(LockstepScript script) {
    server = new MinecraftServer();
    try {
      java.lang.reflect.Method start = MinecraftServer.class.getDeclaredMethod("c");
      start.setAccessible(true);
      LockstepScript.require((Boolean) start.invoke(server), "startServer failed");
      cu bound = server.c;
      bound.b = false;
      ((java.net.ServerSocket) LockstepSeeds.read(bound, cu.class, "d")).close();
    } catch (java.lang.reflect.InvocationTargetException error) {
      if (error.getCause() instanceof IllegalArgumentException)
        throw (IllegalArgumentException) error.getCause();
      throw new IllegalStateException(error.getCause());
    } catch (ReflectiveOperationException | java.io.IOException error) {
      throw new IllegalStateException(error);
    }
    server.c = listener(server);
    world = server.e[0];
  }

  /** MinecraftServer.stopServer: saves the players and both worlds and closes the region files. */
  void stop() {
    try {
      java.lang.reflect.Method stop = MinecraftServer.class.getDeclaredMethod("g");
      stop.setAccessible(true);
      stop.invoke(server);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(error);
    }
  }

  /** A level.dat's world info: a new world's WorldInfo with the script's spawn, time and weather. */
  private static ct levelDat(LockstepScript script, long seed, String level) {
    ct info = new ct(seed, level); // WorldInfo
    info.a((int) script.spawn[0], (int) script.spawn[1], (int) script.spawn[2]); // setSpawnPosition
    if (script.time != null)
      info.a(script.time[0]); // setWorldTime
    if (script.rain != null) {
      info.c((int) script.rain[0]); // setRainTime
      info.b(script.rain[1] != 0); // setIsRaining
    }
    if (script.thunder != null) {
      info.b((int) script.thunder[0]); // setThunderTime
      info.a(script.thunder[1] != 0); // setIsThundering
    }
    return info;
  }

  void select(int dimension) {
    if (script.version >= 2)
      world = server.e[index(dimension)];
    else
      LockstepScript.require(dimension == 0, "a version-1 script has only the overworld");
  }

  /** The world of a dimension: the overworld, the nether, or a world a loader adds. */
  private int index(int dimension) {
    for (int index = 0; index < server.e.length; index++)
      if (server.e[index].t.g == dimension) // worldProvider.worldType
        return index;
    throw new IllegalStateException("no world of dimension " + dimension);
  }

  /** Dimensions of the worlds past the nether that initWorld preloads and doTick ticks. */
  int[] extraDimensions() {
    if (script.version < 2 || !script.nether)
      return new int[0];
    int[] extra = new int[server.e.length - 2];
    for (int index = 2; index < server.e.length; index++)
      extra[index - 2] = server.e[index].t.g;
    return extra;
  }

  void preload(int chunkX, int chunkZ) {
    world.C.c(chunkX, chunkZ); // chunkProviderServer.loadChunk
    while (world.f()) { // func_6156_d
    }
  }

  int[] spawn() {
    ay spawn = world.n(); // getSpawnPoint
    return new int[] {spawn.a, spawn.b, spawn.c};
  }

  void tickWorld() {
    generation++;
    LockstepLoaderHooks.tick(server); // a loader's run-loop hook, before doTick
    cz.a(); // AxisAlignedBB.clearBoundingBoxPool
    ba.a(); // Vec3D.initialize
    if (script.version == 1) {
      world.h(); // tick
      while (world.f()) {
      }
      world.e(); // updateEntities
      return;
    }
    ticks++; // MinecraftServer.deathTime
    for (int index = 0; index < (script.nether ? server.e.length : 1); index++) {
      dp value = server.e[index];
      if (ticks % 20 == 0) // sendPacketToAllPlayersInDimension(Packet4UpdateTime, worldProvider.worldType)
        server.f.a(new ew(value.m()), value.t.g);
      value.h();
      while (value.f()) {
      }
      value.e();
    }
  }

  void tickTail() {
    server.f.b(); // configManager.onTick
    for (nl tracker : server.k)
      tracker.a(); // updateTrackedEntities
    if (script.version >= 2)
      server.b(); // commandLineParser
    LockstepLoaderHooks.tickEnd(server); // a loader's hook at the end of doTick
  }

  void network() {
    server.c.a(); // networkServer.handleNetworkListenThread
  }

  int cell(int dimension, int x, int y, int z) {
    dp value = server.e[dimension == 0 ? 0 : 1];
    if (y < 0 || y >= 128)
      return 0;
    if (!value.C.a(x >> 4, z >> 4)) // chunkProviderServer.chunkExists: never load a chunk for the client
      return 1;
    hj material = value.d(x, y, z); // getBlockMaterial
    return material.a() ? 1 : material.d() ? 2 : 0; // isSolid, getIsLiquid
  }

  int height(int x, int z) {
    return world.d(x, z); // getHeightValue
  }

  long time() {
    return world.m(); // getWorldTime
  }

  Random rand() {
    return world.r;
  }

  int distHash() {
    return LockstepSeeds.readInt(world, dj.class, "g"); // distHashCounter
  }

  int ambient() {
    return LockstepSeeds.readInt(world, dj.class, "Q");
  }

  int[] weather() {
    ct info = world.q(); // getWorldInfo
    return new int[] {info.m(), info.l() ? 1 : 0, info.k(), info.j() ? 1 : 0};
  }

  int nextEntityId() {
    return LockstepSeeds.readInt(null, lq.class, "a"); // Entity.nextEntityID
  }
}
