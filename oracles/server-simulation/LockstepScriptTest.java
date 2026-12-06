import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Self-test of the lockstep script header rules that never starts Minecraft.
 *
 * <p>It compiles {@code lockstep/common/LockstepScript.java} on its own and parses every tracked
 * {@code lockstep-script} file, so a header rule that a frozen script breaks fails here. It then
 * adds one unknown key to a frozen script of each version, and a version-4 key to a version-2
 * script, and expects each parse to fail.
 */
public final class LockstepScriptTest {
  private static final Path ROOT = Path.of("").toAbsolutePath().normalize();

  private LockstepScriptTest() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 0)
      throw new IllegalArgumentException("no arguments expected");
    Path classes = ROOT.resolve(".worldline/lockstep-script-test");
    if (Files.exists(classes))
      SafeTreeDelete.delete(classes);
    Files.createDirectories(classes);
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    require(compiler != null, "no system Java compiler");
    int exit = compiler.run(null, null, null, "-encoding", "UTF-8", "--release", "21", "-d", classes.toString(),
        ROOT.resolve("oracles/server-simulation/common/LockstepScript.java").toString());
    require(exit == 0, "LockstepScript.java does not compile on its own");
    try (URLClassLoader loader = new URLClassLoader(new URL[] {classes.toUri().toURL()},
        LockstepScriptTest.class.getClassLoader())) {
      Method parse = loader.loadClass("LockstepScript").getDeclaredMethod("parse", String.class);
      parse.setAccessible(true);
      Map<Integer, String> byVersion = new TreeMap<>();
      int parsed = 0;
      for (String file : tracked()) {
        String text = Files.readString(ROOT.resolve(file), StandardCharsets.UTF_8);
        if (!text.startsWith("lockstep-script "))
          continue;
        String failure = failure(parse, text);
        require(failure == null, file + " no longer parses: " + failure);
        byVersion.putIfAbsent(Integer.parseInt(text.lines().findFirst().orElseThrow().substring(16).trim()), text);
        parsed++;
      }
      require(byVersion.keySet().equals(java.util.Set.of(1, 2, 3, 4)),
          "frozen script versions " + byVersion.keySet());
      for (Map.Entry<Integer, String> script : byVersion.entrySet())
        expectUnknown(parse, script.getValue(), "bogus-key", script.getKey());
      expectUnknown(parse, byVersion.get(2), "structures", 2);
      expectUnknown(parse, byVersion.get(1), "nether-rand-seed", 1);
      System.out.println("  lockstep script self-test: passed (" + parsed + " frozen scripts parse, "
          + (byVersion.size() + 2) + " unknown keys rejected)");
    } finally {
      SafeTreeDelete.delete(classes);
    }
  }

  private static void expectUnknown(Method parse, String text, String key, int version) throws Exception {
    int end = text.indexOf('\n') + 1;
    String failure = failure(parse, text.substring(0, end) + key + " 1\n" + text.substring(end));
    require(failure != null && failure.contains("unknown version-" + version + " header key: " + key),
        "a version-" + version + " script with " + key + " gave " + failure);
  }

  /** The parse's failure message, or null when it parses. */
  private static String failure(Method parse, String text) throws Exception {
    try {
      parse.invoke(null, text);
      return null;
    } catch (InvocationTargetException error) {
      if (!(error.getCause() instanceof IllegalArgumentException cause))
        throw error;
      return String.valueOf(cause.getMessage());
    }
  }

  private static List<String> tracked() throws Exception {
    Process process = new ProcessBuilder("git", "ls-files", "-z", "--", "*.script").directory(ROOT.toFile())
        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    require(process.waitFor(60, TimeUnit.SECONDS) && process.exitValue() == 0, "git ls-files failed");
    List<String> files = new ArrayList<>();
    for (String file : output.split("\0"))
      if (!file.isEmpty())
        files.add(file);
    return files;
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
