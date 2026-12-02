import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;

/**
 * Starts a client lockstep twin inside a class loader that rewrites every game class
 * (ClientstepRewriter): no-arg {@code new Random()} becomes a seeded generator and
 * {@code System.currentTimeMillis()}/{@code nanoTime()} read the virtual clock. For Minecraft
 * 1.2.5 ({@code -Dclientstep.game=1.2.5}) it also suppresses {@code PlayerUsageSnooper} outbound
 * HTTP threads and gives {@code ChunkCoordIntPair} a deterministic {@code Comparable} order.
 */
public final class ClientstepLauncher extends URLClassLoader {
  private final String prefix;
  private final boolean mc125;
  /** {@code @agent}: the variant agent (ClientstepAgent) rewrites; this loader defines bytes as-is. */
  private final boolean agent;

  private ClientstepLauncher(URL[] urls, String prefix, boolean mc125, boolean agent) {
    super(urls, ClassLoader.getPlatformClassLoader());
    this.prefix = prefix;
    this.mc125 = mc125;
    this.agent = agent;
  }

  public static void main(String[] arguments) throws Throwable {
    if (arguments.length < 3) {
      throw new IllegalArgumentException("usage: ClientstepLauncher PREFIX CLASSPATH MAIN ARGS...");
    }
    boolean agent = arguments[0].equals("@agent");
    String prefix = arguments[0].equals("-") || agent ? "" : arguments[0];
    boolean mc125 = "1.2.5".equals(System.getProperty("clientstep.game"));
    String[] entries = arguments[1].split(java.io.File.pathSeparator);
    URL[] urls = new URL[entries.length];
    for (int index = 0; index < entries.length; index++) {
      urls[index] = Paths.get(entries[index]).toUri().toURL();
    }
    ClientstepLauncher loader = new ClientstepLauncher(urls, prefix, mc125, agent);
    Thread.currentThread().setContextClassLoader(loader);
    Method main = loader.loadClass(arguments[2]).getMethod("main", String[].class);
    try {
      main.invoke(null, (Object) Arrays.copyOfRange(arguments, 3, arguments.length));
    } catch (InvocationTargetException error) {
      throw error.getCause();
    }
  }

  @Override
  protected Class<?> findClass(String name) throws ClassNotFoundException {
    if (agent)
      return super.findClass(name);
    String path = name.replace('.', '/') + ".class";
    try (InputStream in = getResourceAsStream(path)) {
      if (in == null) {
        throw new ClassNotFoundException(name);
      }
      byte[] raw = readAll(in);
      String internal = name.replace('.', '/');
      boolean game = game(internal);
      byte[] code = game ? ClientstepRewriter.rewrite(raw, prefix, mc125) : raw;
      if (game) {
        dump(path, code);
      }
      return defineClass(name, code, 0, code.length);
    } catch (IOException error) {
      throw new ClassNotFoundException(name, error);
    }
  }

  /**
   * Game classes: the official default package and net/minecraft/**, minus the driver itself and
   * the wire oracle's barrier classes connect mode puts beside it (WireNetCounter, WireTickClient,
   * WireWriterModel, NetworkWriterSchedule, BoundedSleep), which wait on the wall clock.
   */
  private boolean game(String internal) {
    if (internal.startsWith(prefix + "Clientstep") || internal.startsWith("Wire")
        || internal.startsWith("NetworkWriterSchedule") || internal.equals("BoundedSleep")) {
      return false;
    }
    return internal.indexOf('/') < 0 || internal.startsWith("net/minecraft/");
  }

  private static byte[] readAll(InputStream in) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    int read;
    while ((read = in.read(buffer)) >= 0) {
      bytes.write(buffer, 0, read);
    }
    return bytes.toByteArray();
  }

  private static void dump(String path, byte[] code) throws IOException {
    String directory = System.getProperty("clientstep.dump");
    if (directory == null) {
      return;
    }
    Path target = Paths.get(directory, path);
    Files.createDirectories(target.getParent());
    Files.write(target, code);
  }
}
