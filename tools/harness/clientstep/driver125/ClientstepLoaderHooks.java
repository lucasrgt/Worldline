package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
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
 * Loader lifecycle hooks and archive ownership for 1.2.5 client lockstep variants. Reads
 * {@code clientstep.policy} from the run directory; vanilla runs have no policy file, so every
 * hook is a no-op and every class owner is {@code minecraft}.
 */
public final class ClientstepLoaderHooks {
  private static String hooks = "none";
  private static boolean knot;
  private static Long modSeed;
  private static final Map<Path, String> OWNERS = new HashMap<Path, String>();
  private static final List<String> PINNED = new ArrayList<String>();
  private static Class<?> fmlHandlerType;
  private static Object fmlHandlerInstance;

  static {
    Path policy = Paths.get("clientstep.policy");
    try {
      if (Files.isRegularFile(policy)) {
        List<String> lines = Files.readAllLines(policy, StandardCharsets.UTF_8);
        for (int i = 0; i < lines.size(); i++) {
          String[] part = lines.get(i).split(" ", 4);
          if (part[0].equals("hooks"))
            hooks = part[1];
          else if (part[0].equals("remapped"))
            knot = true;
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

  static boolean isForge125() {
    return "forge125".equals(hooks);
  }

  static File dataDir(File runDir) {
    if (!isForge125())
      return runDir;
    File mcDir = new File(runDir, ".minecraft");
    if (!mcDir.exists())
      mcDir.mkdirs();
    return mcDir;
  }

  static void beforeClient(File directory) {
    if (!knot)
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

  static void onPreLoad(net.minecraft.client.Minecraft mc) {
    if (!isForge125())
      return;
    invokeFml(mc.getClass().getClassLoader(), "onPreLoad",
        new Class<?>[] {net.minecraft.client.Minecraft.class}, mc);
  }

  static void onLoadComplete(net.minecraft.client.Minecraft mc) {
    if (!isForge125())
      return;
    invokeFml(mc.getClass().getClassLoader(), "onLoadComplete", new Class<?>[0]);
  }

  static void onSetupTexture(RenderEngine engine, BufferedImage image, int id) {
    if (!isForge125() || image == null)
      return;
    List<?> list = (List<?>) ClientstepReflect.get(
        engine, RenderEngine.class, "@f:net/minecraft/src/RenderEngine:textureList");
    invokeFml(engine.getClass().getClassLoader(), "setTextureDimensions",
        new Class<?>[] {int.class, int.class, int.class, List.class},
        Integer.valueOf(id), Integer.valueOf(image.getWidth()),
        Integer.valueOf(image.getHeight()), list);
  }

  static void onRenderTickStart(net.minecraft.client.Minecraft mc, float partial) {
    if (!isForge125())
      return;
    invokeFml(mc.getClass().getClassLoader(), "onRenderTickStart",
        new Class<?>[] {float.class}, Float.valueOf(partial));
  }

  static void onRenderTickEnd(net.minecraft.client.Minecraft mc, float partial) {
    if (!isForge125())
      return;
    invokeFml(mc.getClass().getClassLoader(), "onRenderTickEnd",
        new Class<?>[] {float.class}, Float.valueOf(partial));
  }

  static Long modSeed() {
    return modSeed;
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

  private static void invokeFml(ClassLoader loader, String name, Class<?>[] paramTypes,
      Object... args) {
    try {
      if (fmlHandlerType == null) {
        fmlHandlerType = Class.forName("cpw.mods.fml.client.FMLClientHandler", true, loader);
        fmlHandlerInstance = fmlHandlerType.getMethod("instance").invoke(null);
      }
      Method method = fmlHandlerType.getMethod(name, paramTypes);
      method.invoke(fmlHandlerInstance, args);
    } catch (InvocationTargetException error) {
      throw new IllegalStateException("FMLClientHandler." + name + " failed", error.getCause());
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("FMLClientHandler." + name + " is unreachable", error);
    }
  }

  private static Path real(Path path) throws IOException {
    Path absolute = path.toAbsolutePath().normalize();
    return Files.exists(absolute) ? absolute.toRealPath() : absolute;
  }
}
