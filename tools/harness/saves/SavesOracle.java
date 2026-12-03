import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Single-file JEP 330 entry point for the save-format oracle (Beta 1.7.3 and Minecraft 1.2.5,
 * JDK 21). Compiles the launcher, mapped twin, official twin, and inspector into
 * {@code .worldline/saves/} and delegates execution to {@code SavesRunner}.
 *
 * <pre>
 * java -Xmx1g tools/harness/saves/SavesOracle.java verify [--game b1.7.3|1.2.5]
 * java -Xmx1g tools/harness/saves/SavesOracle.java freeze [--game b1.7.3|1.2.5]
 * java -Xmx1g tools/harness/saves/SavesOracle.java coverage [--game b1.7.3|1.2.5]
 * java -Xmx1g tools/harness/saves/SavesOracle.java CASE [--game b1.7.3|1.2.5]
 * </pre>
 */
public final class SavesOracle {
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private static final char[] HEX = "0123456789abcdef".toCharArray();
  private final Path root = Paths.get("").toAbsolutePath().normalize();
  private final Path savesDir = root.resolve("tools/harness/saves");

  public static void main(String[] arguments) {
    try {
      String game = "b1.7.3";
      List<String> pos = new ArrayList<String>();
      boolean fast = "fast".equals(System.getenv("WORLDLINE_VERIFY"));
      for (int i = 0; i < arguments.length; i++) {
        if ("--fast".equals(arguments[i])) {
          fast = true;
          continue;
        }
        if ("--game".equals(arguments[i]) && i + 1 < arguments.length) {
          game = arguments[++i];
        } else {
          pos.add(arguments[i]);
        }
      }
      if (pos.size() != 1 || (!"b1.7.3".equals(game) && !"1.2.5".equals(game))) {
        throw new IllegalArgumentException(
            "usage: java -Xmx1g tools/harness/saves/SavesOracle.java"
                + " verify|freeze|coverage|CASE [--game b1.7.3|1.2.5]");
      }
      if (fast && !"verify".equals(pos.get(0))) {
        throw new IllegalArgumentException(pos.get(0) + " refuses WORLDLINE_VERIFY=fast (verify only)");
      }
      new SavesOracle().execute(game, pos.get(0), fast);
    } catch (Exception error) {
      System.err.println("saves oracle failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(String game, String command, boolean fast) throws Exception {
    require(javaFeature() == 21,
        "the save-format oracle is pinned to JDK 21 (HashMap/HashSet iteration order)");
    boolean is125 = "1.2.5".equals(game);
    Path out = is125 ? root.resolve(".worldline/saves/1.2.5") : root.resolve(".worldline/saves");
    Files.createDirectories(out);
    Path mappedBin = root.resolve("local/workspaces/" + game + "/minecraft_server/bin");
    require(Files.isRegularFile(mappedBin.resolve("net/minecraft/src/World.class")),
        "mapped server classes missing under " + mappedBin);
    Path officialJar = officialJar(game);
    Path classes = build(out, is125, mappedBin, officialJar);
    List<String> runnerCmd = Arrays.asList(
        javaTool("java"), "-Xmx1g", "-Djava.awt.headless=true",
        "-cp", classes.resolve("inspector").toString(),
        "SavesRunner",
        root.toString(), out.toString(), classes.toString(),
        officialJar.toString(), game, command);
    ProcessBuilder builder = new ProcessBuilder(runnerCmd).directory(root.toFile()).inheritIO();
    stripDisplay(builder);
    if (fast) {
      builder.environment().put("WORLDLINE_VERIFY", "fast");
    }
    Process process = builder.start();
    if (!process.waitFor(3600, TimeUnit.SECONDS)) {
      process.destroyForcibly();
      throw new IllegalStateException("SavesRunner timed out");
    }
    if (process.exitValue() != 0) {
      System.exit(process.exitValue());
    }
  }

  private Path build(Path out, boolean is125, Path mappedBin, Path officialJar) throws Exception {
    Path classes = out.resolve("classes");
    List<Path> launcher = sources(savesDir.resolve("launcher"));
    List<Path> common = sources(savesDir.resolve("common"));
    String mappedDir = is125 ? "mapped125" : "mapped";
    String officialDir = is125 ? "official125" : "official";
    List<Path> mappedSources = new ArrayList<Path>(common);
    mappedSources.addAll(sources(savesDir.resolve(mappedDir)));
    List<Path> officialSources = new ArrayList<Path>(common);
    officialSources.addAll(sources(savesDir.resolve(officialDir)));
    List<Path> inspector = sources(savesDir.resolve("inspector"));
    inspector.add(root.resolve("tools/harness/JvmThroughput.java"));
    inspector.add(root.resolve("tools/harness/SensitivityRun.java"));
    inspector.add(root.resolve("tools/harness/VerifyMode.java"));
    inspector.add(root.resolve("tools/harness/GameSlots.java"));
    inspector.add(root.resolve("tools/harness/VerifyReceipt.java"));
    inspector.add(root.resolve("tools/harness/HexDigest.java"));
    inspector.add(root.resolve("tools/harness/BoundedSleep.java"));
    inspector.add(root.resolve("tools/harness/TwinJava.java"));
    inspector.add(root.resolve("tools/harness/GameJdk.java"));
    inspector.add(root.resolve("tools/harness/ObservedHashes.java"));
    // the classes are reused while the JDK, this file, every source and the game inputs keep their
    // size and modification time; the mapped server classes sit in two flat package directories
    List<Path> inputs = new ArrayList<Path>(Arrays.asList(savesDir.resolve("SavesOracle.java"), officialJar));
    for (List<Path> group : Arrays.asList(launcher, mappedSources, officialSources, inspector)) {
      inputs.addAll(group);
    }
    for (String pkg : Arrays.asList("net/minecraft/src", "net/minecraft/server")) {
      if (Files.isDirectory(mappedBin.resolve(pkg))) {
        try (Stream<Path> files = Files.list(mappedBin.resolve(pkg))) {
          inputs.addAll(files.sorted().collect(Collectors.toList()));
        }
      }
    }
    StringBuilder key = new StringBuilder(System.getProperty("java.home")).append('\n')
        .append(System.getProperty("java.vm.version")).append('\n');
    for (Path input : inputs) {
      key.append(input).append(' ').append(Files.size(input)).append(' ')
          .append(Files.getLastModifiedTime(input).toMillis()).append('\n');
    }
    Path stamp = out.resolve("classes.stamp");
    if (Files.isRegularFile(stamp) && Files.isDirectory(classes.resolve("inspector"))
        && new String(Files.readAllBytes(stamp), StandardCharsets.UTF_8).contentEquals(key)) {
      return classes;
    }
    Files.deleteIfExists(stamp);
    deleteTree(classes);
    javac(classes.resolve("launcher"), null, launcher, true, "21");
    javac(classes.resolve("mapped"), mappedBin, mappedSources, false, "8");
    javac(classes.resolve("official"), officialJar, officialSources, false, "8");
    javac(classes.resolve("inspector"), null, inspector, false, "21");
    extractResources(officialJar, classes.resolve("resources"));
    Files.write(stamp, key.toString().getBytes(StandardCharsets.UTF_8));
    return classes;
  }

  private void javac(Path output, Path classpath, List<Path> sources, boolean internalAsm,
      String release) throws Exception {
    Files.createDirectories(output);
    List<String> command = new ArrayList<String>(Arrays.asList(
        javaTool("javac"), "-J-Xmx1g", "-encoding", "UTF-8",
        "-Xlint:all,-options", "-Werror", "-d", output.toString()));
    if (internalAsm) {
      command.addAll(Arrays.asList(
          "--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED"));
    } else {
      command.addAll(Arrays.asList("--release", release));
      if (classpath != null) {
        command.addAll(Arrays.asList("-cp", classpath.toString()));
      }
    }
    for (Path source : sources) {
      command.add(source.toString());
    }
    ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).inheritIO();
    stripDisplay(builder);
    Process process = builder.start();
    if (!process.waitFor(180, TimeUnit.SECONDS)) {
      process.destroyForcibly();
      throw new IllegalStateException("javac timed out for " + output);
    }
    require(process.exitValue() == 0, "javac failed for " + output);
  }

  private Path officialJar(String game) throws Exception {
    Properties props = new Properties();
    try (InputStream in = Files.newInputStream(
        root.resolve("artifacts/minecraft-" + game + "-server.properties"))) {
      props.load(in);
    }
    Path jar = root.resolve(props.getProperty("local.path"));
    require(Files.isRegularFile(jar), "official server JAR is missing: " + jar);
    String sha = hex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(jar)));
    require(sha.equals(props.getProperty("expected.sha256")),
        "official server JAR SHA-256 mismatch");
    return jar;
  }

  private static String hex(byte[] bytes) {
    char[] out = new char[bytes.length * 2];
    for (int i = 0; i < bytes.length; i++) {
      int v = bytes[i] & 0xFF;
      out[i * 2] = HEX[v >>> 4];
      out[i * 2 + 1] = HEX[v & 0x0F];
    }
    return new String(out);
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
        Files.write(target, readAll(zip));
      }
    }
  }

  private static byte[] readAll(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buf = new byte[8192];
    int n;
    while ((n = in.read(buf)) >= 0) {
      out.write(buf, 0, n);
    }
    return out.toByteArray();
  }

  private static List<Path> sources(Path directory) throws IOException {
    List<Path> result = new ArrayList<Path>();
    try (Stream<Path> files = Files.list(directory)) {
      for (Path p : files.collect(Collectors.toList())) {
        if (p.toString().endsWith(".java")) {
          result.add(p);
        }
      }
    }
    Collections.sort(result);
    return result;
  }

  private static void deleteTree(Path target) throws IOException {
    if (!Files.exists(target)) {
      return;
    }
    if (Files.isDirectory(target)) {
      List<Path> children;
      try (Stream<Path> stream = Files.list(target)) {
        children = stream.collect(Collectors.toList());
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
    builder.environment().remove("XAUTHORITY");
  }

  private static int javaFeature() {
    String spec = System.getProperty("java.specification.version", "0");
    if (spec.startsWith("1.")) {
      return Integer.parseInt(spec.substring(2));
    }
    return Integer.parseInt(spec);
  }

  private static String javaTool(String name) {
    return Paths.get(System.getProperty("java.home"), "bin", name).toString();
  }

  private static void require(boolean condition, String message) {
    if (!condition) {
      throw new IllegalStateException(message);
    }
  }
}
