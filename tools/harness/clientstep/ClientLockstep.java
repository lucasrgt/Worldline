import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Client lockstep oracle: runs a {@code client-script 1} through the mapped twin (RetroMCP
 * recompiled client) and the official twin (the same driver remapped onto the untouched client
 * JAR), each twice in fresh headless JVMs, and requires four byte-identical trace files. Supports
 * {@code --game b1.7.3} (default) and {@code --game 1.2.5}. See docs/CLIENT_LOCKSTEP.md.
 */
public final class ClientLockstep {
  private static final int TIMEOUT_SECONDS = 14400;

  private ClientLockstep() {
  }

  public static void main(String[] arguments) {
    try {
      if (javaFeature() != 21) {
        throw new IllegalStateException(
            "the client lockstep is pinned to JDK 21 (HashMap order)");
      }
      Path root = Paths.get("").toAbsolutePath().normalize();
      if (!Files.isDirectory(root.resolve("tools/harness/clientstep/runner"))) {
        throw new IllegalStateException("run from the Worldline repository root");
      }
      Path classes = compileRunner(root);
      List<String> command = new ArrayList<String>(Arrays.asList(
          javaTool("java"), "-Xmx1g", "-Djava.awt.headless=true",
          "-cp", classes.toString(), "ClientstepRunner"));
      command.addAll(Arrays.asList(arguments));
      ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).inheritIO();
      Map<String, String> environment = builder.environment();
      environment.remove("DISPLAY");
      environment.remove("WAYLAND_DISPLAY");
      environment.remove("XAUTHORITY");
      int exit = waitFor(builder.start(), TIMEOUT_SECONDS);
      if (exit != 0) {
        System.exit(exit);
      }
    } catch (Exception error) {
      System.err.println("client lockstep failed: " + error.getMessage());
      System.exit(1);
    }
  }

  /** Recompiles the runner into a cleared flat class directory on every start. */
  private static Path compileRunner(Path root) throws Exception {
    List<Path> sources = new ArrayList<Path>();
    try (Stream<Path> files = Files.list(root.resolve("tools/harness/clientstep/runner"))) {
      files.filter(path -> path.toString().endsWith(".java")).sorted().forEach(sources::add);
    }
    sources.add(root.resolve("tools/harness/HexDigest.java"));
    sources.add(root.resolve("tools/harness/SafeTreeDelete.java"));
    Path output = root.resolve(".worldline/clientstep/runner");
    clear(output);
    Files.createDirectories(output);
    List<String> javac = new ArrayList<String>(Arrays.asList(
        javaTool("javac"), "-J-Xmx1g", "-encoding", "UTF-8",
        "--release", "21", "-Xlint:all,-options,-serial", "-Werror", "-d", output.toString()));
    for (Path source : sources) {
      javac.add(source.toString());
    }
    int exit = waitFor(
        new ProcessBuilder(javac).directory(root.toFile()).inheritIO().start(), 180);
    if (exit != 0) {
      throw new IllegalStateException("javac of the client lockstep runner exited " + exit);
    }
    return output;
  }

  /** The runner classes live in the default package, so the output is one flat directory. */
  private static void clear(Path output) throws IOException {
    if (!Files.exists(output)) {
      return;
    }
    try (Stream<Path> files = Files.list(output)) {
      for (Path file : files.collect(Collectors.toList())) {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
          throw new IllegalStateException("unexpected entry in " + output + ": " + file);
        }
        Files.delete(file);
      }
    }
  }

  private static int waitFor(Process process, int seconds) throws Exception {
    if (process.waitFor(seconds, TimeUnit.SECONDS)) {
      return process.exitValue();
    }
    process.destroyForcibly();
    throw new IllegalStateException("client lockstep timed out after " + seconds + "s");
  }

  private static int javaFeature() {
    String spec = System.getProperty("java.specification.version", "");
    return Integer.parseInt(spec.startsWith("1.") ? spec.substring(2) : spec);
  }

  private static String javaTool(String name) {
    return Paths.get(System.getProperty("java.home"), "bin", name).toString();
  }
}
