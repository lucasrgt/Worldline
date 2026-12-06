import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Random;
import net.minecraft.server.MinecraftServer;

/**
 * Official-name 1.2.5 server world manager over the untouched 1.2.5 JAR: MinecraftServer.s/initWorld
 * (all three Anvil dimensions: 0, -1, 1; only the overworld preloaded) and doTick.
 */
final class OfficialLockstepWorlds {
  private final OfficialLockstepForge125 forge = new OfficialLockstepForge125();
  MinecraftServer server;
  gp world;
  LockstepScript script;
  private int ticks;

  void create(LockstepScript script, File directory) {
    this.script = script;
    if (LockstepLoaderHooks.isForge125()) {
      forge.create(this, script, directory);
      return;
    }
    ky.a(); // StatList.func_27092_a: MinecraftServer.main offset 0, which runs Block and Item <clinit>
    server = new MinecraftServer();
    LockstepSeeds.write(server, MinecraftServer.class, "A", new un(server));
    server.d = new sv(new File(directory, "server.properties"));
    LockstepSeeds.write(server, MinecraftServer.class, "y", server.d.a("server-ip", "")); // offset 110
    server.n = server.d.a("online-mode", true);
    server.o = server.d.a("spawn-animals", true);
    server.p = server.d.a("spawn-npcs", true);
    server.q = server.d.a("pvp", true);
    server.r = server.d.a("allow-flight", false);
    server.s = server.d.a("motd", "A Minecraft Server");
    LockstepSeeds.writeInt(server, MinecraftServer.class, "z", server.d.a("server-port", 25565)); // offset 244
    fk listener = LockstepSeeds.allocate(fk.class);
    listener.c = server;
    listener.b = true;
    LockstepSeeds.write(listener, fk.class, "g", new ArrayList<>());
    LockstepSeeds.write(listener, fk.class, "h", new ArrayList<>());
    LockstepSeeds.write(listener, fk.class, "i", new HashMap<>());
    server.c = listener;
    server.h = new jg(server);
    server.m[0] = new xa(server, 0);
    server.m[1] = new xa(server, -1);
    server.m[2] = new xa(server, 1);
    String level = server.d.a("level-name", "world");
    String seedText = server.d.a("level-seed", "");
    String typeText = server.d.a("level-type", "DEFAULT");
    long seed;
    try {
      seed = Long.parseLong(seedText);
    } catch (NumberFormatException error) {
      seed = seedText.hashCode();
    }
    ej worldType = ej.a(typeText);
    if (worldType == null)
      worldType = ej.b;
    int limit = (server.d.a("max-build-height", 256) + 8) / 16 * 16;
    server.t = Math.max(64, Math.min(256, limit));
    server.d.a("max-build-height", Integer.valueOf(server.t));
    server.e = new gp[3];
    server.g = new long[3][100];
    int gameType = ip.a(server.d.a("gamemode", 0));
    boolean structures = server.d.a("generate-structures", true);
    ip settings = new ip(seed, gameType, structures, false, worldType);
    ux save = new ux(directory, level, true);
    if (script.spawn != null) // the level.dat initWorld finds; every World constructor loads it
      save.a(levelDat(script, settings, level), new ArrayList<>()); // saveWorldInfoAndPlayer
    int difficulty = server.d.a("difficulty", 1);
    boolean monsters = server.d.a("spawn-monsters", true);
    for (int index = 0; index < 3; index++) {
      int dim = index == 1 ? -1 : index == 2 ? 1 : 0;
      server.e[index] = index == 0 ? new gp(server, save, level, dim, settings)
          : new hy(server, save, level, dim, settings, server.e[0]);
      server.e[index].a(new gk(server, server.e[index]));
      server.e[index].q = difficulty;
      server.e[index].a(monsters, server.o);
      server.e[index].s().d(gameType);
      server.h.a(server.e);
    }
    world = server.e[0];
  }

  /** A level.dat's world info: a new world's WorldInfo with the script's spawn, time and weather. */
  static fj levelDat(LockstepScript script, ip settings, String level) {
    fj info = new fj(settings, level); // WorldInfo
    info.a((int) script.spawn[0], (int) script.spawn[1], (int) script.spawn[2]); // setSpawnPosition
    if (script.time != null)
      info.a(script.time[0]); // setWorldTime
    if (script.rain != null) {
      info.c((int) script.rain[0]); // setRainTime
      info.b(script.rain[1] != 0); // setRaining
    }
    if (script.thunder != null) {
      info.b((int) script.thunder[0]); // setThunderTime
      info.a(script.thunder[1] != 0); // setThundering
    }
    return info;
  }

  void select(int dimension) {
    world = server.a(dimension);
  }

  /** initWorld preloads only dimension 0 ({@code for (i = 0; i < 1; i++)}); Forge preloads every one. */
  int[] preloadDimensions() {
    return LockstepLoaderHooks.isForge125() ? forge.dimensions(this) : new int[] {0};
  }

  void preload(int chunkX, int chunkZ) {
    world.G.c(chunkX, chunkZ);
    while (world.z()) {
    }
  }

  int[] spawn() {
    cf spawn = world.p();
    return new int[] {spawn.a, spawn.b, spawn.c};
  }

  void tickWorld() {
    ticks++;
    if (LockstepLoaderHooks.isForge125()) {
      forge.tickWorld(this, script, ticks);
      return;
    }
    fp.a();
    cj.a();
    for (int index = 0; index < server.e.length; index++) {
      if (index != 0 && !script.nether) // allow-nether gates the Nether and the End alike
        continue;
      gp value = server.e[index];
      if (ticks % 20 == 0)
        server.h.a(new iw(value.o()), value.t.g);
      value.h();
      while (value.z()) {
      }
      value.f();
    }
    drainIo();
  }

  void drainIo() {
    dk.a.a();
  }

  void tickTail() {
    if (LockstepLoaderHooks.isForge125()) {
      forge.tickTail(this);
      return;
    }
    server.h.b();
    for (xa tracker : server.m)
      tracker.a();
    server.b();
  }

  void network() {
    server.c.a();
  }

  int cell(int dimension, int x, int y, int z) {
    gp value = server.a(dimension);
    if (y < 0 || y >= 256)
      return 0;
    if (!value.G.a(x >> 4, z >> 4))
      return 1;
    na material = value.d(x, y, z);
    return material.a() ? 1 : material.d() ? 2 : 0;
  }

  int height(int x, int z) {
    return world.e(x, z);
  }

  long time() {
    return world.o();
  }

  Random rand() {
    return world.r;
  }

  int distHash() {
    return LockstepSeeds.readInt(world, ge.class, "g");
  }

  int ambient() {
    return LockstepSeeds.readInt(world, ge.class, "R");
  }

  int[] weather() {
    fj info = world.s();
    return new int[] {info.l(), info.k() ? 1 : 0, info.j(), info.i() ? 1 : 0};
  }

  int nextEntityId() {
    return LockstepSeeds.readInt(null, tv.class, "a");
  }
}
