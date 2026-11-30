import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.TimeZone;
import worldline.render.bridge.WorldlineGlBridge;

/**
 * Per-scene isolated class loader for the render oracle. Loads the native EGL/OpenGL bridge once
 * in the parent loader, then runs each scene in a fresh {@link URLClassLoader} and fresh Mesa EGL
 * surfaceless Pbuffer context with ASM-rewritten game classes ({@link RenderRewriter}).
 */
public final class RenderLauncher extends URLClassLoader {
  private static final int WIDTH = 854;
  private static final int HEIGHT = 480;

  private RenderLauncher(URL[] urls, ClassLoader parent) {
    super(urls, parent);
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 7) {
      throw new IllegalArgumentException(
          "usage: RenderLauncher NATIVE_SO CP MAIN OUT_DIR DUMP_DIR JAR_SHA SCENE...");
    }
    Locale.setDefault(Locale.US);
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    WorldlineGlBridge.loadLibrary(arguments[0]);
    String[] entries = arguments[1].split(File.pathSeparator);
    URL[] urls = new URL[entries.length];
    for (int i = 0; i < entries.length; i++) {
      urls[i] = Path.of(entries[i]).toUri().toURL();
    }
    String mainClass = arguments[2];
    String outDir = arguments[3];
    String dumpDir = arguments[4];
    String jarSha = arguments[5];
    String[] scenes = Arrays.copyOfRange(arguments, 6, arguments.length);
    ClassLoader parent = RenderLauncher.class.getClassLoader();
    for (String scenePath : scenes) {
      runOneScene(urls, parent, mainClass, scenePath, outDir, dumpDir, jarSha);
    }
  }

  private static void runOneScene(URL[] urls, ClassLoader parent, String mainClass,
      String scenePath, String outDir, String dumpDir, String jarSha) throws Exception {
    long ctx = WorldlineGlBridge.createContext(WIDTH, HEIGHT);
    try (RenderLauncher loader = new RenderLauncher(urls, parent)) {
      Thread.currentThread().setContextClassLoader(loader);
      Class<?> entry = loader.loadClass(mainClass);
      Method run = entry.getMethod(
          "runScene", String.class, String.class, String.class, String.class);
      run.invoke(null, scenePath, outDir, dumpDir, jarSha);
    } finally {
      Thread.currentThread().setContextClassLoader(parent);
      WorldlineGlBridge.destroyContext(ctx);
      stopTimerHackThreads();
      System.gc();
    }
  }

  private static void stopTimerHackThreads() {
    for (Thread thread : Thread.getAllStackTraces().keySet()) {
      if ("Timer hack thread".equals(thread.getName()) && thread.isAlive()) {
        thread.interrupt();
        try {
          thread.join(2000L);
        } catch (InterruptedException ignored) {
          Thread.currentThread().interrupt();
        }
      }
    }
  }

  @Override
  protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
    synchronized (getClassLoadingLock(name)) {
      Class<?> loaded = findLoadedClass(name);
      if (loaded != null) {
        return loaded;
      }
      if (delegatesToParent(name)) {
        return super.loadClass(name, resolve);
      }
      Class<?> found = findClass(name);
      if (resolve) {
        resolveClass(found);
      }
      return found;
    }
  }

  @Override
  protected Class<?> findClass(String name) throws ClassNotFoundException {
    String path = name.replace('.', '/') + ".class";
    try (InputStream in = getResourceAsStream(path)) {
      if (in == null) {
        throw new ClassNotFoundException(name);
      }
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      in.transferTo(out);
      byte[] raw = out.toByteArray();
      byte[] code = own(name) ? raw : RenderRewriter.rewrite(raw);
      return defineClass(name, code, 0, code.length);
    } catch (IOException error) {
      throw new ClassNotFoundException(name, error);
    }
  }

  private static boolean delegatesToParent(String name) {
    return name.startsWith("java.")
        || name.startsWith("javax.")
        || name.startsWith("sun.")
        || name.startsWith("jdk.")
        || name.startsWith("com.sun.")
        || name.startsWith("org.w3c.")
        || name.startsWith("org.xml.")
        || name.startsWith("org.ietf.")
        || name.startsWith("worldline.render.bridge.");
  }

  private static boolean own(String name) {
    if (name.startsWith("org.lwjgl.")
        || name.startsWith("paulscode.")
        || name.startsWith("com.jcraft.")) {
      return true;
    }
    return !name.contains(".")
        && (name.startsWith("Render")
            || name.startsWith("Mapped")
            || name.startsWith("Official")
            || name.equals("HexDigest"));
  }
}
