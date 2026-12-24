import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Writes the patched classes of an ablation: {@code RealtimePatcher CLASSPATH SITES DIRECTORY}, with SITES
 * quoted as one argument. It runs on the harness JDK 21, whose ASM {@link RealtimePatch} uses; the ablation then
 * starts the game on the game JDK with DIRECTORY ahead of the untouched JAR. Official runs never use it.
 */
public final class RealtimePatcher {
  private RealtimePatcher() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 3)
      throw new IllegalArgumentException("usage: RealtimePatcher CLASSPATH SITES DIRECTORY");
    String[] entries = arguments[0].split(java.io.File.pathSeparator);
    URL[] urls = new URL[entries.length];
    for (int i = 0; i < entries.length; i++)
      urls[i] = Path.of(entries[i]).toUri().toURL();
    List<RealtimePatch.Site> sites = RealtimePatch.parse(arguments[1]);
    Set<String> owners = new LinkedHashSet<>();
    for (RealtimePatch.Site site : sites)
      owners.add(site.owner());
    if (owners.isEmpty())
      throw new IllegalArgumentException("no patch site in " + arguments[1]);
    Path directory = Path.of(arguments[2]);
    try (URLClassLoader classes = new URLClassLoader(urls, null)) {
      for (String owner : owners) {
        Path target = directory.resolve(owner + ".class");
        Files.createDirectories(target.getParent());
        Files.write(target, RealtimePatch.apply(owner, read(classes, owner + ".class"), sites));
      }
    }
  }

  private static byte[] read(URLClassLoader classes, String name) throws IOException {
    try (var in = classes.getResourceAsStream(name)) {
      if (in == null)
        throw new IOException("no class " + name + " to patch");
      return in.readAllBytes();
    }
  }
}
