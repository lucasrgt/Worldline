import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Compiles launcher, mapped, and official twin classes and verifies the official server JAR. */
final class TerrainBuilder {
  static final String ASM = "java.base/jdk.internal.org.objectweb.asm";

  private TerrainBuilder() {
  }

  static JarInfo verifyOfficialJar(Path root, TerrainGameVersion game) throws Exception {
    Properties desc = new Properties();
    try (InputStream in = Files.newInputStream(root.resolve(game.officialPropRel))) {
      desc.load(in);
    }
    Path jar = root.resolve(desc.getProperty("local.path"));
    TerrainProcess.require(Files.isRegularFile(jar), "official server JAR missing: " + jar);
    String sha = HexDigest.sha256Hex(Files.readAllBytes(jar));
    String expected = desc.getProperty("expected.sha256");
    TerrainProcess.require(sha.equals(expected),
        "official server JAR sha256 mismatch: expected " + expected + ", got " + sha);
    return new JarInfo(jar, sha);
  }

  static Path buildTwins(Path root, Path out, TerrainGameVersion game, Path officialJar)
      throws Exception {
    Path classes = out.resolve("classes");
    Path terrain = root.resolve("tools/harness/terrain");
    Path mappedBin = game.mappedBin(root);
    TerrainProcess.require(Files.isRegularFile(mappedBin.resolve("net/minecraft/src/World.class")),
        "mapped server classes missing under " + root.relativize(mappedBin));
    List<Path> inputs = new ArrayList<Path>(Arrays.asList(terrain.resolve("runner/TerrainBuilder.java"),
        root.resolve("tools/harness/HexDigest.java"), mappedBin, officialJar));
    for (String part : Arrays.asList("launcher", "common", game.mappedSrcDir, game.officialSrcDir))
      inputs.add(terrain.resolve(part));
    CompileStamp stamp = new CompileStamp(classes.resolve("twins"), inputs);
    if (stamp.current())
      return classes;
    stamp.invalidate();
    for (String sub : Arrays.asList("launcher", "mapped", "official", "resources"))
      TerrainProcess.deleteTree(classes.resolve(sub));
    javac(root, classes.resolve("launcher"), null,
        TerrainProcess.javaSources(terrain.resolve("launcher")), true);
    List<Path> common = TerrainProcess.javaSources(terrain.resolve("common"));
    common.add(root.resolve("tools/harness/HexDigest.java"));
    List<Path> mappedSrc = new ArrayList<Path>(common);
    mappedSrc.addAll(TerrainProcess.javaSources(terrain.resolve(game.mappedSrcDir)));
    javac(root, classes.resolve("mapped"), mappedBin, mappedSrc, false);
    List<Path> officialSrc = new ArrayList<Path>(common);
    officialSrc.addAll(TerrainProcess.javaSources(terrain.resolve(game.officialSrcDir)));
    javac(root, classes.resolve("official"), officialJar, officialSrc, false);
    extractResources(officialJar, classes.resolve("resources"));
    stamp.write();
    return classes;
  }

  private static void javac(Path root, Path output, Path classpath, List<Path> sources,
      boolean asm) throws Exception {
    Files.createDirectories(output);
    List<String> cmd = new ArrayList<String>(Arrays.asList(
        TerrainProcess.javaTool("javac"), "-J-Xmx1g", "-encoding", "UTF-8",
        "-Xlint:all,-options", "-Werror", "-d", output.toString()));
    if (asm) {
      cmd.addAll(Arrays.asList("--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED"));
    } else {
      cmd.addAll(Arrays.asList("--release", "8", "-cp", classpath.toString()));
    }
    for (Path s : sources)
      cmd.add(s.toString());
    TerrainProcess.runCapture(root, cmd, 180);
  }

  private static void extractResources(Path jar, Path output) throws IOException {
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        String name = entry.getName();
        if (entry.isDirectory() || name.endsWith(".class")
            || name.startsWith("META-INF/") || name.contains(".."))
          continue;
        Path target = output.resolve(name);
        Files.createDirectories(target.getParent());
        Files.write(target, TerrainProcess.readAll(zip));
      }
    }
  }

  static Path[] prepareNonModular(Path root, Path classes, TerrainGameVersion game, Path officialJar)
      throws Exception {
    Path mappedR8 = TwinJava.compileMappedRelease8(root, game.id, classes.resolve("mapped-r8"), false);
    Path preMapped = TwinJava.runPreRewrite(root, classes.resolve("launcher"), List.of(),
        "TerrainRewriter", "all", mappedR8, classes.resolve("prerewritten-mapped"),
        nonNull(game.comparableSpec("mapped")), nonNull(game.noopSpec("mapped")));
    Path preOfficial = TwinJava.runPreRewrite(root, classes.resolve("launcher"), List.of(),
        "TerrainRewriter", "all", officialJar, classes.resolve("prerewritten-official.jar"),
        nonNull(game.comparableSpec("official")), nonNull(game.noopSpec("official")));
    return new Path[] {preMapped, preOfficial};
  }

  private static String nonNull(String s) {
    return s == null ? "" : s;
  }

  static final class JarInfo {
    final Path path;
    final String sha256;

    JarInfo(Path path, String sha256) {
      this.path = path;
      this.sha256 = sha256;
    }
  }
}
