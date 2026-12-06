import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Compiles the native EGL/GL shim, offscreen LWJGL bridge, launcher, and both client twins. */
final class RenderBuilder {
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";

  record BuildOutput(
      Path nativeLib,
      Path bridgeDir,
      Path launcherDir,
      Path rewriterDir,
      Path glDir,
      Path mappedDir,
      Path officialDir,
      Path resourcesDir,
      Path mappedBin,
      Path officialJar,
      String officialJarSha,
      List<Path> soundJars,
      TwinJava twin) {}

  private final Path root;
  private final Path renderDir;
  private final Path outDir;

  RenderBuilder(Path root, Path outDir) {
    this.root = root;
    this.renderDir = root.resolve("oracles/rendering");
    this.outDir = outDir;
  }

  BuildOutput build() throws Exception {
    Path mappedBin = root.resolve("local/workspaces/b1.7.3/minecraft/bin");
    require(Files.isRegularFile(mappedBin.resolve("net/minecraft/client/Minecraft.class")),
        "mapped client classes missing under " + mappedBin);
    ClientJarInfo jarInfo = verifyOfficialClientJar();
    List<Path> soundJars = findSoundJars();
    Path classes = outDir.resolve("classes");
    Path bridge = classes.resolve("bridge");
    Path launcher = classes.resolve("launcher");
    Path rewriter = classes.resolve("rewriter");
    Path gl = classes.resolve("gl");
    Path mapped = classes.resolve("mapped");
    Path official = classes.resolve("official");
    Path resources = classes.resolve("resources");
    Path tiny = root.resolve("local/workspaces/b1.7.3/conf/mappings.tiny");
    List<Path> inputs = new ArrayList<>(List.of(renderDir.resolve("runner/RenderBuilder.java"),
        renderDir.resolve("native"), root.resolve("oracles/harness/HexDigest.java"), mappedBin, jarInfo.jar(), tiny));
    for (String part : List.of("bridge", "launcher", "gl", "common", "mapped", "official"))
      inputs.add(renderDir.resolve(part));
    inputs.addAll(soundJars);
    Path nativeLib = outDir.resolve("native/libworldline_render_gl.so");
    CompileStamp stamp = new CompileStamp(classes.resolve("twins"), inputs);
    boolean fresh = stamp.current() && Files.isRegularFile(nativeLib)
        && Files.isDirectory(rewriter);
    if (!fresh) {
      stamp.invalidate();
      buildNativeShim(nativeLib);
      cleanDir(bridge);
      cleanDir(launcher);
      cleanDir(rewriter);
      cleanDir(gl);
      cleanDir(mapped);
      cleanDir(official);
      javac(bridge, null, javaSources(renderDir.resolve("bridge")), false);
      List<Path> launcherSrc = new ArrayList<>();
      List<Path> rewriterSrc = new ArrayList<>();
      for (Path p : javaSources(renderDir.resolve("launcher"))) {
        String file = p.getFileName().toString();
        if ("RenderRewriter.java".equals(file) || file.startsWith("RenderAblation")) {
          rewriterSrc.add(p);
        } else {
          launcherSrc.add(p);
        }
      }
      javac(launcher, bridge.toString(), launcherSrc, false);
      javac(rewriter, null, rewriterSrc, true);
      javac(gl, bridge.toString(), javaSources(renderDir.resolve("gl")), false);
      List<Path> common = javaSources(renderDir.resolve("common"));
      common.add(root.resolve("oracles/harness/HexDigest.java"));
      List<Path> mappedSrc = new ArrayList<>(common);
      mappedSrc.addAll(javaSources(renderDir.resolve("mapped")));
      javac(mapped, joinCp(bridge, gl, mappedBin, soundJars), mappedSrc, false);
      List<Path> officialSrc = new ArrayList<>(common);
      officialSrc.addAll(javaSources(renderDir.resolve("official")));
      javac(official, joinCp(bridge, gl, jarInfo.jar(), soundJars), officialSrc, false);
      // RenderNames resolves RetroMCP names in the official twin through this copy.
      Files.copy(tiny, official.resolve("worldline-names.tiny"), StandardCopyOption.REPLACE_EXISTING);
    }
    if (!Files.isRegularFile(resources.resolve("terrain.png"))) {
      cleanDir(resources);
      extractResources(jarInfo.jar(), resources);
    }
    if (!fresh)
      stamp.write();
    TwinJava twin = TwinJava.resolve();
    Path runMappedBin = mappedBin;
    Path runOfficialJar = jarInfo.jar();
    if (!twin.isModular()) {
      Path mappedR8 = TwinJava.compileMappedRelease8(root, "b1.7.3", classes.resolve("mapped-r8"), true);
      runMappedBin = TwinJava.runPreRewrite(root, rewriter, List.of(), "RenderRewriter", "client",
          mappedR8, classes.resolve("prerewritten-mapped"));
      runOfficialJar = TwinJava.runPreRewrite(root, rewriter, List.of(), "RenderRewriter", "client",
          jarInfo.jar(), classes.resolve("prerewritten-official.jar"));
    }
    return new BuildOutput(nativeLib, bridge, launcher, rewriter, gl, mapped, official, resources,
        runMappedBin, runOfficialJar, jarInfo.sha256(), soundJars, twin);
  }

