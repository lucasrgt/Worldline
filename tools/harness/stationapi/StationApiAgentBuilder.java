import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/**
 * Compiles the shared Mesa EGL native shim, windowless LWJGL bridge, bootstrap hooks JAR, and
 * StationAPI headless/inline-reload Java agent under .worldline/stationapi-headless/.
 */
public final class StationApiAgentBuilder {
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";

  public record Artifacts(Path nativeLib, Path bootstrapJar, Path agentJar, Path glClassesDir) {}

  private StationApiAgentBuilder() {
  }

  public static void main(String[] args) throws Exception {
    Path root = args.length > 0 ? Path.of(args[0]) : Path.of("");
    Artifacts built = build(root.toAbsolutePath().normalize());
    System.out.println("nativeLib=" + built.nativeLib());
    System.out.println("bootstrapJar=" + built.bootstrapJar());
    System.out.println("agentJar=" + built.agentJar());
    System.out.println("glClassesDir=" + built.glClassesDir());
  }

  public static Artifacts build(Path root) throws Exception {
    Path out = root.resolve(".worldline/stationapi-headless");
    Path nativeLib = out.resolve("native/libworldline_render_gl.so");
    Path bootClasses = out.resolve("bootstrap-classes");
    Path agentClasses = out.resolve("agent-classes");
    Path glClasses = out.resolve("gl-classes");
    Path bootstrapJar = out.resolve("stationapi-bootstrap.jar");
    Path agentJar = out.resolve("stationapi-agent.jar");
    Files.createDirectories(nativeLib.getParent());
    buildNative(root, nativeLib);
    recreate(bootClasses);
    recreate(agentClasses);
    recreate(glClasses);
    List<Path> bootSources = new ArrayList<>();
    collectJava(root.resolve("tools/harness/render/bridge"), bootSources);
    collectJava(root.resolve("tools/harness/stationapi/hooks"), bootSources);
    javac(root, bootClasses, null, bootSources, false);
    writeJar(bootClasses, bootstrapJar, null);
    List<Path> glSources = new ArrayList<>();
    collectJava(root.resolve("tools/harness/render/gl"), glSources);
    javac(root, glClasses, bootClasses.toString(), glSources, false);
    List<Path> agentSources = new ArrayList<>();
    collectJava(root.resolve("tools/harness/stationapi/agent"), agentSources);
    javac(root, agentClasses, null, agentSources, true);
    writeJar(agentClasses, agentJar, "worldline.stationapi.agent.StationApiHeadlessAgent");
    return new Artifacts(nativeLib, bootstrapJar, agentJar, glClasses);
  }

  private static void buildNative(Path root, Path target) throws Exception {
    Path source = root.resolve("tools/harness/render/native/worldline_render_gl.c");
    Path javaHome = Path.of(System.getProperty("java.home"));
    List<String> cmd = List.of(
        "gcc", "-shared", "-fPIC", "-O2", "-Wall", "-Wextra", "-Werror",
        "-I" + javaHome.resolve("include"),
        "-I" + javaHome.resolve("include/linux"),
        source.toString(), "-o", target.toString(), "-lEGL", "-lOpenGL");
    run(root, cmd, "gcc worldline_render_gl.c");
  }

  private static void javac(Path root, Path output, String cp, List<Path> sources,
      boolean internalAsm) throws Exception {
    List<String> cmd = new ArrayList<>(List.of(
        javaTool("javac"), "-encoding", "UTF-8", "-Xlint:all", "-Werror", "-d", output.toString()));
    if (internalAsm) {
      cmd.addAll(List.of("--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED"));
    } else {
      cmd.addAll(List.of("--release", "21"));
    }
    if (cp != null && !cp.isEmpty()) {
      cmd.addAll(List.of("-cp", cp));
    }
    sources.sort(Comparator.naturalOrder());
    for (Path source : sources) {
      cmd.add(source.toString());
    }
    run(root, cmd, "javac " + output.getFileName());
  }

  private static void writeJar(Path classesDir, Path jarPath, String premainClass)
      throws IOException {
    Manifest manifest = new Manifest();
    manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
    if (premainClass != null) {
      manifest.getMainAttributes().putValue("Premain-Class", premainClass);
    }
    List<Path> classFiles = new ArrayList<>();
    collectFiles(classesDir, ".class", classFiles);
    classFiles.sort(Comparator.naturalOrder());
    try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(jarPath), manifest)) {
      for (Path file : classFiles) {
        String entryName = classesDir.relativize(file).toString().replace('\\', '/');
        jar.putNextEntry(new JarEntry(entryName));
        jar.write(Files.readAllBytes(file));
        jar.closeEntry();
      }
    }
  }

  private static void collectJava(Path dir, List<Path> out) throws IOException {
    collectFiles(dir, ".java", out);
  }

  private static void collectFiles(Path dir, String suffix, List<Path> out) throws IOException {
    try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
      for (Path entry : stream) {
        if (Files.isDirectory(entry)) {
          collectFiles(entry, suffix, out);
        } else if (entry.getFileName().toString().endsWith(suffix)) {
          out.add(entry);
        }
      }
    }
  }

  private static void recreate(Path dir) throws IOException {
    deleteTree(dir);
    Files.createDirectories(dir);
  }

  private static void deleteTree(Path dir) throws IOException {
    if (!Files.exists(dir)) {
      return;
    }
    if (Files.isDirectory(dir)) {
      try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
        for (Path entry : stream) {
          deleteTree(entry);
        }
      }
    }
    Files.deleteIfExists(dir);
  }

  private static void run(Path root, List<String> cmd, String label) throws Exception {
    Process process = new ProcessBuilder(cmd).directory(root.toFile())
        .redirectErrorStream(true).start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    if (!process.waitFor(180, TimeUnit.SECONDS)) {
      process.destroyForcibly();
      throw new IllegalStateException(label + " timed out\n" + output);
    }
    if (process.exitValue() != 0) {
      throw new IllegalStateException(label + " failed (" + process.exitValue() + ")\n" + output);
    }
  }

  private static String javaTool(String name) {
    return Path.of(System.getProperty("java.home"), "bin", name).toString();
  }
}
