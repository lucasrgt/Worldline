import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Single-file JDK 21 entry point for Minecraft 1.2.5 headless boot smoke checks and bytecode
 * recompile audit.
 *
 * <pre>
 * java -Xmx1g games/1.2.5/adapters/boot/Mc125Smoke.java server
 * java -Xmx1g games/1.2.5/adapters/boot/Mc125Smoke.java client
 * java -Xmx1g games/1.2.5/adapters/boot/Mc125Smoke.java audit [--report]
 * java -Xmx1g games/1.2.5/adapters/boot/Mc125Smoke.java all
 * </pre>
 */
public final class Mc125Smoke {
  private Mc125Smoke() {
  }

  public static void main(String[] args) {
    try {
      if (Runtime.version().feature() != 21) {
        throw new IllegalStateException(
            "mc125 smoke requires JDK 21 (found JDK " + Runtime.version().feature() + ")");
      }
      if (args.length == 0) {
        System.err.println("usage: java -Xmx1g games/1.2.5/adapters/boot/Mc125Smoke.java"
            + " server|client|audit|all [--report]");
        System.exit(2);
      }
      Path root = Path.of("").toAbsolutePath().normalize();
      Path classes = compileRunner(root);
      List<String> cmd = new ArrayList<>(List.of(
          javaTool("java"), "-Xmx1g", "-Djava.awt.headless=true",
          "-cp", classes.toString(), "Mc125Runner"));
      cmd.addAll(Arrays.asList(args));
      ProcessBuilder pb = new ProcessBuilder(cmd).directory(root.toFile()).inheritIO();
      pb.environment().remove("DISPLAY");
      pb.environment().remove("WAYLAND_DISPLAY");
      pb.environment().remove("XAUTHORITY");
      Process process = pb.start();
      int exit = waitFor(process, 600);
      if (exit != 0) {
        System.exit(exit);
      }
    } catch (Exception error) {
      System.err.println("mc125 smoke failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private static Path compileRunner(Path root) throws Exception {
    Path runnerDir = root.resolve("games/1.2.5/adapters/boot/runner");
    List<Path> sources = new ArrayList<>();
    try (DirectoryStream<Path> stream = Files.newDirectoryStream(runnerDir)) {
      for (Path entry : stream) {
        if (entry.getFileName().toString().endsWith(".java")) {
          sources.add(entry);
        }
      }
    }
    Collections.sort(sources);
    sources.add(root.resolve("oracles/harness/HexDigest.java"));
    sources.add(root.resolve("oracles/harness/SafeTreeDelete.java"));
    sources.add(root.resolve("oracles/harness/StrictProperties.java"));
    sources.add(root.resolve("oracles/harness/BytecodeFpComparisons.java"));
    sources.add(root.resolve("oracles/harness/BytecodeFpStack.java"));
    sources.add(root.resolve("oracles/harness/BytecodeFpArithmetic.java"));
    sources.add(root.resolve("oracles/harness/RecompileFpArithAudit.java"));
    sources.add(root.resolve("tools/harness/RecompileDefectCheck.java"));
    Path out = root.resolve(".worldline/mc125/classes/runner");
    Files.createDirectories(out);
    List<String> cmd = new ArrayList<>(List.of(
        javaTool("javac"), "-encoding", "UTF-8", "--release", "21",
        "-Xlint:all,-options", "-Werror", "-d", out.toString()));
    for (Path source : sources) {
      cmd.add(source.toString());
    }
    Process process = new ProcessBuilder(cmd).directory(root.toFile()).inheritIO().start();
    int exit = waitFor(process, 120);
    if (exit != 0) {
      throw new IllegalStateException("javac mc125 runner exited " + exit);
    }
    return out;
  }

  private static int waitFor(Process process, int timeoutSeconds) throws Exception {
    if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
      process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
          .forEach(ProcessHandle::destroyForcibly);
      process.destroyForcibly();
      throw new IllegalStateException("process timed out after " + timeoutSeconds + "s");
    }
    return process.exitValue();
  }

  private static String javaTool(String name) {
    return Path.of(System.getProperty("java.home"), "bin", name).toString();
  }
}
