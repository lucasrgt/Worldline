import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.util.Arrays;
import java.util.Collections;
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
 *
 * <p>{@code lazuli-loader} (alias {@code lazuli}): the lazuli-loader patches its init site into
 * startServer and its tick site into the run loop, the same points as ModLoaderMP's; the driver fires
 * each one through the loader's {@code lazuli.loader.core.Hooks} where the patched body would, when
 * the loader injected it (it injects a site only when an adapter listens).
 *
 * <p>{@code stationapi}: Fabric's own hook runs the mod entrypoints inside the MinecraftServer
 * constructor, so it needs no call. StationAPI's mixins into the startServer, initWorld and doTick
 * bodies the driver replaces are private handler methods of MinecraftServer; the twin calls each
 * (by the suffix of its mixin-generated name) where the patched body would: {@link #trackers} after
 * the two vanilla entity trackers, {@link #beforeWorlds} after the seed is read (data reload, init
 * finished, registry freeze), {@link #constant} and {@link #redirect} inside initWorld (world count,
 * flattened save handler, dimension index, overworld id, other worlds) and {@link #tickEnd} at the
 * end of doTick.
 */
final class LockstepLoaderHooks {
  private static String hooks = "none";
  private static Long modSeed;
  private static final Map<Path, String> OWNERS = new HashMap<>();
  private static final List<String> PINNED = new java.util.ArrayList<>();
  /** Directories of archives a pinned loader derives at run time; their classes are a mod's. */
  private static final List<Path> DERIVED = new java.util.ArrayList<>();
  private static final String LAZULI_HOOKS = "lazuli.loader.core.Hooks";

  static {
    Path policy = Paths.get("lockstep.policy");
    try {
      if (Files.isRegularFile(policy))
        for (String line : Files.readAllLines(policy, StandardCharsets.UTF_8)) {
          String[] part = line.split(" ", 4);
          if (part[0].equals("hooks"))
            hooks = part[1];
          else if (part[0].equals("mod-seed"))
            modSeed = Long.valueOf(part[1]);
          else if (part[0].equals("derived-dir"))
            DERIVED.add(Paths.get(line.substring(12)).toAbsolutePath().normalize());
          else if (part[0].equals("loader") || part[0].equals("mod")) {
            OWNERS.put(real(Paths.get(part[3])), part[1]);
            PINNED.add(part[0] + " " + part[1] + " " + part[2]);
          } else if (part[0].equals("derived") // a loader's remapped copy of a pinned mod: the mod owns it
              || part[0].equals("bridged")) // the archive a loader bridge writes keeps its mod's id
            OWNERS.put(real(Paths.get(part[3])), part[1]);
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

  /** The PIN's {@code loader.mod-seed}: the mod Random base seed of a vanilla script under a loader. */
  static Long modSeed() {
    return modSeed;
  }

  static boolean isForge125() {
    return hooks.equals("forge125");
  }

  static void init(Object server) {
    if (hooks.equals("modloadermp"))
      call(server, "Init");
    else if (lazuli())
      lazuli(server, "server.started");
  }

  /** The lazuli-loader hook family: {@code lazuli-loader}, or its alias {@code lazuli}. */
  private static boolean lazuli() {
    return hooks.equals("lazuli-loader") || hooks.equals("lazuli");
  }

  static void tick(Object server) {
    if (hooks.equals("modloadermp"))
      call(server, "OnTick");
    else if (lazuli())
      lazuli(server, "server.tick");
  }

  /** Fires a lazuli-loader site with the server as its one argument, when the loader injected it. */
  private static void lazuli(Object server, String site) {
    try {
      Class<?> core = Class.forName(LAZULI_HOOKS, true, server.getClass().getClassLoader());
      if ((Boolean) core.getMethod("injected", String.class).invoke(null, site))
        core.getMethod("fire", String.class, Object[].class).invoke(null, site, new Object[] {server});
    } catch (InvocationTargetException error) {
      throw new IllegalStateException("lazuli-loader site " + site + " failed", error.getCause());
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("lazuli-loader site " + site + " is unreachable", error);
    }
  }

  static void trackers(Object server) {
    if (hooks.equals("stationapi"))
      mixin(server, "stationapi_registerServerEntityTrackers", callback(server, true));
  }

  static void beforeWorlds(Object server) {
    if (hooks.equals("stationapi"))
      for (String handler : Arrays.asList("stationapi_loadData", "stationapi_endInit",
          "stationapi_freeze"))
        mixin(server, handler, callback(server, true));
  }

  static void tickEnd(Object server) {
    if (hooks.equals("stationapi"))
      mixin(server, "stationapi_endTick", callback(server, false));
  }

  /** A mixin {@code @ModifyConstant} or {@code @ModifyVariable} handler's int, or the value. */
  static int constant(Object server, String handler, int value) {
    return hooks.equals("stationapi") ? (Integer) mixin(server, handler, value) : value;
  }

  /** A mixin {@code @Redirect} handler's result, or null when no loader redirects the call. */
  static Object redirect(Object server, String handler, Object... arguments) {
    return hooks.equals("stationapi") ? mixin(server, handler, arguments) : null;
  }

  private static Object mixin(Object server, String handler, Object... arguments) {
    for (java.lang.reflect.Method method : server.getClass().getDeclaredMethods())
      if (method.getName().endsWith("$" + handler) && method.getParameterCount() == arguments.length)
        try {
          method.setAccessible(true);
          return method.invoke(server, arguments);
        } catch (InvocationTargetException error) {
          throw new IllegalStateException(handler + " failed", error.getCause());
        } catch (ReflectiveOperationException error) {
          throw new IllegalStateException(handler + " is unreachable", error);
        }
    throw new IllegalStateException("MinecraftServer has no mixin handler " + handler);
  }

  /** Mixin's CallbackInfo (or CallbackInfoReturnable) for a handler the twin calls. */
  private static Object callback(Object server, boolean returnable) {
    String name = "org.spongepowered.asm.mixin.injection.callback.CallbackInfo" + (returnable ? "Returnable" : "");
    try {
      return Class.forName(name, true, server.getClass().getClassLoader()).getConstructor(String.class,
          boolean.class).newInstance("lockstep", false);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(name + " is unreachable", error);
    }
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
    CodeSource source = type.getProtectionDomain().getCodeSource();
    if (source == null || OWNERS.isEmpty())
      return "minecraft";
    try {
      Path location = real(Paths.get(source.getLocation().toURI()));
      String owner = OWNERS.getOrDefault(location, "minecraft");
      for (Path dir : DERIVED)
        if (location.startsWith(real(dir)))
          owner = derivedOwner(location);
      String resource = type.getName().replace('.', '/') + ".class";
      int copies = Collections.list(type.getClassLoader().getResources(resource)).size();
      return copies > 1 ? "minecraft" : owner;
    } catch (java.net.URISyntaxException | IOException error) {
      throw new IllegalStateException(error);
    }
  }

  /**
   * A derived archive whose {@code META-INF/lazuli-derived-from} names the SHA-256 of a pinned
   * archive (a cross-era bridge writes one rewritten archive per mod archive) belongs to that
   * archive's descriptor id; any other derived archive (the 1.2.5 classes a bridge translates) to
   * {@code derived}.
   */
  private static String derivedOwner(Path location) {
    String source = null;
    try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(location.toFile())) {
      java.util.zip.ZipEntry entry = zip.getEntry("META-INF/lazuli-derived-from");
      if (entry != null)
        try (java.io.InputStream in = zip.getInputStream(entry)) {
          java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
          byte[] buffer = new byte[256];
          for (int read; (read = in.read(buffer)) > 0; )
            bytes.write(buffer, 0, read);
          source = new String(bytes.toByteArray(), StandardCharsets.UTF_8).trim();
        }
    } catch (IOException error) {
      throw new IllegalStateException("derived archive " + location + " is unreadable", error);
    }
    for (String line : PINNED) {
      String[] part = line.split(" ");
      if (part[2].equals(source))
        return part[1];
    }
    return "derived";
  }

  private static Path real(Path path) throws IOException {
    Path absolute = path.toAbsolutePath().normalize();
    return Files.exists(absolute) ? absolute.toRealPath() : absolute;
  }

  /** {@code kind id sha256} of every archive in the run's policy, sorted. */
  static List<String> pinned() {
    List<String> out = new java.util.ArrayList<>(PINNED);
    Collections.sort(out);
    return Collections.unmodifiableList(out);
  }

  /** The same for a version-3 script's loader and mod lines. */
  static List<String> pinned(LockstepScript script) {
    List<String> lines = new java.util.ArrayList<>();
    script.loaders.forEach(loader -> lines.add("loader " + loader));
    script.mods.forEach(mod -> lines.add("mod " + mod));
    Collections.sort(lines);
    return Collections.unmodifiableList(lines);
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
