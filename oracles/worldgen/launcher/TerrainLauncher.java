import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;

/**
 * Starts a terrain oracle twin inside a class loader that rewrites every game class's no-arg
 * {@code new Random()} (TerrainRewriter). Usage:
 * {@code TerrainLauncher CLASSPATH MAIN_CLASS ARGS...}.
 */
public final class TerrainLauncher extends URLClassLoader {
  private final String comparableSpec;
  private final String noopSpec;

  private TerrainLauncher(URL[] urls) {
    super(urls, ClassLoader.getSystemClassLoader().getParent());
    this.comparableSpec = System.getProperty("terrain.comparable", "");
    this.noopSpec = System.getProperty("terrain.noop", "");
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 2)
      throw new IllegalArgumentException(
          "usage: TerrainLauncher CLASSPATH MAIN_CLASS ARGS...");
    String[] entries = arguments[0].split(java.io.File.pathSeparator);
    URL[] urls = new URL[entries.length];
    for (int index = 0; index < entries.length; index++)
      urls[index] = Paths.get(entries[index]).toUri().toURL();
    TerrainLauncher loader = new TerrainLauncher(urls);
    Method main = loader.loadClass(arguments[1]).getMethod("main", String[].class);
    main.invoke(null, (Object) Arrays.copyOfRange(arguments, 2, arguments.length));
  }

  @Override
  protected Class<?> findClass(String name) throws ClassNotFoundException {
    String path = name.replace('.', '/') + ".class";
    try (InputStream in = getResourceAsStream(path)) {
      if (in == null)
        throw new ClassNotFoundException(name);
      byte[] raw = readAll(in);
      byte[] code = own(name) ? raw : TerrainRewriter.rewrite(raw, comparableSpec, noopSpec);
      dump(path, code, own(name));
      return defineClass(name, code, 0, code.length);
    } catch (IOException error) {
      throw new ClassNotFoundException(name, error);
    }
  }

  private static byte[] readAll(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    int n;
    while ((n = in.read(buffer)) >= 0)
      out.write(buffer, 0, n);
    return out.toByteArray();
  }

  /** With {@code -Dterrain.dump=DIR}, writes each rewritten game class for JaCoCo matching. */
  private static void dump(String path, byte[] code, boolean own) throws IOException {
    String directory = System.getProperty("terrain.dump");
    if (directory == null || own)
      return;
    Path target = Paths.get(directory, path);
    Files.createDirectories(target.getParent());
    Files.write(target, code);
  }

  private static boolean own(String name) {
    return name.startsWith("Terrain") || name.startsWith("Mapped") || name.startsWith("Official")
        || name.equals("HexDigest");
  }
}
