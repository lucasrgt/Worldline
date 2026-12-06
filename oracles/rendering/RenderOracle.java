import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Single-file JDK 21 entry point for the Worldline Render &amp; GUI Oracle (Milestone M6).
 *
 * <pre>
 * java oracles/rendering/RenderOracle.java verify [scene]
 * java oracles/rendering/RenderOracle.java freeze [scene]
 * java oracles/rendering/RenderOracle.java scenes
 * java oracles/rendering/RenderOracle.java dump [scene]
 * </pre>
 */
public final class RenderOracle {
  private RenderOracle() {
  }

  public static void main(String[] arguments) {
    try {
      if (Runtime.version().feature() != 21) {
        throw new IllegalStateException(
            "render oracle is pinned to JDK 21 (found JDK " + Runtime.version().feature() + ")");
      }
      if (arguments.length == 0) {
        throw new IllegalArgumentException(
            "usage: java oracles/rendering/RenderOracle.java verify|freeze|scenes|dump"
                + "|coverage|coverage-official|options-verify|options-freeze|calibrate");
      }
      List<String> rest = new ArrayList<>(Arrays.asList(arguments));
      boolean fast = rest.remove("--fast") || "fast".equals(System.getenv("WORLDLINE_VERIFY"));
      if (fast && !"verify".equals(rest.get(0)) && !"options-verify".equals(rest.get(0))) {
        throw new IllegalArgumentException(rest.get(0) + " refuses WORLDLINE_VERIFY=fast (verify only)");
      }
      Path root = Path.of("").toAbsolutePath().normalize();
      Path classes = compileRunner(root);
      if (rest.size() == 1 && "--compile-only".equals(rest.get(0))) {
        return;
      }
      List<String> command = new ArrayList<>(List.of(
          javaTool("java"), "-Xmx1g", "-Djava.awt.headless=true",
          "-cp", classes.toString(), "RenderRunner"));
      command.addAll(rest);
      ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).inheritIO();
      if (fast) {
        builder.environment().put("WORLDLINE_VERIFY", "fast");
      }
      Process process = builder.start();
      int exit = waitFor(process, 7200);
      if (exit != 0) {
        System.exit(exit);
      }
    } catch (Exception error) {
      System.err.println("render oracle failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private static Path compileRunner(Path root) throws Exception {
    Path runnerDir = root.resolve("oracles/rendering/runner");
    List<Path> sources = new ArrayList<>();
    try (Stream<Path> files = Files.list(runnerDir)) {
      files.filter(p -> p.toString().endsWith(".java")).sorted().forEach(sources::add);
    }
    sources.add(root.resolve("oracles/harness/HexDigest.java"));
    sources.add(root.resolve("oracles/harness/JvmThroughput.java"));
    sources.add(root.resolve("oracles/harness/CompileStamp.java"));
    sources.add(root.resolve("oracles/harness/VerifyMode.java"));
    sources.add(root.resolve("oracles/harness/GameSlots.java"));
    sources.add(root.resolve("oracles/harness/BoundedSleep.java"));
    sources.add(root.resolve("oracles/harness/TwinJava.java"));
    sources.add(root.resolve("oracles/harness/GameJdk.java"));
    sources.add(root.resolve("oracles/harness/ObservedHashes.java"));
    sources.add(root.resolve("oracles/harness/SensitivityRun.java"));
    Path out = root.resolve(".worldline/render/classes/runner");
    Path stamp = out.resolve(".stamp");
    String key = stampKey(root, sources);
    if (Files.isRegularFile(out.resolve("RenderRunner.class"))
        && Files.isRegularFile(stamp)
        && Files.readString(stamp, StandardCharsets.UTF_8).equals(key)) {
      return out;
    }
    cleanDir(out);
    Files.createDirectories(out);
    List<String> javac = new ArrayList<>(List.of(
        javaTool("javac"), "-encoding", "UTF-8", "--release", "21",
        "-Xlint:all", "-Werror", "-d", out.toString()));
    for (Path source : sources) {
      javac.add(source.toString());
    }
    Process process = new ProcessBuilder(javac).directory(root.toFile()).inheritIO().start();
    int exit = waitFor(process, 180);
    if (exit != 0) {
      throw new IllegalStateException("javac runner exited " + exit);
    }
    Files.writeString(stamp, key, StandardCharsets.UTF_8);
    return out;
  }

  private static String stampKey(Path root, List<Path> sources) throws IOException {
    StringBuilder out = new StringBuilder(System.getProperty("java.version")).append('\n');
    for (Path source : sources) {
      out.append(root.relativize(source)).append(':')
          .append(Files.size(source)).append(':')
          .append(Files.getLastModifiedTime(source).toMillis()).append('\n');
    }
    return out.toString();
  }

  private static void cleanDir(Path dir) throws IOException {
    if (!Files.exists(dir)) {
      return;
    }
    try (Stream<Path> walk = Files.walk(dir)) {
      for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
        Files.deleteIfExists(path);
      }
    }
  }

  private static int waitFor(Process process, int seconds) throws Exception {
    if (process.waitFor(seconds, TimeUnit.SECONDS)) {
      return process.exitValue();
    }
    process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
        .forEach(ProcessHandle::destroyForcibly);
    process.destroyForcibly();
    throw new IllegalStateException("process timed out after " + seconds + "s");
  }

  private static String javaTool(String name) {
    return Path.of(System.getProperty("java.home"), "bin", name).toString();
  }
}
