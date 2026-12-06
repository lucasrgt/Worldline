import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Reproducibly builds the examplemod probe for the controlled b1.7.3 runtime. It compiles against
 * the local mapped game classes and the B173Mod entrypoint; the JAR holds only the probe's own
 * classes and its descriptor.
 *
 * <pre>
 * java -Xmx512m loaders/probes/examplemod/BuildExampleModProbe.java [--install] [--verify-reproducible]
 * </pre>
 */
public final class BuildExampleModProbe {
  static final String NAME = "worldline-probe-examplemod";
  static final LocalDateTime FIXED_TIME = LocalDateTime.of(2020, 1, 1, 0, 0, 0);
  final Path root = Path.of("").toAbsolutePath().normalize();
  final Path probe = root.resolve("loaders/probes/examplemod");

  public static void main(String[] arguments) throws Exception {
    List<String> flags = Arrays.asList(arguments);
    for (String flag : flags)
      if (!flag.equals("--install") && !flag.equals("--verify-reproducible")) {
        System.err.println("usage: java loaders/probes/examplemod/BuildExampleModProbe.java "
            + "[--install] [--verify-reproducible]");
        System.exit(2);
      }
    BuildExampleModProbe builder = new BuildExampleModProbe();
    Path out = builder.root.resolve(".worldline/probes");
    Path jar = builder.build(out.resolve(NAME + ".jar"));
    String sha = sha256(jar);
    System.out.println("BUILT examplemod path=" + jar + " bytes=" + Files.size(jar) + " sha256=" + sha);
    if (flags.contains("--verify-reproducible")) {
      Path second = builder.build(out.resolve(NAME + ".check.jar"));
      boolean same = Arrays.equals(Files.readAllBytes(jar), Files.readAllBytes(second));
      Files.delete(second);
      if (!same) throw new IllegalStateException("non-reproducible examplemod build");
      System.out.println("REPRODUCIBLE_OK examplemod sha256=" + sha);
    }
    if (flags.contains("--install")) {
      Path bucket = builder.root.resolve("local/mods").resolve(sha);
      Files.createDirectories(bucket);
      Files.copy(jar, bucket.resolve(NAME + ".jar"), StandardCopyOption.REPLACE_EXISTING);
      System.out.println("INSTALLED " + bucket.resolve(NAME + ".jar"));
    }
  }

  Path build(Path jar) throws Exception {
    Path classes = Files.createTempDirectory("worldline-examplemod-");
    try {
      Path mapped = require(root.resolve("local/workspaces/b1.7.3/minecraft/bin"));
      Path api = require(root.resolve(".worldline/build/classes/api"));
      List<String> javac = new ArrayList<>(List.of("javac", "-J-Xmx512m", "-encoding", "UTF-8", "--release", "8",
          "-Xlint:all,-options", "-Werror", "-implicit:none", "-classpath", mapped + java.io.File.pathSeparator + api,
          "-sourcepath", root.resolve("games/b1.7.3/adapters/client/src/main/java").toString(), "-d", classes
                  .toString()));
      for (Path source : files(probe.resolve("src"), ".java")) javac.add(source.toString());
      Process process = new ProcessBuilder(javac).directory(root.toFile()).inheritIO().start();
      if (process.waitFor() != 0) throw new IllegalStateException("javac failed");
      Map<String, byte[]> entries = new TreeMap<>();
      entries.put("META-INF/MANIFEST.MF", ("Manifest-Version: 1.0\nImplementation-Title: " + NAME
          + "\nImplementation-Version: 1.0.0\n\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
      add(entries, classes);
      add(entries, probe.resolve("resources"));
      Files.createDirectories(jar.getParent());
      try (OutputStream output = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(output)) {
        for (Map.Entry<String, byte[]> item : entries.entrySet()) {
          ZipEntry entry = new ZipEntry(item.getKey());
          entry.setTimeLocal(FIXED_TIME);
          zip.putNextEntry(entry);
          zip.write(item.getValue());
          zip.closeEntry();
        }
      }
      return jar;
    } finally {
      try (Stream<Path> stream = Files.walk(classes)) {
        for (Path path : stream.sorted((a, b) -> b.compareTo(a)).toList()) Files.delete(path);
      }
    }
  }

  static void add(Map<String, byte[]> entries, Path base) throws IOException {
    for (Path file : files(base, "")) {
      String name = base.relativize(file).toString().replace('\\', '/');
      if (name.startsWith("worldline/b173/")) throw new IllegalStateException("adapter class leaked: " + name);
      entries.put(name, Files.readAllBytes(file));
    }
  }

  static List<Path> files(Path base, String suffix) throws IOException {
    try (Stream<Path> stream = Files.walk(base)) {
      return stream.filter(path -> Files.isRegularFile(path) && path.toString().endsWith(suffix)).sorted().toList();
    }
  }

  static Path require(Path path) {
    if (!Files.exists(path)) throw new IllegalStateException("missing " + path + "; run java tools/harness/Gate.java");
    return path;
  }

  static String sha256(Path path) throws Exception {
    // The shared helper, as the other probe builders use it.
    Path helper = Path.of("").toAbsolutePath().resolve("oracles/harness/HexDigest.java");
    Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
        "-Xmx256m", helper.toString(), "--sha256-file", path.toString()).redirectErrorStream(true).start();
    String out = new String(process.getInputStream().readAllBytes()).trim();
    if (process.waitFor() != 0) throw new IllegalStateException("HexDigest failed: " + out);
    return out;
  }
}
