import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Single-file JDK 21 entry point for the Worldline worldgen oracle (Beta 1.7.3 and Minecraft
 * 1.2.5).
 *
 * <pre>
 * java -Xmx1g tools/harness/terrain/TerrainOracle.java verify [--game b1.7.3|1.2.5]
 * java -Xmx1g tools/harness/terrain/TerrainOracle.java freeze [--game b1.7.3|1.2.5]
 * java -Xmx1g tools/harness/terrain/TerrainOracle.java coverage [--game b1.7.3|1.2.5]
 * java -Xmx1g tools/harness/terrain/TerrainOracle.java generate-20 [--game b1.7.3|1.2.5]
 * java -Xmx1g tools/harness/terrain/TerrainOracle.java run SEED DIM [--game b1.7.3|1.2.5]
 * java -Xmx1g tools/harness/terrain/TerrainOracle.java real-start SEED [--game b1.7.3|1.2.5]
 * java -Xmx1g tools/harness/terrain/TerrainOracle.java check-m111
 * </pre>
 */
public final class TerrainOracle {
  private TerrainOracle() {
  }

  public static void main(String[] arguments) {
    try {
      if (javaFeature() != 21)
        throw new IllegalStateException(
            "terrain oracle is pinned to JDK 21 (found JDK " + javaFeature() + ")");
      if (arguments.length == 0)
        throw new IllegalArgumentException(
            "usage: java -Xmx1g tools/harness/terrain/TerrainOracle.java "
                + "verify|freeze|coverage|generate-N|run SEED DIM|real-start SEED|check-m111"
                + " [--game b1.7.3|1.2.5]");
      List<String> rest = new ArrayList<String>(Arrays.asList(arguments));
      boolean fast = rest.remove("--fast") || "fast".equals(System.getenv("WORLDLINE_VERIFY"));
      if (fast && !"verify".equals(rest.get(0)))
        throw new IllegalArgumentException(rest.get(0) + " refuses WORLDLINE_VERIFY=fast (verify only)");
      Path root = Paths.get("").toAbsolutePath().normalize();
      Path classes = compileRunner(root);
      List<String> command = new ArrayList<String>(Arrays.asList(
          javaTool("java"), "-Xmx1g", "-Djava.awt.headless=true",
          "-cp", classes.toString(), "TerrainRunner"));
      command.addAll(rest);
      ProcessBuilder builder = headless(command, root).inheritIO();
      if (fast)
        builder.environment().put("WORLDLINE_VERIFY", "fast");
      Process process = builder.start();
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
    List<Path> sources = new ArrayList<Path>();
    try (Stream<Path> files = Files.list(runnerDir)) {
      for (Path p : files.collect(Collectors.toList()))
        if (p.toString().endsWith(".java"))
          sources.add(p);
    }
    Collections.sort(sources);
    sources.add(root.resolve("tools/harness/HexDigest.java"));
    sources.add(root.resolve("tools/harness/JvmThroughput.java"));
    sources.add(root.resolve("tools/harness/CompileStamp.java"));
    sources.add(root.resolve("tools/harness/VerifyMode.java"));
    sources.add(root.resolve("tools/harness/GameSlots.java"));
    sources.add(root.resolve("tools/harness/SensitivityRun.java"));
    sources.add(root.resolve("tools/harness/VerifyReceipt.java"));
    sources.add(root.resolve("tools/harness/BoundedSleep.java"));
    sources.add(root.resolve("tools/harness/TwinJava.java"));
    sources.add(root.resolve("tools/harness/GameJdk.java"));
    sources.add(root.resolve("tools/harness/ObservedHashes.java"));
    Path out = root.resolve(".worldline/terrain/classes/runner");
    Path stamp = out.resolve(".stamp");
    String key = stampKey(root, sources);
    if (Files.isRegularFile(out.resolve("TerrainRunner.class")) && Files.isRegularFile(stamp)
        && new String(Files.readAllBytes(stamp), StandardCharsets.UTF_8).equals(key))
      return out;
    cleanDir(out);
    Files.createDirectories(out);
    List<String> javac = new ArrayList<String>(Arrays.asList(javaTool("javac"), "-J-Xmx1g",
        "-encoding", "UTF-8", "--release", "21", "-Xlint:all,-options", "-Werror",
        "-d", out.toString()));
    for (Path source : sources)
      javac.add(source.toString());
    Process process = headless(javac, root).inheritIO().start();
    int exit = waitFor(process, 180);
    if (exit != 0)
      throw new IllegalStateException("javac runner exited " + exit);
    Files.write(stamp, key.getBytes(StandardCharsets.UTF_8));
    return out;
  }

  private static ProcessBuilder headless(List<String> command, Path directory) {
    ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile());
    Map<String, String> env = builder.environment();
    env.remove("DISPLAY");
    env.remove("WAYLAND_DISPLAY");
    env.remove("XAUTHORITY");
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
      List<Path> paths = walk.sorted(Comparator.reverseOrder()).collect(Collectors.toList());
      for (Path path : paths)
        Files.deleteIfExists(path);
    }
  }

  private static int waitFor(Process process, int seconds) throws Exception {
    if (process.waitFor(seconds, TimeUnit.SECONDS))
      return process.exitValue();
    process.destroyForcibly();
    throw new IllegalStateException("process timed out after " + seconds + "s");
  }

  private static int javaFeature() {
    String spec = System.getProperty("java.specification.version", "0");
    if (spec.startsWith("1."))
      return Integer.parseInt(spec.substring(2));
    return Integer.parseInt(spec);
  }

  private static String javaTool(String name) {
    return Paths.get(System.getProperty("java.home"), "bin", name).toString();
  }
}
