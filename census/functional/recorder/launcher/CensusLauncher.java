import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Loads a census twin inside a child-first class loader (parent = platform) that rewrites every
 * game class's no-arg {@code new Random()} via {@code CensusRewriter}.
 */
public final class CensusLauncher extends URLClassLoader {
  private CensusLauncher(URL[] urls) {
    super(urls, ClassLoader.getPlatformClassLoader());
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 2) {
      throw new IllegalArgumentException(
          "usage: CensusLauncher CLASSPATH MAIN_CLASS ARGS...");
    }
    String[] entries = arguments[0].split(java.io.File.pathSeparator);
    URL[] urls = new URL[entries.length];
    for (int index = 0; index < entries.length; index++) {
      urls[index] = Path.of(entries[index]).toUri().toURL();
    }
    CensusLauncher loader = new CensusLauncher(urls);
    Method main = loader.loadClass(arguments[1]).getMethod("main", String[].class);
    main.invoke(null, (Object) Arrays.copyOfRange(arguments, 2, arguments.length));
  }

  @Override
  protected Class<?> findClass(String name) throws ClassNotFoundException {
    String path = name.replace('.', '/') + ".class";
    try (InputStream in = getResourceAsStream(path)) {
      if (in == null) {
        throw new ClassNotFoundException(name);
      }
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      in.transferTo(bytes);
      byte[] code = own(name) ? bytes.toByteArray() : CensusRewriter.rewrite(bytes.toByteArray());
      return defineClass(name, code, 0, code.length);
    } catch (IOException error) {
      throw new ClassNotFoundException(name, error);
    }
  }

  private static boolean own(String name) {
    return name.startsWith("Census")
        || name.startsWith("Mapped")
        || name.startsWith("Official")
        || name.equals("HexDigest");
  }
}
