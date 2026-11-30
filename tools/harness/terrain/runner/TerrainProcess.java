import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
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
    return builder;
  }

  static String runCapture(Path directory, List<String> command, int timeoutSeconds)
      throws Exception {
    Process process = headless(command, directory).redirectErrorStream(true).start();
    byte[] raw = process.getInputStream().readAllBytes();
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

  static void destroyTree(Process process) {
    process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
        .forEach(ProcessHandle::destroyForcibly);
    process.destroyForcibly();
  }

  static void deleteTree(Path target) throws IOException {
    if (!Files.exists(target))
      return;
    try (Stream<Path> walk = Files.walk(target)) {
      for (Path path : walk.sorted(Comparator.reverseOrder()).toList())
        Files.deleteIfExists(path);
    }
  }

  static List<Path> javaSources(Path directory) throws IOException {
    try (Stream<Path> files = Files.list(directory)) {
      return new ArrayList<>(
          files.filter(p -> p.toString().endsWith(".java")).sorted().toList());
    }
  }

  static String javaTool(String name) {
    return Path.of(System.getProperty("java.home"), "bin", name).toString();
  }

  static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
