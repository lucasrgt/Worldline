import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Loader entry points the real server reaches from code the lockstep driver replaces, and the
 * archive that owns each class. Both come from the run directory's {@code lockstep.policy}
 * ({@code hooks NAME}, {@code loader}/{@code mod} lines); a vanilla run has neither.
 *
 * <p>{@code modloadermp}: the ModLoaderMP server's patched MinecraftServer calls
 * {@code ModLoader.Init(server)} in startServer right after the console handler is created, and
 * {@code ModLoader.OnTick(server)} at the top of every run-loop pass, before the passes that run
 * doTick. The driver calls Init at the same point of setup and OnTick once before each tick: the
 * real call rate depends on the wall clock (one pass per millisecond of sleep), so the oracle fixes
 * it at one per tick, the rate a server that is never behind settles to for clocked hooks.
 */
final class LockstepLoaderHooks {
  private static String hooks = "none";
  private static final Map<Path, String> OWNERS = new HashMap<>();
  private static final List<String> PINNED = new java.util.ArrayList<>();

  static {
    Path policy = Path.of("lockstep.policy");
    try {
      if (Files.isRegularFile(policy))
        for (String line : Files.readAllLines(policy, StandardCharsets.UTF_8)) {
          String[] part = line.split(" ", 4);
          if (part[0].equals("hooks"))
            hooks = part[1];
          else if (part[0].equals("loader") || part[0].equals("mod")) {
            OWNERS.put(Path.of(part[3]).toAbsolutePath().normalize(), part[1]);
            PINNED.add(part[0] + " " + part[1] + " " + part[2]);
          }
        }
    } catch (IOException error) {
      throw new ExceptionInInitializerError(error);
    }
  }

  private LockstepLoaderHooks() {
  }

  static boolean active() {
    return !hooks.equals("none");
  }

  static boolean isForge125() {
    return hooks.equals("forge125");
  }

  static void init(Object server) {
    if (hooks.equals("modloadermp"))
      call(server, "Init");
  }

  static void tick(Object server) {
    if (hooks.equals("modloadermp"))
      call(server, "OnTick");
  }

  static void preLoad(Object server) {
    if (isForge125())
      callFml(server.getClass().getClassLoader(), "onPreLoad",
          new Class<?>[] {server.getClass()}, server);
  }

  static void loadComplete(ClassLoader loader) {
    if (isForge125())
      callFml(loader, "onLoadComplete", new Class<?>[0]);
  }

  static void worldLoadTick(ClassLoader loader) {
    if (isForge125())
      callFml(loader, "onWorldLoadTick", new Class<?>[0]);
  }

  static void preServerTick(ClassLoader loader) {
    if (isForge125())
      callFml(loader, "onPreServerTick", new Class<?>[0]);
  }

  static void postServerTick(ClassLoader loader) {
    if (isForge125())
      callFml(loader, "onPostServerTick", new Class<?>[0]);
  }

  static void preWorldTick(Object world) {
    if (isForge125())
      callFmlWorld(world, "onPreWorldTick");
  }

  static void postWorldTick(Object world) {
    if (isForge125())
      callFmlWorld(world, "onPostWorldTick");
  }

  /**
   * Descriptor id of the archive that defined a class, or {@code minecraft} for a game class and
   * for a loader class that replaces an official class of the same name (a jar-mod override).
   */
  static String owner(Class<?> type) {
    if (type == null)
      return "minecraft";
    var source = type.getProtectionDomain().getCodeSource();
    if (source == null || OWNERS.isEmpty())
      return "minecraft";
    try {
      Path location = Path.of(source.getLocation().toURI()).toAbsolutePath().normalize();
      String owner = OWNERS.getOrDefault(location, "minecraft");
      String resource = type.getName().replace('.', '/') + ".class";
      int copies = java.util.Collections.list(type.getClassLoader().getResources(resource)).size();
      return copies > 1 ? "minecraft" : owner;
    } catch (java.net.URISyntaxException | IOException error) {
      throw new IllegalStateException(error);
    }
  }

  /** {@code kind id sha256} of every archive in the run's policy, sorted. */
  static List<String> pinned() {
    return PINNED.stream().sorted().toList();
  }

  /** The same for a version-3 script's loader and mod lines. */
  static List<String> pinned(LockstepScript script) {
    List<String> lines = new java.util.ArrayList<>();
    script.loaders.forEach(loader -> lines.add("loader " + loader));
    script.mods.forEach(mod -> lines.add("mod " + mod));
    return lines.stream().sorted().toList();
  }

  private static void call(Object server, String name) {
    try {
      Class.forName("ModLoader", true, server.getClass().getClassLoader()).getMethod(name, server.getClass())
          .invoke(null, server);
    } catch (InvocationTargetException error) {
      throw new IllegalStateException("ModLoader." + name + " failed", error.getCause());
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("ModLoader." + name + " is unreachable", error);
    }
  }

  private static void callFml(ClassLoader loader, String name, Class<?>[] types, Object... args) {
    try {
      Class<?> handler = Class.forName("cpw.mods.fml.server.FMLServerHandler", true, loader);
      Object instance = handler.getMethod("instance").invoke(null);
      handler.getMethod(name, types).invoke(instance, args);
    } catch (InvocationTargetException error) {
      throw new IllegalStateException("FMLServerHandler." + name + " failed", error.getCause());
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("FMLServerHandler." + name + " is unreachable", error);
    }
  }

  private static void callFmlWorld(Object world, String name) {
    ClassLoader loader = world.getClass().getClassLoader();
    try {
      Class<?> worldType = Class.forName("ge", false, loader);
      callFml(loader, name, new Class<?>[] {worldType}, world);
    } catch (ClassNotFoundException error) {
      throw new IllegalStateException("World class ge is unreachable", error);
    }
  }
}
