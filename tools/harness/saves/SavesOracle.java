import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Single-file JEP 330 entry point for the Beta 1.7.3 save-format oracle (JDK 21). Compiles the
 * save-oracle launcher, mapped twin, official twin, and inspector into {@code .worldline/saves/}
 * and delegates execution to {@code SavesRunner}.
 *
 * <pre>
 * java tools/harness/saves/SavesOracle.java verify
 * java tools/harness/saves/SavesOracle.java freeze
 * java tools/harness/saves/SavesOracle.java fresh-world|fresh-world-stop|scripted-world|...
 * </pre>
 */
public final class SavesOracle {
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private final Path root = Path.of("").toAbsolutePath().normalize();
  private final Path savesDir = root.resolve("tools/harness/saves");
  private final Path out = root.resolve(".worldline/saves");

  public static void main(String[] arguments) {
    try {
      if (arguments.length != 1) {
        throw new IllegalArgumentException(
            "usage: java tools/harness/saves/SavesOracle.java verify|freeze|CASE");
      }
      new SavesOracle().execute(arguments[0]);
    } catch (Exception error) {
      System.err.println("saves oracle failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(String command) throws Exception {
    require(Runtime.version().feature() == 21,
        "the save-format oracle is pinned to JDK 21 (HashMap/HashSet iteration order)");
    Files.createDirectories(out);
    Path mappedBin = root.resolve("local/workspaces/b1.7.3/minecraft_server/bin");
    require(Files.isRegularFile(mappedBin.resolve("net/minecraft/src/World.class")),
        "mapped server classes missing under " + mappedBin);
    Path officialJar = officialJar();
    Path classes = build(mappedBin, officialJar);
    List<String> runnerCmd = List.of(
        javaTool("java"),
        "-Xmx1g",
        "-Djava.awt.headless=true",
        "-cp", classes.resolve("inspector").toString(),
        "SavesRunner",
        root.toString(),
        out.toString(),
        classes.toString(),
        officialJar.toString(),
        command);
    ProcessBuilder builder = new ProcessBuilder(runnerCmd).directory(root.toFile()).inheritIO();
    stripDisplay(builder);
    Process process = builder.start();
    if (!process.waitFor(900, TimeUnit.SECONDS)) {
      process.destroyForcibly();
      throw new IllegalStateException("SavesRunner timed out");
    }
    if (process.exitValue() != 0) {
      System.exit(process.exitValue());
    }
  }

  private Path build(Path mappedBin, Path officialJar) throws Exception {
    Path classes = out.resolve("classes");
    deleteTree(classes);
    javac(classes.resolve("launcher"), null, sources(savesDir.resolve("launcher")), true);
    List<Path> common = sources(savesDir.resolve("common"));
    List<Path> mappedSources = new ArrayList<>(common);
    mappedSources.addAll(sources(savesDir.resolve("mapped")));
    javac(classes.resolve("mapped"), mappedBin, mappedSources, false);
    List<Path> officialSources = new ArrayList<>(common);
    officialSources.addAll(sources(savesDir.resolve("official")));
    javac(classes.resolve("official"), officialJar, officialSources, false);
    javac(classes.resolve("inspector"), null, sources(savesDir.resolve("inspector")), false);
    extractResources(officialJar, classes.resolve("resources"));
    return classes;
  }

  private void javac(Path output, Path classpath, List<Path> sources, boolean internalAsm)
      throws Exception {
    Files.createDirectories(output);
    List<String> command = new ArrayList<>(List.of(
        javaTool("javac"), "-J-Xmx1g", "-encoding", "UTF-8", "-Xlint:all", "-Werror",
        "-d", output.toString()));
    if (internalAsm) {
      command.addAll(List.of(
          "--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED"));
    } else {
      command.addAll(List.of("--release", "21"));
      if (classpath != null) {
        command.addAll(List.of("-cp", classpath.toString()));
      }
    }
    sources.forEach(source -> command.add(source.toString()));
    ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).inheritIO();
    stripDisplay(builder);
    Process process = builder.start();
    if (!process.waitFor(180, TimeUnit.SECONDS)) {
      process.destroyForcibly();
      throw new IllegalStateException("javac timed out for " + output);
    }
    require(process.exitValue() == 0, "javac failed for " + output);
  }

  private Path officialJar() throws Exception {
    Properties props = new Properties();
    try (InputStream in = Files.newInputStream(
        root.resolve("artifacts/minecraft-b1.7.3-server.properties"))) {
      props.load(in);
    }
    Path jar = root.resolve(props.getProperty("local.path"));
    require(Files.isRegularFile(jar), "official server JAR is missing: " + jar);
    String sha = HexFormat.of().formatHex(
        MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(jar)));
    require(sha.equals(props.getProperty("expected.sha256")),
        "official server JAR SHA-256 mismatch");
    return jar;
  }

  private static void extractResources(Path jar, Path output) throws IOException {
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        String name = entry.getName();
        if (entry.isDirectory() || name.endsWith(".class")
            || name.startsWith("META-INF/") || name.contains("..")) {
          continue;
        }
        Path target = output.resolve(name);
        Files.createDirectories(target.getParent());
        Files.write(target, zip.readAllBytes());
      }
    }
  }

  private static List<Path> sources(Path directory) throws IOException {
    try (Stream<Path> files = Files.list(directory)) {
      return new ArrayList<>(
          files.filter(path -> path.toString().endsWith(".java")).sorted().toList());
    }
  }

  private static void deleteTree(Path target) throws IOException {
    if (!Files.exists(target)) {
      return;
    }
    if (Files.isDirectory(target)) {
      List<Path> children;
      try (Stream<Path> stream = Files.list(target)) {
        children = stream.toList();
      }
      for (Path child : children) {
        deleteTree(child);
      }
    }
    Files.deleteIfExists(target);
  }

  private static void stripDisplay(ProcessBuilder builder) {
    builder.environment().remove("DISPLAY");
    builder.environment().remove("WAYLAND_DISPLAY");
  }

  private static String javaTool(String name) {
    return Path.of(System.getProperty("java.home")).resolve("bin").resolve(name).toString();
  }

  private static void require(boolean condition, String message) {
    if (!condition) {
      throw new IllegalStateException(message);
    }
  }
}
