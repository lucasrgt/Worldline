import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Builds the twins' class trees under {@code .worldline/clientstep/classes}: the LWJGL stand-ins
 * ({@code headless}), the launcher, the driver compiled against the mapped client ({@code mapped}),
 * its remapped official copy ({@code official}) and the JAR's non-class resources.
 */
final class ClientstepBuild {
  private final ClientstepWorkspace w;

  ClientstepBuild(ClientstepWorkspace workspace) {
    w = workspace;
  }

  Path build() throws Exception {
    Path classes = w.out.resolve("classes");
    if (Files.exists(classes))
      w.delete(classes);
    Path home = w.root.resolve(ClientstepWorkspace.HOME);
    String asm = ClientstepWorkspace.ASM;
    javac(classes.resolve("headless"), null, sources(home.resolve("headless")), List.of("--release", "8"));
    List<Path> launcher = sources(home.resolve("launcher"));
    launcher.add(w.root.resolve("tools/harness/SafeTreeDelete.java"));
    javac(classes.resolve("launcher"), null, launcher, List.of("--add-exports", asm + "=ALL-UNNAMED",
        "--add-exports", asm + ".tree=ALL-UNNAMED", "--add-exports", asm + ".commons=ALL-UNNAMED"));
    javac(classes.resolve("mapped"), w.workspace.resolve("minecraft/bin") + File.pathSeparator
        + classes.resolve("headless"), sources(home.resolve("driver")), List.of("--release", "21"));
    w.run(List.of(ClientstepWorkspace.java("java"), "-Xmx1g", "--add-exports", asm + "=ALL-UNNAMED",
        "--add-exports", asm + ".commons=ALL-UNNAMED", "-cp", classes.resolve("launcher").toString(),
        "ClientstepRemap", w.workspace.resolve("conf/mappings.tiny").toString(),
        w.workspace.resolve("minecraft/bin").toString(), classes.resolve("mapped").toString(),
        classes.resolve("official").toString()), 120);
    extractResources(w.workspace.resolve("jars/minecraft.jar"), classes.resolve("resources"));
    return classes;
  }

  Path buildAgent(Path classes) throws Exception {
    Path jar = classes.resolve("clientstep-agent.jar");
    if (Files.isRegularFile(jar))
      return jar;
    Path home = w.root.resolve(ClientstepWorkspace.HOME);
    String asm = ClientstepWorkspace.ASM;
    Path outDir = classes.resolve("agent");
    List<Path> files = sources(home.resolve("agent"));
    files.add(w.root.resolve("tools/harness/HexDigest.java"));
    List<String> opts = new ArrayList<String>();
    opts.add("--add-exports");
    opts.add(asm + "=ALL-UNNAMED");
    opts.add("--add-exports");
    opts.add(asm + ".tree=ALL-UNNAMED");
    javac(outDir, null, files, opts);
    Manifest manifest = new Manifest();
    manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
    manifest.getMainAttributes().putValue("Premain-Class", "ClientstepAgent");
    JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), manifest);
    try {
      for (Path path : SafeTreeDelete.paths(outDir)) {
        if (Files.isRegularFile(path)) {
          String rel = outDir.relativize(path).toString().replace('\\', '/');
          out.putNextEntry(new JarEntry(rel));
          out.write(Files.readAllBytes(path));
          out.closeEntry();
        }
      }
    } finally {
      out.close();
    }
    return jar;
  }

  private void javac(Path output, String classpath, List<Path> sources, List<String> options) throws Exception {
    Files.createDirectories(output);
    List<String> command = new ArrayList<>(List.of(ClientstepWorkspace.java("javac"), "-J-Xmx1g", "-encoding",
        "UTF-8", "-Xlint:all,-options,-serial", "-Werror", "-d", output.toString()));
    command.addAll(options);
    if (classpath != null)
      command.addAll(List.of("-cp", classpath));
    sources.forEach(source -> command.add(source.toString()));
    w.run(command, 180);
  }

  /** The official JAR's non-class resources (lang, font, achievements) for the mapped twin. */
  private static void extractResources(Path jar, Path output) throws IOException {
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        String name = entry.getName();
        if (entry.isDirectory() || name.endsWith(".class") || name.startsWith("META-INF/") || name.contains(".."))
          continue;
        Path target = output.resolve(name);
        Files.createDirectories(target.getParent());
        Files.write(target, zip.readAllBytes());
      }
    }
  }

  private static List<Path> sources(Path directory) throws IOException {
    List<Path> sources = new ArrayList<>();
    for (Path path : SafeTreeDelete.paths(directory))
      if (path.toString().endsWith(".java"))
        sources.add(path);
    sources.sort(null);
    return sources;
  }
}
