import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import net.minecraft.server.MinecraftServer;

/**
 * Forge 3.3.8 / FML 1.2.5 bridge for OfficialLockstepWorlds. Forge replaces MinecraftServer's
 * fixed world/tracker arrays (e, g, m) with DimensionManager, worldTickTimes and per-world
 * entityTracker/playerManager fields; reflection keeps OfficialLockstepWorlds compilable against
 * the untouched official 1.2.5 server JAR while following Forge's s()/initWorld/w() bytecode:
 * initWorld builds the overworld first, then walks DimensionManager.getIDs() (a Hashtable keySet,
 * [1, -1, 0] for the three vanilla dimensions) to set up every world and again to preload every
 * one; doTick walks getIDs() each tick (non-zero ids only with allow-nether) and runs the entity
 * trackers in DimensionManager.getWorlds() order.
 */
final class OfficialLockstepForge125 {

  void create(OfficialLockstepWorlds worlds, LockstepScript script, File directory) {
    ky.a();
    MinecraftServer server = new MinecraftServer();
    worlds.server = server;
    ClassLoader loader = server.getClass().getClassLoader();
    LockstepSeeds.write(server, MinecraftServer.class, "A", new un(server));
    stabilizeFmlCollections(loader);
    LockstepLoaderHooks.preLoad(server);
    server.d = new sv(new File(directory, "server.properties"));
    server.n = server.d.a("online-mode", true);
    server.o = server.d.a("spawn-animals", true);
    server.p = server.d.a("spawn-npcs", true);
    server.q = server.d.a("pvp", true);
    server.r = server.d.a("allow-flight", false);
    server.s = server.d.a("motd", "A Minecraft Server");
    LockstepSeeds.write(server, MinecraftServer.class, "spawnProtectionSize",
        Integer.valueOf(server.d.a("spawn-protection-size", 16)));
    fk listener = LockstepSeeds.allocate(fk.class);
    listener.c = server;
    listener.b = true;
    LockstepSeeds.write(listener, fk.class, "g", new ArrayList<>());
    LockstepSeeds.write(listener, fk.class, "h", new ArrayList<>());
    LockstepSeeds.write(listener, fk.class, "i", new HashMap<>());
    server.c = listener;
    stabilizeForgeMaps(loader);
    LockstepLoaderHooks.loadComplete(loader);
    server.h = new jg(server);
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
    int gameType = ip.a(server.d.a("gamemode", 0));
    boolean structures = server.d.a("generate-structures", true);
    ip settings = new ip(seed, gameType, structures, false, worldType);
    ux save = new ux(directory, level, true);
    int difficulty = server.d.a("difficulty", 1);
    boolean monsters = server.d.a("spawn-monsters", true);
    gp overworld = new gp(server, save, level, 0, settings);
    Object tickTimes = LockstepSeeds.read(server, MinecraftServer.class, "worldTickTimes");
    for (int dim : ids(loader)) {
      gp value = dim == 0 ? overworld : new hy(server, save, level, dim, settings, overworld);
      value.a(new gk(server, value));
      value.q = difficulty;
      value.a(monsters, server.o);
      value.s().d(gameType);
      putEntry(tickTimes, Integer.valueOf(dim), new long[100]);
      fj info = value.s();
      if (script.time != null)
        info.a(script.time[0]);
      if (script.rain != null) {
        info.c((int) script.rain[0]);
        info.b(script.rain[1] != 0);
      }
      if (script.thunder != null) {
        info.b((int) script.thunder[0]);
        info.a(script.thunder[1] != 0);
      }
    }
    server.h.a(new gp[] {overworld});
    worlds.world = overworld;
  }

  /** initWorld's preload order: every id of DimensionManager.getIDs(), allow-nether or not. */
  int[] dimensions(OfficialLockstepWorlds worlds) {
    return ids(worlds.server.getClass().getClassLoader());
  }

  void tickWorld(OfficialLockstepWorlds worlds, LockstepScript script, int ticks) {
    ClassLoader loader = worlds.server.getClass().getClassLoader();
    LockstepLoaderHooks.preServerTick(loader);
    fp.a();
    cj.a();
    for (int dim : ids(loader)) {
      if (dim != 0 && !script.nether) // the allow-nether property
        continue;
      gp value = worlds.server.a(dim);
      if (ticks % 20 == 0)
        worlds.server.h.a(new iw(value.o()), value.t.g);
      LockstepLoaderHooks.preWorldTick(value);
      value.h();
      LockstepLoaderHooks.postWorldTick(value);
      while (value.z()) {
      }
      value.f();
    }
    worlds.drainIo();
  }

  void tickTail(OfficialLockstepWorlds worlds) {
    worlds.server.h.b();
    for (Object world : (Object[]) call(worlds.server.getClass().getClassLoader(), "getWorlds"))
      ((xa) LockstepSeeds.read(world, gp.class, "entityTracker")).a();
    worlds.server.b();
    LockstepLoaderHooks.postServerTick(worlds.server.getClass().getClassLoader());
  }

  /**
   * Replaces FMLCommonHandler's identity-keyed HashSets/HashMaps (tickHandlers, worldGenerators,
   * channelList, modChannels, activeChannels) and MinecraftForge's minecart maps with
   * LinkedHashSet/LinkedHashMap so multi-mod iteration order follows deterministic load order.
   */
  private static void stabilizeFmlCollections(ClassLoader loader) {
    try {
      Class<?> fml = Class.forName("cpw.mods.fml.common.FMLCommonHandler", true, loader);
      Object instance = fml.getMethod("instance").invoke(null);
      for (String setField : new String[] {"tickHandlers", "worldGenerators"})
        LockstepSeeds.write(instance, fml, setField, new LinkedHashSet<>());
      for (String mapField : new String[] {"channelList", "modChannels", "activeChannels"})
        LockstepSeeds.write(instance, fml, mapField, new java.util.LinkedHashMap<>());
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("stabilizing FML collections failed", error);
    }
  }

  private static void stabilizeForgeMaps(ClassLoader loader) {
    try {
      Class.forName("vz", true, loader);
      Class<?> mf = Class.forName("forge.MinecraftForge", true, loader);
      for (String mapField : new String[] {"itemForMinecart", "minecartForItem"}) {
        Map<?, ?> current = (Map<?, ?>) LockstepSeeds.read(null, mf, mapField);
        LockstepSeeds.write(null, mf, mapField, new java.util.LinkedHashMap<>(current));
      }
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("stabilizing Forge minecart maps failed", error);
    }
  }

  private static void putEntry(Object map, Object key, Object value) {
    try {
      Map.class.getMethod("put", Object.class, Object.class).invoke(map, key, value);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("Map.put failed", error);
    }
  }

  private static int[] ids(ClassLoader loader) {
    return Arrays.stream((Integer[]) call(loader, "getIDs")).mapToInt(Integer::intValue).toArray();
  }

  private static Object call(ClassLoader loader, String method) {
    try {
      return Class.forName("forge.DimensionManager", true, loader).getMethod(method).invoke(null);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("forge.DimensionManager." + method + " failed", error);
    }
  }
}
