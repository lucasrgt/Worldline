import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Starts a lockstep twin inside a class loader that rewrites every game class's no-arg
 * {@code new Random()} (LockstepRewriter). Usage:
 * {@code LockstepLauncher CLASSPATH MAIN_CLASS ARGS...}, where CLASSPATH lists the twin classes,
 * then the mapped server classes or official JAR, then their resources. The loader's parent is
 * the platform loader, so the game, the driver and LockstepRandom are all defined by this loader.
 */
public final class LockstepLauncher extends URLClassLoader {
  private LockstepLauncher(URL[] urls) {
    super(urls, ClassLoader.getPlatformClassLoader());
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 2)
      throw new IllegalArgumentException("usage: LockstepLauncher CLASSPATH MAIN_CLASS ARGS...");
    String[] entries = arguments[0].split(java.io.File.pathSeparator);
    URL[] urls = new URL[entries.length];
    for (int index = 0; index < entries.length; index++)
      urls[index] = Path.of(entries[index]).toUri().toURL();
    LockstepLauncher loader = new LockstepLauncher(urls);
    Method main = loader.loadClass(arguments[1]).getMethod("main", String[].class);
    main.invoke(null, (Object) Arrays.copyOfRange(arguments, 2, arguments.length));
  }

  @Override
  protected Class<?> findClass(String name) throws ClassNotFoundException {
    String path = name.replace('.', '/') + ".class";
    try (InputStream in = getResourceAsStream(path)) {
      if (in == null)
        throw new ClassNotFoundException(name);
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      in.transferTo(bytes);
      byte[] code = own(name) ? bytes.toByteArray() : LockstepRewriter.rewrite(bytes.toByteArray());
      dump(path, code, own(name));
      return defineClass(name, code, 0, code.length);
    } catch (IOException error) {
      throw new ClassNotFoundException(name, error);
    }
  }

  /**
   * With {@code -Dlockstep.dump=DIR}, writes each game class exactly as defined, so a coverage
   * agent's class ids can be matched against the rewritten bytes rather than the original JAR.
   */
  private static void dump(String path, byte[] code, boolean own) throws IOException {
    String directory = System.getProperty("lockstep.dump");
    if (directory == null || own)
      return;
    Path target = Path.of(directory, path);
    Files.createDirectories(target.getParent());
    Files.write(target, code);
  }

  private static boolean own(String name) {
    return name.startsWith("Lockstep") || name.startsWith("Mapped") || name.startsWith("Official")
        || name.equals("HexDigest");
  }
}
