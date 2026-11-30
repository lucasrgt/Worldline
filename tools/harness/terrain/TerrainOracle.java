import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Single-file JDK 21 entry point for the Worldline worldgen oracle.
 *
 * <p>Compiles {@code tools/harness/terrain/runner/*.java} (plus {@code tools/harness/HexDigest})
 * into {@code .worldline/terrain/classes/runner} and dispatches to {@code TerrainRunner}.
 *
 * <pre>
 * java -Xmx1g tools/harness/terrain/TerrainOracle.java verify
 * java -Xmx1g tools/harness/terrain/TerrainOracle.java freeze
 * java -Xmx1g tools/harness/terrain/TerrainOracle.java coverage
 * java -Xmx1g tools/harness/terrain/TerrainOracle.java generate-20
 * java -Xmx1g tools/harness/terrain/TerrainOracle.java run SEED DIM
 * java -Xmx1g tools/harness/terrain/TerrainOracle.java real-start SEED
 * java -Xmx1g tools/harness/terrain/TerrainOracle.java check-m111
 * </pre>
 */
public final class TerrainOracle {
  private TerrainOracle() {
  }

  public static void main(String[] arguments) {
    try {
      if (Runtime.version().feature() != 21)
        throw new IllegalStateException(
            "terrain oracle is pinned to JDK 21 (found JDK " + Runtime.version().feature() + ")");
      if (arguments.length == 0)
        throw new IllegalArgumentException(
            "usage: java -Xmx1g tools/harness/terrain/TerrainOracle.java "
                + "verify|freeze|coverage|generate-N|run SEED DIM|real-start SEED|check-m111");
      Path root = Path.of("").toAbsolutePath().normalize();
      Path classes = compileRunner(root);
      List<String> command = new ArrayList<>(List.of(
          javaTool("java"), "-Xmx1g", "-Djava.awt.headless=true",
          "-cp", classes.toString(), "TerrainRunner"));
      command.addAll(Arrays.asList(arguments));
      Process process = headless(command, root).inheritIO().start();
      int exit = waitFor(process, 3600);
      if (exit != 0)
        System.exit(exit);
    } catch (Exception error) {
      System.err.println("terrain oracle failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private static Path compileRunner(Path root) throws Exception {
    Path runnerDir = root.resolve("tools/harness/terrain/runner");
    List<Path> sources = new ArrayList<>();
    try (Stream<Path> files = Files.list(runnerDir)) {
      files.filter(p -> p.toString().endsWith(".java")).sorted().forEach(sources::add);
    }
    sources.add(root.resolve("tools/harness/HexDigest.java"));
    Path out = root.resolve(".worldline/terrain/classes/runner");
    Path stamp = out.resolve(".stamp");
    String key = stampKey(root, sources);
    if (Files.isRegularFile(out.resolve("TerrainRunner.class")) && Files.isRegularFile(stamp)
        && Files.readString(stamp, StandardCharsets.UTF_8).equals(key))
      return out;
    cleanDir(out);
    Files.createDirectories(out);
    List<String> javac = new ArrayList<>(List.of(javaTool("javac"), "-J-Xmx1g", "-encoding",
        "UTF-8", "--release", "21", "-Xlint:all", "-Werror", "-d", out.toString()));
    for (Path source : sources)
      javac.add(source.toString());
    Process process = headless(javac, root).inheritIO().start();
    int exit = waitFor(process, 180);
    if (exit != 0)
      throw new IllegalStateException("javac runner exited " + exit);
    Files.writeString(stamp, key, StandardCharsets.UTF_8);
    return out;
  }

  private static ProcessBuilder headless(List<String> command, Path directory) {
    ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile());
    Map<String, String> env = builder.environment();
    env.remove("DISPLAY");
    env.remove("WAYLAND_DISPLAY");
    return builder;
  }

  private static String stampKey(Path root, List<Path> sources) throws IOException {
    StringBuilder out = new StringBuilder(System.getProperty("java.version")).append('\n');
    for (Path source : sources)
      out.append(root.relativize(source)).append(':')
          .append(Files.size(source)).append(':')
          .append(Files.getLastModifiedTime(source).toMillis()).append('\n');
    return out.toString();
  }

  private static void cleanDir(Path dir) throws IOException {
    if (!Files.exists(dir))
      return;
    try (Stream<Path> walk = Files.walk(dir)) {
      for (Path path : walk.sorted(Comparator.reverseOrder()).toList())
        Files.deleteIfExists(path);
    }
  }

  private static int waitFor(Process process, int seconds) throws Exception {
    if (process.waitFor(seconds, TimeUnit.SECONDS))
      return process.exitValue();
    process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
        .forEach(ProcessHandle::destroyForcibly);
    process.destroyForcibly();
    throw new IllegalStateException("process timed out after " + seconds + "s");
  }

  private static String javaTool(String name) {
    return Path.of(System.getProperty("java.home"), "bin", name).toString();
  }
}
