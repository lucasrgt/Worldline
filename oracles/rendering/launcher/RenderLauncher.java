import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.security.cert.Certificate;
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
    if (arguments.length < 6) {
      throw new IllegalArgumentException(
          "usage: RenderLauncher NATIVE_SO CP MAIN ...");
    }
    Locale.setDefault(Locale.US);
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
    WorldlineGlBridge.loadLibrary(arguments[0]);
    String[] entries = arguments[1].split(File.pathSeparator);
    URL[] urls = new URL[entries.length];
    for (int i = 0; i < entries.length; i++) {
      urls[i] = Paths.get(entries[i]).toUri().toURL();
    }
    String mainClass = arguments[2];
    String ablation = System.getProperty("worldline.ablation");
    if (ablation != null && (!"MappedRenderMain".equals(mainClass)
        || Boolean.getBoolean("worldline.render.prerewritten"))) {
      throw new IllegalStateException("ablation " + ablation + " runs on the mapped twin only,"
          + " with load-time rewriting (" + mainClass + ")");
    }
    ClassLoader parent = RenderLauncher.class.getClassLoader();
    if ("--options".equals(arguments[3])) {
      runOptions(urls, parent, mainClass, arguments[4], arguments[5], arguments[6]);
      return;
    }
    if (arguments.length < 7) {
      throw new IllegalArgumentException(
          "usage: RenderLauncher NATIVE_SO CP MAIN OUT_DIR DUMP_DIR JAR_SHA SCENE...");
    }
    String outDir = arguments[3];
    String dumpDir = arguments[4];
    String jarSha = arguments[5];
    String[] scenes = Arrays.copyOfRange(arguments, 6, arguments.length);
    for (String scenePath : scenes) {
      runOneScene(urls, parent, mainClass, scenePath, outDir, dumpDir, jarSha);
    }
  }

  private static void runOptions(URL[] urls, ClassLoader parent, String mainClass,
      String mode, String runDir, String outDir) throws Exception {
    long ctx = WorldlineGlBridge.createContext(WIDTH, HEIGHT);
    try (RenderLauncher loader = new RenderLauncher(urls, parent)) {
      Thread.currentThread().setContextClassLoader(loader);
      Class<?> entry = loader.loadClass(mainClass);
      Method run = entry.getMethod("runOptions", String.class, String.class, String.class);
      run.invoke(null, mode, runDir, outDir);
    } finally {
      Thread.currentThread().setContextClassLoader(parent);
      WorldlineGlBridge.destroyContext(ctx);
      stopTimerHackThreads();
      System.gc();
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
    URL resource = findResource(path);
    if (resource == null) {
      throw new ClassNotFoundException(name);
    }
    try (InputStream in = resource.openStream()) {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      int read;
      while ((read = in.read(buf)) >= 0) {
        out.write(buf, 0, read);
      }
      byte[] raw = out.toByteArray();
      boolean isOwn = own(name);
      byte[] code = isOwn || Boolean.getBoolean("worldline.render.prerewritten")
          ? raw : ablate(rewriteBytes(raw));
      dumpClass(path, code, isOwn);
      return defineClass(name, code, 0, code.length, codeSource(resource, path));
    } catch (IOException error) {
      throw new ClassNotFoundException(name, error);
    }
  }

  private static CodeSource codeSource(URL resource, String path) {
    try {
      String text = resource.toString();
      if (text.startsWith("jar:") && text.contains("!/")) {
        return new CodeSource(URI.create(text.substring(4, text.indexOf("!/"))).toURL(),
            (Certificate[]) null);
      }
      if (text.endsWith("/" + path)) {
        return new CodeSource(URI.create(text.substring(0, text.length() - path.length())).toURL(),
            (Certificate[]) null);
      }
    } catch (Exception ignored) {
    }
    return null;
  }

  private static byte[] rewriteBytes(byte[] raw) {
    try {
      Class<?> rewriter = Class.forName("RenderRewriter");
      return (byte[]) rewriter.getDeclaredMethod("rewrite", byte[].class).invoke(null, (Object) raw);
    } catch (Exception error) {
      throw new IllegalStateException("RenderRewriter failed", error);
    }
  }

  /** Calibrate only: the deliberate defect named by {@code worldline.ablation} (mapped twin). */
  private static byte[] ablate(byte[] code) {
    String ablation = System.getProperty("worldline.ablation");
    if (ablation == null) {
      return code;
    }
    try {
      Class<?> type = Class.forName("RenderAblation");
      return (byte[]) type.getDeclaredMethod("apply", String.class, byte[].class)
          .invoke(null, ablation, code);
    } catch (Exception error) {
      throw new IllegalStateException("RenderAblation failed", error);
    }
  }

  /** With {@code -Drender.dump=DIR}, writes rewritten game classes once for JaCoCo matching. */
  private static void dumpClass(String path, byte[] code, boolean isOwn) throws IOException {
    String directory = System.getProperty("render.dump");
    if (directory == null || isOwn) {
      return;
    }
    Path target = Paths.get(directory, path);
    if (Files.exists(target)) {
      return;
    }
    Files.createDirectories(target.getParent());
    Files.write(target, code);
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
        || name.startsWith("org.jacoco.")
        || name.startsWith("worldline.render.bridge.")
        || (!name.contains(".") && name.endsWith("Hooks")); // sensitivity hooks on the boot class path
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
            || name.startsWith("Procedural")
            || name.equals("HexDigest"));
  }
}
