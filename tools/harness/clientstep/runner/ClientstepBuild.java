import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Builds the twins' class trees under {@code .worldline/clientstep/classes}: the LWJGL stand-ins
 * ({@code headless}), the launcher, the driver compiled against the mapped client ({@code mapped}),
 * its remapped official copy ({@code official}) and the JAR's non-class resources. Connect mode adds
 * the wire oracle's barrier ({@code wire-sync}), its class loader ({@code wire-launcher}), its
 * headless boundaries and 2-client peer ({@code wire-headless}, {@code wire-client}) and the
 * dedicated-server main ({@code server}, with the wire server's WireRandom).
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
    wire(classes, home);
    return classes;
  }

  /** The wire oracle pieces connect mode runs: compiled from tools/harness/wire as WireOracle does. */
  private void wire(Path classes, Path home) throws Exception {
    Path wire = w.root.resolve("tools/harness/wire");
    String sep = File.pathSeparator, asm = ClientstepWorkspace.ASM;
    List<Path> sync = sources(wire.resolve("sync"));
    sync.add(w.root.resolve("tools/harness/BoundedSleep.java"));
    javac(classes.resolve("wire-sync"), null, sync, List.of("--release", "21"));
    javac(classes.resolve("wire-launcher"), classes.resolve("wire-sync").toString(),
        sources(wire.resolve("launcher")),
        List.of("--add-exports", asm + "=ALL-UNNAMED", "--add-exports", asm + ".tree=ALL-UNNAMED"));
    Path stubs = w.root.resolve("adapters/b173-client/headless-src/org/lwjgl");
    List<Path> headless = sources(stubs.resolve("input"));
    headless.addAll(sources(stubs.resolve("opengl")));
    headless.addAll(sources(wire.resolve("headless")));
    javac(classes.resolve("wire-headless"), null, headless, List.of("--release", "21"));
    javac(classes.resolve("wire-client"), classes.resolve("wire-sync") + sep + classes.resolve("wire-headless") + sep
        + w.workspace.resolve("jars/minecraft.jar"), sources(wire.resolve("client")), List.of("--release", "21"));
    List<Path> server = sources(wire.resolve("server"));
    server.addAll(sources(home.resolve("server")));
    javac(classes.resolve("server"), classes.resolve("wire-sync") + sep + w.serverJar(), server,
        List.of("--release", "21"));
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
