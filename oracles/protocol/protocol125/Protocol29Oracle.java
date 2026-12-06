import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Single-file entry point for the Minecraft 1.2.5 (Protocol 29) mod-scoped protocol smoke oracle.
 *
 * <pre>
 * java -Xmx1g oracles/protocol/protocol125/Protocol29Oracle.java dry-run [--variant <id>]
 * java -Xmx1g oracles/protocol/protocol125/Protocol29Oracle.java verify [--fast] [--variant <id>]
 * java -Xmx1g oracles/protocol/protocol125/Protocol29Oracle.java freeze [--variant <id>]
 * java -Xmx1g oracles/protocol/protocol125/Protocol29Oracle.java coverage [--variant <id>]
 * java -Xmx1g oracles/protocol/protocol125/Protocol29Oracle.java selftest
 * </pre>
 */
public final class Protocol29Oracle {
  private final Path root = Paths.get("").toAbsolutePath().normalize();
  private final Path srcDir = root.resolve("oracles/protocol/protocol125");
  private final Path workDir = root.resolve(".worldline/protocol125");

  public static void main(String[] arguments) {
    try {
      String javaSpec = System.getProperty("java.specification.version", "");
      if (!"21".equals(javaSpec)) {
        throw new IllegalStateException("Protocol 29 oracle requires JDK 21 (found " + javaSpec + ")");
      }
      List<String> rest = new ArrayList<String>(Arrays.asList(arguments));
      boolean fastFlag = rest.remove("--fast");
      String envMode = System.getenv("WORLDLINE_VERIFY");
      boolean envFast = false;
      if (envMode != null && !envMode.isEmpty() && !"full".equals(envMode)) {
        if ("fast".equals(envMode)) {
          envFast = true;
        } else {
          throw new IllegalStateException("WORLDLINE_VERIFY must be fast or full, not " + envMode);
        }
      }
      boolean fast = fastFlag || envFast;
      if (rest.isEmpty()) {
        throw new IllegalArgumentException(
            "usage: java -Xmx1g oracles/protocol/protocol125/Protocol29Oracle.java "
                + "<dry-run|verify|freeze|coverage|selftest> [--fast] [--variant <id>] "
                + "[--scenario <id>]");
      }
      String mode = rest.get(0);
      if (fast && !"verify".equals(mode)) {
        throw new IllegalArgumentException(mode + " refuses WORLDLINE_VERIFY=fast: "
            + "fast mode only confirms frozen evidence and never writes it; run it in full mode");
      }
      new Protocol29Oracle().execute(rest, fast);
    } catch (Exception error) {
      System.err.println("protocol29 oracle failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(List<String> arguments, boolean fast) throws Exception {
    Files.createDirectories(workDir);
    Properties serverMeta = loadProps(root.resolve("games/1.2.5/artifacts/minecraft-1.2.5-server.properties"));
    Path serverJar = root.resolve(serverMeta.getProperty("local.path", "")).toAbsolutePath().normalize();
    String expectedSha = serverMeta.getProperty("expected.sha256", "").trim();
    if (!Files.isRegularFile(serverJar)) {
      throw new IllegalStateException("official 1.2.5 server JAR missing: " + serverJar);
    }
    Path classes = workDir.resolve("classes");
    Path harnessClasses = workDir.resolve("classes-harness");
    cleanDir(classes);
    cleanDir(harnessClasses);

    List<Path> sources = listJava(srcDir);
    sources.add(root.resolve("oracles/harness/BoundedSleep.java"));
    javac(classes, "8", null, sources);
    javac(harnessClasses, "21", classes.toString(), Arrays.asList(
        root.resolve("oracles/harness/HexDigest.java"),
        root.resolve("oracles/harness/JvmThroughput.java"),
        root.resolve("oracles/harness/GameSlots.java"),
        root.resolve("oracles/harness/VerifyMode.java"),
        root.resolve("oracles/harness/VerifyReceipt.java"),
        root.resolve("oracles/harness/TwinJava.java"),
        root.resolve("oracles/harness/GameJdk.java"),
        root.resolve("oracles/harness/ObservedHashes.java")));

    String cp = classes.toString() + File.pathSeparator + harnessClasses.toString();
    List<String> cmd = new ArrayList<String>();
    cmd.add(javaTool("java"));
    cmd.add("-Xms64m");
    cmd.add("-Xmx1g");
    cmd.add("-Djava.awt.headless=true");
    cmd.add("-cp");
    cmd.add(cp);
    cmd.add("Protocol29Runner");
    cmd.add(root.toString());
    cmd.add(workDir.toString());
    cmd.add(serverJar.toString());
    cmd.add(expectedSha);
    cmd.addAll(arguments);

    ProcessBuilder pb = new ProcessBuilder(cmd).directory(root.toFile()).inheritIO();
    stripDisplay(pb);
    if (fast) {
      pb.environment().put("WORLDLINE_VERIFY", "fast");
    }
    Process process = pb.start();
    if (!process.waitFor(1800, TimeUnit.SECONDS)) {
      process.destroyForcibly();
      throw new IllegalStateException("Protocol29Runner timed out after 1800s");
    }
    int exit = process.exitValue();
    if (exit != 0) {
      System.exit(exit);
    }
  }

  private void javac(Path output, String release, String classpath, List<Path> sources)
      throws Exception {
    Files.createDirectories(output);
    List<String> cmd = new ArrayList<String>();
    cmd.add(javaTool("javac"));
    cmd.add("-J-Xmx1g");
    cmd.add("-encoding");
    cmd.add("UTF-8");
    cmd.add("--release");
    cmd.add(release);
    cmd.add("-Xlint:all,-options");
    cmd.add("-Werror");
    if (classpath != null) {
      cmd.add("-cp");
      cmd.add(classpath);
    }
    cmd.add("-d");
    cmd.add(output.toString());
    for (Path source : sources) {
      cmd.add(source.toString());
    }
    ProcessBuilder pb = new ProcessBuilder(cmd).directory(root.toFile()).inheritIO();
    stripDisplay(pb);
    Process p = pb.start();
    if (!p.waitFor(180, TimeUnit.SECONDS) || p.exitValue() != 0) {
      p.destroyForcibly();
      throw new IllegalStateException("javac --release " + release + " failed for " + output);
    }
  }

  private static Properties loadProps(Path path) throws IOException {
    Properties props = new Properties();
    try (InputStream in = Files.newInputStream(path)) {
      props.load(in);
    }
    return props;
  }

  private static List<Path> listJava(Path dir) throws IOException {
    try (Stream<Path> stream = Files.list(dir)) {
      return stream.filter(p -> p.toString().endsWith(".java"))
          .sorted().collect(Collectors.toList());
    }
  }

  private static void cleanDir(Path target) throws IOException {
    if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
      return;
    }
    if (Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
      List<Path> children;
      try (Stream<Path> stream = Files.list(target)) {
        children = stream.collect(Collectors.toList());
      }
      for (Path child : children) {
        cleanDir(child);
      }
    }
    Files.deleteIfExists(target);
  }

  private static void stripDisplay(ProcessBuilder pb) {
    pb.environment().remove("DISPLAY");
    pb.environment().remove("WAYLAND_DISPLAY");
    pb.environment().remove("XAUTHORITY");
  }

  private static String javaTool(String name) {
    boolean win = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    return Paths.get(System.getProperty("java.home"), "bin", name + (win ? ".exe" : "")).toString();
  }
}
