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
 * Builds the twins' class trees under {@code .worldline/clientstep/[<game>/]classes}: the LWJGL stand-ins
 * ({@code headless}), the launcher, the driver compiled against the mapped client ({@code mapped}),
 * its remapped official copy ({@code official}) and the JAR's non-class resources. Connect mode adds
 * the wire oracle's barrier ({@code wire-sync}), its class loader ({@code wire-launcher}), its
 * headless boundaries and 2-client peer ({@code wire-headless}, {@code wire-client}) and the
 * dedicated-server main ({@code server}, with the wire server's WireRandom). The 1.2.5 driver
 * ({@code driver125}) shares the clock, reflection and script classes of the b1.7.3 driver, and its
 * mapped twin also gets the argo JSON classes RetroMCP leaves out of the 1.2.5 decompile.
 */
final class ClientstepBuild {
  private static final List<String> SHARED_DRIVER = List.of(
      "ClientstepAwt.java", "ClientstepAwtArea.java", "ClientstepClock.java",
      "ClientstepJava8Reflect.java", "ClientstepPeer.java", "ClientstepReflect.java",
      "ClientstepScript.java", "ClientstepSeamOps.java", "ClientstepWire.java");
  private final ClientstepWorkspace w;

  ClientstepBuild(ClientstepWorkspace workspace) {
    w = workspace;
  }

  Path build() throws Exception {
    Path classes = w.out.resolve("classes");
    Path home = w.root.resolve(ClientstepWorkspace.HOME);
    CompileStamp stamp = new CompileStamp(classes, inputs(home));
    if (stamp.current())
      return classes;
    stamp.invalidate();
    if (Files.exists(classes))
      w.delete(classes);
    String asm = ClientstepWorkspace.ASM;
    javac(classes.resolve("headless"), null, sources(home.resolve("headless")), List.of("--release", "8"));
    List<Path> launcher = sources(home.resolve("launcher"));
    launcher.add(w.root.resolve("oracles/harness/SafeTreeDelete.java"));
    javac(classes.resolve("launcher"), null, launcher, List.of("--add-exports", asm + "=ALL-UNNAMED",
        "--add-exports", asm + ".tree=ALL-UNNAMED", "--add-exports", asm + ".commons=ALL-UNNAMED"));
    List<Path> driver = sources(w.game.driver(w.root));
    if (!w.game.is125())
      driver.addAll(sources(w.root.resolve("oracles/harness/direct")));
    if (w.game.is125()) {
      SHARED_DRIVER.forEach(name -> driver.add(home.resolve("driver").resolve(name)));
      driver.sort(null);
    }
    javac(classes.resolve("mapped"), w.workspace.resolve("minecraft/bin") + File.pathSeparator
        + classes.resolve("headless"), driver, List.of("--release", "8"));
    w.run(List.of(ClientstepWorkspace.java("java"), "-Xmx1g", "--add-exports", asm + "=ALL-UNNAMED",
        "--add-exports", asm + ".commons=ALL-UNNAMED", "-cp", classes.resolve("launcher").toString(),
        "ClientstepRemap", w.workspace.resolve("conf/mappings.tiny").toString(),
        w.workspace.resolve("minecraft/bin").toString(), classes.resolve("mapped").toString(),
        classes.resolve("official").toString()), 120);
    Files.copy(w.workspace.resolve("conf/mappings.tiny"), classes.resolve("official/worldline-names.tiny"));
    extractResources(w.officialJar(), classes.resolve("resources"), false);
    if (w.game.is125())
      extractResources(w.workspace.resolve("minecraft/jars/deobfuscated.jar"), classes.resolve("resources"), true);
    wire(classes, home);
    stamp.write();
    return classes;
  }

  /** Everything build() reads: harness sources, the client workspace and the official JARs. */
  private List<Path> inputs(Path home) throws Exception {
    Path wire = w.root.resolve("oracles/wire");
    List<Path> inputs = new ArrayList<>(List.of(home.resolve("runner/ClientstepBuild.java"),
        home.resolve("headless"), home.resolve("launcher"), home.resolve("driver"), home.resolve("agent"),
        w.game.driver(w.root), w.root.resolve("oracles/harness/HexDigest.java"),
        w.root.resolve("oracles/harness/direct"),
        w.root.resolve("oracles/harness/SafeTreeDelete.java"),
        w.root.resolve("oracles/harness/BoundedSleep.java"),
        w.root.resolve("games/b1.7.3/adapters/client/headless-src/org/lwjgl"),
        w.workspace.resolve("minecraft/bin"),
        w.workspace.resolve("conf/mappings.tiny"), w.officialJar(), w.serverJar()));
    for (String part : List.of("sync", "launcher", "headless"))
      inputs.add(wire.resolve(part));
    if (w.game.is125()) {
      inputs.addAll(List.of(home.resolve("server125"), wire.resolve("client125"), wire.resolve("server125"),
          w.workspace.resolve("minecraft/jars/deobfuscated.jar")));
    } else {
      inputs.addAll(List.of(home.resolve("server"), wire.resolve("client"), wire.resolve("server"),
          w.workspace.resolve("jars/minecraft.jar")));
    }
    return inputs;
  }

  /** The wire oracle pieces connect mode runs: compiled from oracles/wire as WireOracle does. */
  private void wire(Path classes, Path home) throws Exception {
    Path wire = w.root.resolve("oracles/wire");
    String sep = File.pathSeparator, asm = ClientstepWorkspace.ASM;
    boolean mc125 = w.game.is125();
    List<Path> sync = sources(wire.resolve("sync"));
    sync.add(w.root.resolve("oracles/harness/BoundedSleep.java"));
    javac(classes.resolve("wire-sync"), null, sync, List.of("--release", "8"));
    javac(classes.resolve("wire-launcher"), classes.resolve("wire-sync").toString(),
        sources(wire.resolve("launcher")),
        List.of("--add-exports", asm + "=ALL-UNNAMED", "--add-exports", asm + ".tree=ALL-UNNAMED"));
    Path stubs = w.root.resolve("games/b1.7.3/adapters/client/headless-src/org/lwjgl");
    List<Path> headless = sources(stubs.resolve("input"));
    headless.addAll(sources(stubs.resolve("opengl")));
    headless.addAll(sources(wire.resolve("headless")));
    javac(classes.resolve("wire-headless"), null, headless, List.of("--release", "8"));
    Path clientJar = mc125 ? w.officialJar() : w.workspace.resolve("jars/minecraft.jar");
    javac(classes.resolve("wire-client"), classes.resolve("wire-sync") + sep + classes.resolve("wire-headless")
        + sep + clientJar, sources(wire.resolve(mc125 ? "client125" : "client")), List.of("--release", "8"));
    List<Path> server = sources(wire.resolve(mc125 ? "server125" : "server"));
    server.addAll(sources(home.resolve(mc125 ? "server125" : "server")));
    javac(classes.resolve("server"), classes.resolve("wire-sync") + sep + w.serverJar(), server,
        List.of("--release", "8"));
  }

  Path buildAgent(Path classes) throws Exception {
    Path jar = classes.resolve("clientstep-agent.jar");
    if (Files.isRegularFile(jar))
      return jar;
    Path home = w.root.resolve(ClientstepWorkspace.HOME);
    String asm = ClientstepWorkspace.ASM;
    Path outDir = classes.resolve("agent");
    List<Path> files = sources(home.resolve("agent"));
    files.add(w.root.resolve("oracles/harness/HexDigest.java"));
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

  /**
   * The official JAR's non-class resources (lang, font, achievements) for the mapped twin, or with
   * {@code argo} the argo/* JSON library classes RetroMCP's 1.2.5 decompile ignore list skips.
   */
  private static void extractResources(Path jar, Path output, boolean argo) throws IOException {
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        String name = entry.getName();
        if (entry.isDirectory() || name.startsWith("META-INF/") || name.contains("..")
            || (argo ? !name.startsWith("argo/") || !name.endsWith(".class") : name.endsWith(".class")))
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
