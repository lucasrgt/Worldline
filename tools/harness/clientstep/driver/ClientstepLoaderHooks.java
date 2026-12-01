package net.minecraft.src;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Loader lifecycle hooks and archive ownership for client lockstep variants. Reads
 * {@code clientstep.policy} from the run directory; vanilla runs have no policy file, so every
 * hook is a no-op and every class owner is {@code minecraft}.
 */
final class ClientstepLoaderHooks {
  private static String hooks = "none";
  private static Long modSeed;
  private static Field flattenedSectionsField;
  private static Method sectionContainerMethod;
  private static Method sectionMetaMethod;
  private static Field containerDataField;
  private static Field containerPaletteField;
  private static Field containerStorageField;
  private static Method storageGetDataMethod;
  private static Method paletteGetSizeMethod;
  private static Method paletteGetMethod;
  private static Field nibbleDataField;
  private static final Map<Path, String> OWNERS = new HashMap<Path, String>();
  private static final List<String> PINNED = new ArrayList<String>();

  static {
    Path policy = Paths.get("clientstep.policy");
    try {
      if (Files.isRegularFile(policy)) {
        List<String> lines = Files.readAllLines(policy, StandardCharsets.UTF_8);
        for (int i = 0; i < lines.size(); i++) {
          String[] part = lines.get(i).split(" ", 4);
          if (part[0].equals("hooks"))
            hooks = part[1];
          else if (part[0].equals("mod-seed"))
            modSeed = Long.valueOf(part[1]);
          else if (part[0].equals("loader") || part[0].equals("mod")) {
            OWNERS.put(real(Paths.get(part[3])), part[1]);
            PINNED.add(part[0] + " " + part[1] + " " + part[2]);
          }
        }
      }
    } catch (IOException error) {
      throw new ExceptionInInitializerError(error);
    }
  }

  private ClientstepLoaderHooks() {
  }

  static boolean active() {
    return !hooks.equals("none");
  }

  static boolean isModLoaderMp() {
    return hooks.equals("modloadermp");
  }

  static boolean isStationApi() {
    return hooks.equals("stationapi");
  }

  static Long modSeed() {
    return modSeed;
  }

  static void beforeClient(File directory) {
    if (!isStationApi())
      return;
    try {
      Class<?> launcher = Class.forName(
          "net.fabricmc.loader.impl.game.minecraft.applet.AppletLauncher",
          true, ClientstepLoaderHooks.class.getClassLoader());
      Field field = launcher.getField("gameDir");
      field.set(null, directory);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("failed to set AppletLauncher.gameDir", error);
    }
  }

  static void beforeBoot(net.minecraft.client.Minecraft mc, File directory) {
    // Fabric's EntrypointPatch invokes Hooks.startClient inside Minecraft.<init>.
  }

