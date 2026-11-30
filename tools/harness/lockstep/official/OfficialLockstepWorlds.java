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

  void create(LockstepScript script, File directory) {
    this.script = script;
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
    server.e = new dp[2]; // worldMngr
    world = new dp(server, new ie(directory, "world", true), "world", 0, script.seed); // SaveOldDir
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
    server.l = server.d.a("online-mode", true); // onlineMode, getBooleanProperty
    server.m = server.d.a("spawn-animals", true); // spawnPeacefulMobs
    server.n = server.d.a("pvp", true); // pvpOn
    server.o = server.d.a("allow-flight", false); // allowFlight
    cu listener = LockstepSeeds.allocate(cu.class); // NetworkListenThread
    listener.c = server; // mcServer
    listener.b = true; // field_973_b
    LockstepSeeds.write(listener, cu.class, "g", new java.util.ArrayList<>()); // pendingConnections
    LockstepSeeds.write(listener, cu.class, "h", new java.util.ArrayList<>()); // playerList
    server.c = listener; // networkServer
    server.f = new fc(server); // configManager
    server.k[0] = new nl(server, 0); // entityTracker
    server.k[1] = new nl(server, -1);
    server.e = new dp[2]; // worldMngr
    String level = server.d.a("level-name", "world"); // getStringProperty
    String seedText = server.d.a("level-seed", "");
    long seed;
    try {
      seed = Long.parseLong(seedText);
    } catch (NumberFormatException error) {
      seed = seedText.hashCode();
    }
    ie save = new ie(directory, level, true); // SaveOldDir
    for (int index = 0; index < 2; index++) {
      server.e[index] = index == 0 ? new dp(server, save, level, 0, seed)
          : new eg(server, save, level, -1, seed, server.e[0]); // WorldServerMulti
      server.e[index].a(new dm(server, server.e[index])); // addWorldAccess(WorldManager)
      boolean monsters = server.d.a("spawn-monsters", true);
      server.e[index].q = monsters ? 1 : 0; // difficultySetting
      server.e[index].a(monsters, server.m); // setAllowedSpawnTypes
      server.f.a(server.e); // setPlayerManager
    }
    for (dp value : server.e) {
      ct info = value.q(); // getWorldInfo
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
    }
    world = server.e[0];
  }

  void select(int dimension) {
    if (script.version >= 2)
      world = server.e[dimension == 0 ? 0 : 1];
    else
      LockstepScript.require(dimension == 0, "a version-1 script has only the overworld");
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
    for (int index = 0; index < (script.nether ? 2 : 1); index++) {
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
