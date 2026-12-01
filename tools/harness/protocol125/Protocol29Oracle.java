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
 * java -Xmx1g tools/harness/protocol125/Protocol29Oracle.java dry-run [--scenario &lt;id&gt;]
 * java -Xmx1g tools/harness/protocol125/Protocol29Oracle.java verify [--scenario &lt;id&gt;]
 * java -Xmx1g tools/harness/protocol125/Protocol29Oracle.java freeze [--scenario &lt;id&gt;]
 * java -Xmx1g tools/harness/protocol125/Protocol29Oracle.java selftest
 * </pre>
 */
public final class Protocol29Oracle {
  private final Path root = Paths.get("").toAbsolutePath().normalize();
  private final Path srcDir = root.resolve("tools/harness/protocol125");
  private final Path workDir = root.resolve(".worldline/protocol125");

  public static void main(String[] arguments) {
    try {
      String javaSpec = System.getProperty("java.specification.version", "");
      if (!"21".equals(javaSpec)) {
        throw new IllegalStateException("Protocol 29 oracle requires JDK 21 (found " + javaSpec + ")");
      }
      if (arguments.length == 0) {
        throw new IllegalArgumentException(
            "usage: java -Xmx1g tools/harness/protocol125/Protocol29Oracle.java "
                + "<dry-run|verify|freeze|selftest> [--scenario <id>]");
      }
      new Protocol29Oracle().execute(arguments);
    } catch (Exception error) {
      System.err.println("protocol29 oracle failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(String[] arguments) throws Exception {
    Files.createDirectories(workDir);
    Properties serverMeta = loadProps(root.resolve("artifacts/minecraft-1.2.5-server.properties"));
    Path serverJar = root.resolve(serverMeta.getProperty("local.path", "")).toAbsolutePath().normalize();
    String expectedSha = serverMeta.getProperty("expected.sha256", "").trim();
    if (!Files.isRegularFile(serverJar)) {
      throw new IllegalStateException("official 1.2.5 server JAR missing: " + serverJar);
    }
    Path classes = workDir.resolve("classes");
    Path digestClasses = workDir.resolve("classes-digest");
    cleanDir(classes);
    cleanDir(digestClasses);

    javac(digestClasses, "21",
        Arrays.asList(root.resolve("tools/harness/HexDigest.java")));
    List<Path> sources = listJava(srcDir);
    sources.add(root.resolve("tools/harness/BoundedSleep.java"));
    javac(classes, "8", sources);

    String cp = classes.toString() + File.pathSeparator + digestClasses.toString();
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
    cmd.addAll(Arrays.asList(arguments));

    ProcessBuilder pb = new ProcessBuilder(cmd).directory(root.toFile()).inheritIO();
    stripDisplay(pb);
    Process process = pb.start();
    if (!process.waitFor(900, TimeUnit.SECONDS)) {
      process.destroyForcibly();
      throw new IllegalStateException("Protocol29Runner timed out after 900s");
    }
    int exit = process.exitValue();
    if (exit != 0) {
      System.exit(exit);
    }
  }

  private void javac(Path output, String release, List<Path> sources) throws Exception {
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
