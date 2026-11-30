import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Compiles launcher, mapped, and official twin classes and verifies the official server JAR. */
final class TerrainBuilder {
  static final String ASM = "java.base/jdk.internal.org.objectweb.asm";

  private TerrainBuilder() {
  }

  static JarInfo verifyOfficialJar(Path root) throws Exception {
    Properties desc = new Properties();
    try (InputStream in = Files.newInputStream(
        root.resolve("artifacts/minecraft-b1.7.3-server.properties"))) {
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

  static Path buildTwins(Path root, Path out, Path officialJar) throws Exception {
    Path classes = out.resolve("classes");
    Path terrain = root.resolve("tools/harness/terrain");
    Path mappedBin = root.resolve("local/workspaces/b1.7.3/minecraft_server/bin");
    TerrainProcess.require(Files.isRegularFile(mappedBin.resolve("net/minecraft/src/World.class")),
        "mapped server classes missing under " + root.relativize(mappedBin));
    for (String sub : List.of("launcher", "mapped", "official", "resources"))
      TerrainProcess.deleteTree(classes.resolve(sub));
    javac(root, classes.resolve("launcher"), null,
        TerrainProcess.javaSources(terrain.resolve("launcher")), true);
    List<Path> common = TerrainProcess.javaSources(terrain.resolve("common"));
    common.add(root.resolve("tools/harness/HexDigest.java"));
    List<Path> mappedSrc = new ArrayList<>(common);
    mappedSrc.addAll(TerrainProcess.javaSources(terrain.resolve("mapped")));
    javac(root, classes.resolve("mapped"), mappedBin, mappedSrc, false);
    List<Path> officialSrc = new ArrayList<>(common);
    officialSrc.addAll(TerrainProcess.javaSources(terrain.resolve("official")));
    javac(root, classes.resolve("official"), officialJar, officialSrc, false);
    extractResources(officialJar, classes.resolve("resources"));
    return classes;
  }

  private static void javac(Path root, Path output, Path classpath, List<Path> sources,
      boolean asm) throws Exception {
    Files.createDirectories(output);
    List<String> cmd = new ArrayList<>(List.of(TerrainProcess.javaTool("javac"), "-J-Xmx1g",
        "-encoding", "UTF-8", "-Xlint:all", "-Werror", "-d", output.toString()));
    if (asm)
      cmd.addAll(List.of("--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED"));
    else
      cmd.addAll(List.of("--release", "21", "-cp", classpath.toString()));
    sources.forEach(s -> cmd.add(s.toString()));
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
        Files.write(target, zip.readAllBytes());
      }
    }
  }

  record JarInfo(Path path, String sha256) {
  }
}
