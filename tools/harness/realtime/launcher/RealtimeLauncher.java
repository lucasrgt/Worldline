import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Starts a game main class from its JAR through a class loader that applies {@link RealtimePatch}
 * sites: {@code RealtimeLauncher CLASSPATH SITES MAIN ARGS...}, with SITES quoted as one argument.
 * Only ablation runs use it; the official runs start the untouched JAR directly.
 */
public final class RealtimeLauncher extends URLClassLoader {
  private final List<RealtimePatch.Site> sites;

  private RealtimeLauncher(URL[] urls, List<RealtimePatch.Site> sites) {
    super(urls, ClassLoader.getPlatformClassLoader());
    this.sites = sites;
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 3)
      throw new IllegalArgumentException("usage: RealtimeLauncher CLASSPATH SITES MAIN ARGS...");
    String[] entries = arguments[0].split(java.io.File.pathSeparator);
    URL[] urls = new URL[entries.length];
    for (int i = 0; i < entries.length; i++)
      urls[i] = Path.of(entries[i]).toUri().toURL();
    RealtimeLauncher loader = new RealtimeLauncher(urls, RealtimePatch.parse(arguments[1]));
    Thread.currentThread().setContextClassLoader(loader);
    Method main = loader.loadClass(arguments[2]).getMethod("main", String[].class);
    main.invoke(null, (Object) Arrays.copyOfRange(arguments, 3, arguments.length));
  }

  @Override
  protected Class<?> findClass(String name) throws ClassNotFoundException {
    try (InputStream in = getResourceAsStream(name.replace('.', '/') + ".class")) {
      if (in == null)
        throw new ClassNotFoundException(name);
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      in.transferTo(bytes);
      byte[] code = RealtimePatch.apply(name.replace('.', '/'), bytes.toByteArray(), sites);
      return defineClass(name, code, 0, code.length);
    } catch (IOException error) {
      throw new ClassNotFoundException(name, error);
    }
  }
}
