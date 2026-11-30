import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Builds the twins' class trees under {@code .worldline/clientstep/[<game>/]classes}: LWJGL
 * stand-ins ({@code headless}), launcher, driver compiled against the mapped client
 * ({@code mapped}), its remapped official copy ({@code official}), and JAR non-class resources.
 */
final class ClientstepBuild {
  private static final String[] SHARED_DRIVER = {
      "ClientstepClock.java", "ClientstepReflect.java", "ClientstepScript.java"};
  private final ClientstepWorkspace w;

  ClientstepBuild(ClientstepWorkspace workspace) {
    w = workspace;
  }

  Path build() throws Exception {
    Path classes = w.out.resolve("classes");
    if (Files.exists(classes)) {
      w.delete(classes);
    }
    Path home = w.root.resolve(ClientstepWorkspace.HOME);
    String asm = ClientstepWorkspace.ASM;
    javac(classes.resolve("headless"), null, sources(home.resolve("headless")),
        Arrays.asList("--release", "8"), false);
    List<Path> launcher = sources(home.resolve("launcher"));
    launcher.add(w.root.resolve("tools/harness/SafeTreeDelete.java"));
    javac(classes.resolve("launcher"), null, launcher, Arrays.asList(
        "--add-exports", asm + "=ALL-UNNAMED",
        "--add-exports", asm + ".tree=ALL-UNNAMED",
        "--add-exports", asm + ".commons=ALL-UNNAMED"), false);
    List<Path> driverSources = sources(w.game.driver(w.root));
    if (w.game.is125()) {
      Path b173Driver = home.resolve("driver");
      for (String shared : SHARED_DRIVER) {
        driverSources.add(b173Driver.resolve(shared));
      }
      Collections.sort(driverSources);
    }
    String driverCp = w.workspace.resolve("minecraft/bin") + File.pathSeparator
        + classes.resolve("headless");
    javac(classes.resolve("mapped"), driverCp, driverSources,
        Arrays.asList("--release", "21"), w.game.is125());
    w.run(Arrays.asList(
        ClientstepWorkspace.java("java"), "-Xmx1g",
        "--add-exports", asm + "=ALL-UNNAMED",
        "--add-exports", asm + ".commons=ALL-UNNAMED",
        "-cp", classes.resolve("launcher").toString(),
        "ClientstepRemap",
        w.workspace.resolve("conf/mappings.tiny").toString(),
        w.workspace.resolve("minecraft/bin").toString(),
        classes.resolve("mapped").toString(),
        classes.resolve("official").toString()), 120);
    extractResources(w.officialJar(), classes.resolve("resources"));
    if (w.game.is125()) {
      extractArgo(w.workspace.resolve("minecraft/jars/deobfuscated.jar"),
          classes.resolve("resources"));
    }
    return classes;
  }

  private void javac(Path output, String classpath, List<Path> sources, List<String> options,
      boolean allowRawtypes) throws Exception {
    Files.createDirectories(output);
    String lint = allowRawtypes ? "-Xlint:all,-options,-serial,-rawtypes"
        : "-Xlint:all,-options,-serial";
    List<String> command = new ArrayList<String>(Arrays.asList(
        ClientstepWorkspace.java("javac"), "-J-Xmx1g", "-encoding", "UTF-8",
        lint, "-Werror", "-d", output.toString()));
    command.addAll(options);
    if (classpath != null) {
      command.add("-cp");
      command.add(classpath);
    }
    for (Path source : sources) {
      command.add(source.toString());
    }
    w.run(command, 180);
  }

  /** The official JAR's non-class resources (lang, font, achievements) for the mapped twin. */
  private static void extractResources(Path jar, Path output) throws IOException {
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        String name = entry.getName();
        if (entry.isDirectory() || name.endsWith(".class") || name.startsWith("META-INF/")
            || name.contains("..")) {
          continue;
        }
        Path target = output.resolve(name);
        Files.createDirectories(target.getParent());
        Files.write(target, ClientstepWorkspace.readAll(zip));
      }
    }
  }

  /** Bundled argo/* JSON library classes skipped by RetroMCP's decompile ignore list in 1.2.5. */
  private static void extractArgo(Path deobfJar, Path output) throws IOException {
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(deobfJar))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        String name = entry.getName();
        if (entry.isDirectory() || !name.startsWith("argo/") || !name.endsWith(".class")
            || name.contains("..")) {
          continue;
        }
        Path target = output.resolve(name);
        Files.createDirectories(target.getParent());
        Files.write(target, ClientstepWorkspace.readAll(zip));
      }
    }
  }

  private static List<Path> sources(Path directory) throws IOException {
    List<Path> found = new ArrayList<Path>();
    for (Path path : SafeTreeDelete.paths(directory)) {
      if (path.toString().endsWith(".java")) {
        found.add(path);
      }
    }
    Collections.sort(found);
    return found;
  }
}
