import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Isolated class loader that rewrites every game class's no-arg {@code new java.util.Random()}
 * via {@link WireRewriter} so official client and server JVMs execute deterministically.
 */
public final class WireLauncher extends URLClassLoader {
  static final String SITE = "worldline.wire.closeSite";
  private WireLauncher(URL[] urls) {
    super(urls, ClassLoader.getPlatformClassLoader());
  }

  public static WireLauncher open(String classpath) throws Exception {
    String[] entries = classpath.split(java.io.File.pathSeparator);
    URL[] urls = new URL[entries.length];
    for (int i = 0; i < entries.length; i++) {
      urls[i] = Path.of(entries[i]).toUri().toURL();
    }
    return new WireLauncher(urls);
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 2) {
      throw new IllegalArgumentException("usage: WireLauncher CLASSPATH MAIN_CLASS ARGS...");
    }
    WireLauncher loader = open(arguments[0]);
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
      byte[] code = skipRewrite(name)
          ? bytes.toByteArray()
          : WireRewriter.rewrite(bytes.toByteArray());
      if (name.equals("pf") && findResource("WireCloseClock.class") != null) {
        code = WireCloseTimerSite.rewrite(code);
        System.setProperty(SITE, "true"); // WireCloseClock enforces the close only where this site exists
      }
      return defineClass(name, code, 0, code.length);
    } catch (IOException error) {
      throw new ClassNotFoundException(name, error);
    }
  }

  private static boolean skipRewrite(String name) {
    return name.startsWith("Wire")
        || name.startsWith("NetworkWriterSchedule")
        || name.startsWith("Official")
        || name.equals("HexDigest")
        || name.equals("BoundedSleep")
        || name.startsWith("org.lwjgl.")
        || name.startsWith("paulscode.");
  }
}
