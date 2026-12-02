import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Paths;
import java.util.Arrays;

/**
 * Starts a lockstep twin inside its own class loader. Usage:
 * {@code LockstepLauncher CLASSPATH MAIN_CLASS ARGS...}, where CLASSPATH lists the twin classes,
 * then any loader overlay, then the mapped server classes or official JAR, then their resources.
 * The loader's parent is the platform/extension loader, so the game, the driver and LockstepRandom
 * are all defined by this loader (or by loaders it creates), and LockstepAgent rewrites every game
 * {@code new Random()} as each class is defined.
 */
public final class LockstepLauncher extends URLClassLoader {
  private LockstepLauncher(URL[] urls) {
    super(urls, ClassLoader.getSystemClassLoader().getParent());
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 2)
      throw new IllegalArgumentException("usage: LockstepLauncher CLASSPATH MAIN_CLASS ARGS...");
    String[] entries = arguments[0].split(java.io.File.pathSeparator);
    URL[] urls = new URL[entries.length];
    for (int index = 0; index < entries.length; index++)
      urls[index] = Paths.get(entries[index]).toUri().toURL();
    LockstepLauncher loader = new LockstepLauncher(urls);
    Method main = loader.loadClass(arguments[1]).getMethod("main", String[].class);
    main.invoke(null, (Object) Arrays.copyOfRange(arguments, 2, arguments.length));
  }
}
