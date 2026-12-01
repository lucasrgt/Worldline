import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Starts a client lockstep twin inside a class loader that rewrites every game class
 * (ClientstepRewriter): no-arg {@code new Random()} becomes a seeded generator and
 * {@code System.currentTimeMillis()}/{@code nanoTime()} read the virtual clock.
 *
 * <p>Usage: {@code ClientstepLauncher RUNTIME_PREFIX CLASSPATH MAIN_CLASS ARGS...}. RUNTIME_PREFIX
 * is the internal package of the driver classes ({@code net/minecraft/src/} for the mapped twin,
 * empty for the official twin, written as {@code -}). The parent is the platform loader, so the
 * game, the LWJGL stand-ins and the driver are all defined here and nothing else is visible.
 * With {@code -Dclientstep.dump=DIR} every rewritten game class is written as defined, so a
 * coverage agent's class ids can be matched to the rewritten bytes.
 */
public final class ClientstepLauncher extends URLClassLoader {
  private final String prefix;

  private ClientstepLauncher(URL[] urls, String prefix) {
    super(urls, ClassLoader.getPlatformClassLoader());
    this.prefix = prefix;
  }

  public static void main(String[] arguments) throws Throwable {
    if (arguments.length < 3)
      throw new IllegalArgumentException("usage: ClientstepLauncher PREFIX CLASSPATH MAIN ARGS...");
    String prefix = arguments[0].equals("-") ? "" : arguments[0];
    String[] entries = arguments[1].split(java.io.File.pathSeparator);
    URL[] urls = new URL[entries.length];
    for (int index = 0; index < entries.length; index++)
      urls[index] = Path.of(entries[index]).toUri().toURL();
    ClientstepLauncher loader = new ClientstepLauncher(urls, prefix);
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
    String path = name.replace('.', '/') + ".class";
    try (InputStream in = getResourceAsStream(path)) {
      if (in == null)
        throw new ClassNotFoundException(name);
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      in.transferTo(bytes);
      String internal = name.replace('.', '/');
      boolean game = game(internal);
      byte[] code = game ? ClientstepRewriter.rewrite(bytes.toByteArray(), prefix) : bytes.toByteArray();
      if (game)
        dump(path, code);
      return defineClass(name, code, 0, code.length);
    } catch (IOException error) {
      throw new ClassNotFoundException(name, error);
    }
  }

  /**
   * Game classes: the official default package and net/minecraft/**, minus the driver itself and
   * the wire oracle's barrier classes connect mode puts beside it (WireNetCounter, WireTickClient,
   * WireWriterModel, BoundedSleep), which wait on the wall clock.
   */
  private boolean game(String internal) {
    if (internal.startsWith(prefix + "Clientstep") || internal.startsWith("Wire") || internal.equals("BoundedSleep"))
      return false;
    return internal.indexOf('/') < 0 || internal.startsWith("net/minecraft/");
  }

  private static void dump(String path, byte[] code) throws IOException {
    String directory = System.getProperty("clientstep.dump");
    if (directory == null)
      return;
    Path target = Path.of(directory, path);
    Files.createDirectories(target.getParent());
    Files.write(target, code);
  }
}
