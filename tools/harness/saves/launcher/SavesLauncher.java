import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Class loader for save-oracle twins. Uses the platform loader as parent so game classes, the
 * save driver, and SavesRandom live in one isolated loader, while every game class passes through
 * SavesRewriter to seed all no-arg {@code new Random()} allocations.
 */
public final class SavesLauncher extends URLClassLoader {
  private SavesLauncher(URL[] urls) {
    super(urls, ClassLoader.getPlatformClassLoader());
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 2) {
      throw new IllegalArgumentException("usage: SavesLauncher CLASSPATH MAIN_CLASS ARGS...");
    }
    String[] entries = arguments[0].split(java.io.File.pathSeparator);
    URL[] urls = new URL[entries.length];
    for (int index = 0; index < entries.length; index++) {
      urls[index] = Path.of(entries[index]).toUri().toURL();
    }
    SavesLauncher loader = new SavesLauncher(urls);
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
      byte[] raw = bytes.toByteArray();
      byte[] code = isHarnessClass(name) ? raw : SavesRewriter.rewrite(raw);
      return defineClass(name, code, 0, code.length);
    } catch (IOException error) {
      throw new ClassNotFoundException(name, error);
    }
  }

  private static boolean isHarnessClass(String name) {
    return name.startsWith("Saves") || name.startsWith("MappedSaves")
        || name.startsWith("OfficialSaves");
  }
}