  private void buildNativeShim(Path target) throws Exception {
    Path source = renderDir.resolve("native/worldline_render_gl.c");
    Files.createDirectories(target.getParent());
    Path javaHome = Path.of(System.getProperty("java.home"));
    List<String> cmd = List.of(
        "gcc", "-shared", "-fPIC", "-O2", "-Wall", "-Wextra", "-Werror",
        "-I" + javaHome.resolve("include"),
        "-I" + javaHome.resolve("include/linux"),
        source.toString(), "-o", target.toString(), "-lEGL", "-lOpenGL");
    RenderProcess.runChecked(root, cmd, false, 120, "gcc native shim");
  }

  private void javac(Path output, String classpath, List<Path> sources, boolean internalAsm)
      throws Exception {
    Files.createDirectories(output);
    List<String> cmd = new ArrayList<>(List.of(
        RenderProcess.javaTool("javac"), "-encoding", "UTF-8",
        "-Xlint:all,-options", "-Werror", "-d", output.toString()));
    if (internalAsm) {
      cmd.addAll(List.of(
          "--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED"));
    } else {
      cmd.addAll(List.of("--release", "8"));
    }
    if (classpath != null && !classpath.isEmpty()) {
      cmd.addAll(List.of("-cp", classpath));
    }
    for (Path source : sources) {
      cmd.add(source.toString());
    }
    RenderProcess.runChecked(root, cmd, false, 180, "javac " + output.getFileName());
  }

  private record ClientJarInfo(Path jar, String sha256) {}

  private ClientJarInfo verifyOfficialClientJar() throws Exception {
    Properties props = new Properties();
    try (InputStream in = Files.newInputStream(
        root.resolve("games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties"))) {
      props.load(in);
    }
    Path jar = root.resolve(props.getProperty("local.path"));
    require(Files.isRegularFile(jar), "official client JAR missing: " + jar);
    String expected = props.getProperty("expected.sha256");
    String actual = HexDigest.sha256Hex(Files.readAllBytes(jar));
    require(actual.equals(expected),
        "official client JAR SHA-256 mismatch: expected " + expected + ", got " + actual);
    return new ClientJarInfo(jar, actual);
  }

  private List<Path> findSoundJars() throws IOException {
    Path libRoot = root.resolve("local/workspaces/b1.7.3/libraries/com/paulscode");
    require(Files.isDirectory(libRoot), "paulscode libraries missing under " + libRoot);
    List<Path> jars = new ArrayList<>();
    try (Stream<Path> walk = Files.walk(libRoot)) {
      walk.filter(Files::isRegularFile)
          .filter(p -> p.toString().endsWith(".jar") && !p.toString().endsWith("-sources.jar"))
          .sorted()
          .forEach(jars::add);
    }
    return jars;
  }

  private static String joinCp(Path a, Path b, Path c, List<Path> extra) {
    List<String> parts = new ArrayList<>();
    parts.add(a.toString());
    parts.add(b.toString());
    parts.add(c.toString());
    for (Path jar : extra) {
      parts.add(jar.toString());
    }
    return String.join(File.pathSeparator, parts);
  }

  private static List<Path> javaSources(Path dir) throws IOException {
    try (Stream<Path> walk = Files.walk(dir)) {
      return new ArrayList<>(
          walk.filter(Files::isRegularFile)
              .filter(p -> p.toString().endsWith(".java"))
              .sorted()
              .toList());
    }
  }

  private static void extractResources(Path jar, Path targetRoot) throws IOException {
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        String name = entry.getName();
        if (entry.isDirectory() || name.endsWith(".class")
            || name.startsWith("META-INF/") || name.contains("..")) {
          continue;
        }
        Path target = targetRoot.resolve(name);
        Files.createDirectories(target.getParent());
        Files.write(target, zip.readAllBytes());
      }
    }
  }

  static void cleanDir(Path dir) throws IOException {
    if (!Files.exists(dir)) {
      return;
    }
    try (Stream<Path> walk = Files.walk(dir)) {
      for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
        Files.deleteIfExists(path);
      }
    }
  }

  private static void require(boolean condition, String message) {
    if (!condition) {
      throw new IllegalStateException(message);
    }
  }
}