  static ISaveFormat saveLoader(net.minecraft.client.Minecraft mc, File savesDir, boolean flat) {
    if (!isStationApi())
      return flat ? new ClientstepFlatWorld.Saves(savesDir) : new SaveConverterMcRegion(savesDir);
    final ISaveFormat base = (ISaveFormat) mixin(mc, "stationapi_injectCustomWorldStorage", savesDir);
    if (!flat)
      return base;
    return (ISaveFormat) Proxy.newProxyInstance(ISaveFormat.class.getClassLoader(),
        new Class<?>[] {ISaveFormat.class}, new InvocationHandler() {
          public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            try {
              Object result = method.invoke(base, args);
              if (method.getReturnType() == ISaveHandler.class && result instanceof ISaveHandler)
                return new ClientstepFlatWorld((ISaveHandler) result);
              return result;
            } catch (InvocationTargetException error) {
              throw error.getCause();
            }
          }
        });
  }

  static void afterTextures(net.minecraft.client.Minecraft mc) {
    if (!isStationApi())
      return;
    mixin(mc, "stationapi_initDimensions", callback(mc));
    mixin(mc, "stationapi_textureManagerInit", callback(mc));
  }

  static void afterBoot(net.minecraft.client.Minecraft mc) {
    if (isStationApi()) {
      mixin(mc, "stationapi_applyReloadsAndWait", callback(mc));
      mixin(mc, "stationapi_endInit", callback(mc));
      mixin(mc, "stationapi_freeze", callback(mc));
    } else if (isModLoaderMp()) {
      callModLoader(mc, "OnTick");
      callModLoaderMpInit(mc.getClass().getClassLoader());
    }
  }

  static void afterTick(net.minecraft.client.Minecraft mc) {
    if (isModLoaderMp() && (mc.entityRenderer == null
        || !mc.entityRenderer.getClass().getName().endsWith("EntityRendererProxy")))
      callModLoader(mc, "OnTick");
  }

  static Chunk flatChunk(World world, byte[] blocks, int cx, int cz) {
    if (!isStationApi())
      return new Chunk(world, blocks, cx, cz);
    try {
      Class<?> type = Class.forName(
          "net.modificationstation.stationapi.impl.world.chunk.FlattenedChunk",
          true, world.getClass().getClassLoader());
      Constructor<?> ctor = type.getConstructor(World.class, int.class, int.class);
      Chunk chunk = (Chunk) ctor.newInstance(world, Integer.valueOf(cx), Integer.valueOf(cz));
      type.getMethod("fromLegacy", byte[].class).invoke(chunk, (Object) blocks);
      return chunk;
    } catch (InvocationTargetException error) {
      throw new IllegalStateException("FlattenedChunk creation failed", error.getCause());
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("FlattenedChunk is unreachable", error);
    }
  }

  static Object[] flattenedSections(Chunk chunk) {
    if (!isStationApi())
      return null;
    try {
      Field field = flattenedSectionsField;
      if (field == null) {
        field = chunk.getClass().getField("sections");
        flattenedSectionsField = field;
      }
      return (Object[]) field.get(chunk);
    } catch (ReflectiveOperationException error) {
      return null;
    }
  }

  /** Reads (dataRef, paletteSize, singleValue, storageLongs, metaBytes) of one ChunkSection. */
  static Object[] sectionFingerprint(Object section) {
    try {
      if (sectionContainerMethod == null) {
        Class<?> secType = section.getClass();
        sectionContainerMethod = secType.getMethod("getBlockStateContainer");
        sectionMetaMethod = secType.getMethod("getMetadataArray");
      }
      Object container = sectionContainerMethod.invoke(section);
      if (containerDataField == null) {
        Class<?> cType = container.getClass();
        containerDataField = cType.getDeclaredField("data");
        containerDataField.setAccessible(true);
        containerPaletteField = cType.getDeclaredField("dataPalette");
        containerPaletteField.setAccessible(true);
        containerStorageField = cType.getDeclaredField("dataStorage");
        containerStorageField.setAccessible(true);
      }
      Object data = containerDataField.get(container);
      Object palette = containerPaletteField.get(container);
      Object storage = containerStorageField.get(container);
      if (storageGetDataMethod == null) {
        ClassLoader cl = section.getClass().getClassLoader();
        Class<?> storageType = Class.forName(
            "net.modificationstation.stationapi.api.util.collection.PaletteStorage", false, cl);
        Class<?> paletteType = Class.forName(
            "net.modificationstation.stationapi.impl.world.chunk.Palette", false, cl);
        storageGetDataMethod = storageType.getMethod("getData");
        paletteGetSizeMethod = paletteType.getMethod("getSize");
        paletteGetMethod = paletteType.getMethod("get", int.class);
      }
      long[] longs = (long[]) storageGetDataMethod.invoke(storage);
      int size = ((Integer) paletteGetSizeMethod.invoke(palette)).intValue();
      Object single = size == 1 ? paletteGetMethod.invoke(palette, Integer.valueOf(0)) : null;
      Object meta = sectionMetaMethod.invoke(section);
      byte[] metaBytes = null;
      if (meta != null) {
        if (nibbleDataField == null)
          nibbleDataField = meta.getClass().getField("data");
        metaBytes = (byte[]) nibbleDataField.get(meta);
      }
      return new Object[] {data, Integer.valueOf(size), single, longs, metaBytes};
    } catch (ReflectiveOperationException error) {
      return null;
    }
  }

  static String owner(Class<?> type) {
    if (type == null || OWNERS.isEmpty())
      return "minecraft";
    CodeSource source = type.getProtectionDomain().getCodeSource();
    if (source == null || source.getLocation() == null)
      return "minecraft";
    try {
      Path location = real(Paths.get(source.getLocation().toURI()));
      String id = OWNERS.get(location);
      if (id == null)
        return "minecraft";
      String resource = type.getName().replace('.', '/') + ".class";
      int copies = Collections.list(type.getClassLoader().getResources(resource)).size();
      return copies > 1 ? "minecraft" : id;
    } catch (URISyntaxException error) {
      throw new IllegalStateException(error);
    } catch (IOException error) {
      throw new IllegalStateException(error);
    }
  }

  static List<String> pinned() {
    List<String> copy = new ArrayList<String>(PINNED);
    Collections.sort(copy);
    return copy;
  }

  static List<String> pinned(ClientstepScript script) {
    List<String> lines = new ArrayList<String>();
    for (int i = 0; i < script.loaders.size(); i++)
      lines.add("loader " + script.loaders.get(i));
    for (int i = 0; i < script.mods.size(); i++)
      lines.add("mod " + script.mods.get(i));
    Collections.sort(lines);
    return lines;
  }

  private static Object mixin(Object mc, String handler, Object... args) {
    Class<?> cursor = mc.getClass();
    while (cursor != null) {
      Method[] methods = cursor.getDeclaredMethods();
      for (int i = 0; i < methods.length; i++) {
        Method method = methods[i];
        if (method.getName().endsWith("$" + handler)
            && method.getParameterTypes().length == args.length) {
          try {
            method.setAccessible(true);
            return method.invoke(mc, args);
          } catch (InvocationTargetException error) {
            throw new IllegalStateException(handler + " failed", error.getCause());
          } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(handler + " is unreachable", error);
          }
        }
      }
      cursor = cursor.getSuperclass();
    }
    throw new IllegalStateException("Minecraft has no mixin handler " + handler);
  }

  private static Object callback(Object mc) {
    String name = "org.spongepowered.asm.mixin.injection.callback.CallbackInfo";
    try {
      return Class.forName(name, true, mc.getClass().getClassLoader())
          .getConstructor(String.class, boolean.class)
          .newInstance("clientstep", Boolean.FALSE);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(name + " is unreachable", error);
    }
  }

  private static void callModLoader(net.minecraft.client.Minecraft mc, String name) {
    try {
      Class<?> ml = Class.forName("ModLoader", true, mc.getClass().getClassLoader());
      ml.getMethod(name, net.minecraft.client.Minecraft.class).invoke(null, mc);
    } catch (InvocationTargetException error) {
      throw new IllegalStateException("ModLoader." + name + " failed", error.getCause());
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("ModLoader." + name + " is unreachable", error);
    }
  }

  private static void callModLoaderMpInit(ClassLoader loader) {
    try {
      Class<?> mp = Class.forName("ModLoaderMp", true, loader);
      mp.getMethod("Init").invoke(null);
    } catch (ClassNotFoundException absent) {
      // Plain ModLoader without ModLoaderMP.
    } catch (InvocationTargetException error) {
      throw new IllegalStateException("ModLoaderMp.Init failed", error.getCause());
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("ModLoaderMp.Init is unreachable", error);
    }
  }

  private static Path real(Path path) throws IOException {
    Path absolute = path.toAbsolutePath().normalize();
    return Files.exists(absolute) ? absolute.toRealPath() : absolute;
  }
}
