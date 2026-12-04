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
 * Single-file JDK 21 entry point for the Worldline mod nondeterminism scanner, inventory
 * extractor, and conflict matrix builder.
 *
 * <pre>
 * java tools/harness/modscan/ModScan.java scan [--out FILE] [--skip-libs] PATH...
 * java tools/harness/modscan/ModScan.java inventory [--out FILE] [--skip-libs] PATH...
 * java tools/harness/modscan/ModScan.java conflicts [--out FILE] [--skip-libs] PATH...
 * java tools/harness/modscan/ModScan.java all --out-dir DIR [--prefix NAME] PATH...
 * java tools/harness/modscan/ModScan.java era-delta [--out-dir DIR] [--vanilla-out FILE] [PATH...]
 * java tools/harness/modscan/ModScan.java community-fetch --era b1.7.3|1.2.5 [--dry-run]
 * java tools/harness/modscan/ModScan.java pack-facts --out FILE ID=ARCHIVE...
 * java tools/harness/modscan/ModScan.java backport-surface [--out FILE] [--local-report-dir DIR]
 * java tools/harness/modscan/ModScan.java self-test
 * </pre>
 */
public final class ModScan {
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";

  private ModScan() {
  }

  public static void main(String[] arguments) {
    try {
      if (Runtime.version().feature() != 21) {
        throw new IllegalStateException(
            "modscan is pinned to JDK 21 (found JDK " + Runtime.version().feature() + ")");
      }
      if (arguments.length == 0) {
        throw new IllegalArgumentException(
            "usage: java tools/harness/modscan/ModScan.java "
                + "<scan|inventory|conflicts|all|era-delta> [options] <path...>");
      }
      Path root = Path.of("").toAbsolutePath().normalize();
      Path classes = compileTool(root);
      List<String> command = new ArrayList<>(List.of(
          javaTool("java"),
          // The scanner JVM gets the launcher's heap ceiling, so -Xmx1g on the launcher holds.
          "-Xmx" + (Runtime.getRuntime().maxMemory() >> 20) + "m",
          "--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED",
          "--add-exports", ASM + ".tree.analysis=ALL-UNNAMED",
          "-cp", classes.toString(),
          "ModScanMain"));
      command.addAll(Arrays.asList(arguments));
      Process process = new ProcessBuilder(command).directory(root.toFile()).inheritIO().start();
      // A community fetch downloads hundreds of files one at a time under the API rate limit.
      int exit = waitFor(process, "community-fetch".equals(arguments[0]) ? 7200 : 600);
      if (exit != 0) {
        System.exit(exit);
      }
    } catch (Exception error) {
      System.err.println("modscan failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private static Path compileTool(Path root) throws Exception {
    Path toolDir = root.resolve("tools/harness/modscan/tool");
    List<Path> sources = new ArrayList<>();
    try (Stream<Path> files = Files.list(toolDir)) {
      files.filter(path -> path.toString().endsWith(".java")).sorted().forEach(sources::add);
    }
    sources.add(root.resolve("tools/harness/HexDigest.java"));
    sources.add(root.resolve("tools/harness/BoundedSleep.java"));
    Path out = root.resolve(".worldline/modscan/classes");
    Path stamp = out.resolve(".stamp");
    String key = stampKey(root, sources);
    if (Files.isRegularFile(out.resolve("ModScanMain.class")) && Files.isRegularFile(stamp)
        && Files.readString(stamp, StandardCharsets.UTF_8).equals(key)) {
      return out;
    }
    cleanDir(out);
    Files.createDirectories(out);
    List<String> javac = new ArrayList<>(List.of(
        javaTool("javac"), "-encoding", "UTF-8", "-Xlint:all", "-Werror",
        "--add-exports", ASM + "=ALL-UNNAMED",
        "--add-exports", ASM + ".tree=ALL-UNNAMED",
        "--add-exports", ASM + ".tree.analysis=ALL-UNNAMED",
        "-d", out.toString()));
    for (Path source : sources) {
      javac.add(source.toString());
    }
    Process process = new ProcessBuilder(javac).directory(root.toFile()).inheritIO().start();
    int exit = waitFor(process, 180);
    if (exit != 0) {
      throw new IllegalStateException("javac modscan exited " + exit);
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
