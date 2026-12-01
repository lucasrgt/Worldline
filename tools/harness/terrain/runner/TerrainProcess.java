import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Subprocess and filesystem utilities for the worldgen oracle runner. */
final class TerrainProcess {
  private TerrainProcess() {
  }

  static ProcessBuilder headless(List<String> command, Path directory) {
    ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile());
    Map<String, String> env = builder.environment();
    env.remove("DISPLAY");
    env.remove("WAYLAND_DISPLAY");
    env.remove("XAUTHORITY");
    return builder;
  }

  static String runCapture(Path directory, List<String> command, int timeoutSeconds)
      throws Exception {
    Process process = headless(command, directory).redirectErrorStream(true).start();
    byte[] raw = readAll(process.getInputStream());
    if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
      destroyTree(process);
      throw new IllegalStateException("command timed out: " + command.get(0));
    }
    String output = new String(raw, StandardCharsets.UTF_8);
    if (process.exitValue() != 0)
      throw new IllegalStateException(
          command.get(0) + " exited " + process.exitValue() + ":\n" + output);
    return output;
  }

  static byte[] readAll(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buf = new byte[8192];
    int n;
    while ((n = in.read(buf)) >= 0)
      out.write(buf, 0, n);
    return out.toByteArray();
  }

  static void destroyTree(Process process) {
    process.destroyForcibly();
  }

  static void deleteTree(Path target) throws IOException {
    if (!Files.exists(target))
      return;
    try (Stream<Path> walk = Files.walk(target)) {
      List<Path> paths = walk.sorted(Comparator.reverseOrder()).collect(Collectors.toList());
      for (Path path : paths)
        Files.deleteIfExists(path);
    }
  }

  static List<Path> javaSources(Path directory) throws IOException {
    List<Path> result = new ArrayList<Path>();
    try (Stream<Path> files = Files.list(directory)) {
      List<Path> items = files.collect(Collectors.toList());
      for (Path p : items)
        if (p.toString().endsWith(".java"))
          result.add(p);
    }
    Collections.sort(result);
    return result;
  }

  static String javaTool(String name) {
    return Paths.get(System.getProperty("java.home"), "bin", name).toString();
  }

  static int javaFeature() {
    String spec = System.getProperty("java.specification.version", "0");
    if (spec.startsWith("1."))
      return Integer.parseInt(spec.substring(2));
    return Integer.parseInt(spec);
  }

  static int maxJobs() {
    String raw = System.getenv("WORLDLINE_EXTERNAL_JOBS");
    if (raw == null || raw.trim().isEmpty())
      return 2;
    try {
      int parsed = Integer.parseInt(raw.trim());
      return Math.max(1, Math.min(2, parsed));
    } catch (NumberFormatException ignored) {
      return 2;
    }
  }

  static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
