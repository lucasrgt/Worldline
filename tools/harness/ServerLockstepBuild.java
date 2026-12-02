import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Compiles the server lockstep twins into a stamped class tree that later runs reuse. */
final class ServerLockstepBuild {
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private final Path root;
  private final Path out;
  private final ServerLockstepGame game;

  ServerLockstepBuild(Path root, Path out, ServerLockstepGame game) {
    this.root = root;
    this.out = out;
    this.game = game;
  }

  Path build() throws Exception {
    Path classes = out.resolve("classes");
    Path lockstep = root.resolve("tools/harness/lockstep");
    Path mapped = game.mappedBin(root);
    require(Files.isRegularFile(mapped.resolve("net/minecraft/src/World.class")),
        "mapped server classes are missing for " + game.id + ": " + mapped);
    Path official = game.officialJar(root);
    CompileStamp stamp = new CompileStamp(classes, game.buildInputs(root));
    if (stamp.current() && Files.isRegularFile(classes.resolve("lockstep-agent.jar")))
      return classes; // generated twins (classes/intermediary-<key>) are published once by ServerLockstepKnot
    stamp.invalidate();
    if (Files.exists(classes))
      SafeTreeDelete.delete(classes);
    List<Path> common = sources(lockstep.resolve("common"));
    common.add(root.resolve("tools/harness/HexDigest.java"));
    common.add(root.resolve("tools/harness/wire/sync/NetworkWriterSchedule.java")); // the wire's writer schedule
    javac(classes.resolve("launcher"), null, sources(lockstep.resolve("launcher")), false);
    List<Path> agent = sources(lockstep.resolve("agent"));
    agent.add(root.resolve("tools/harness/HexDigest.java"));
    javac(classes.resolve("agent"), null, agent, true);
    ServerLockstepAgent.jar(classes);
    javac(classes.resolve("generator"), null, sources(lockstep.resolve("generator")), false);
    List<Path> mappedSources = new ArrayList<>(common);
    mappedSources.addAll(sources(lockstep.resolve(game.mappedSources)));
    javac(classes.resolve("mapped"), mapped, mappedSources, false);
    List<Path> officialSources = new ArrayList<>(common);
    officialSources.addAll(sources(lockstep.resolve(game.officialSources)));
    javac(classes.resolve("official"), official, officialSources, false);
    extractResources(official, classes.resolve("resources"));
    stamp.write();
    return classes;
  }

  private void javac(Path output, Path classpath, List<Path> sources, boolean internalAsm) throws Exception {
    Files.createDirectories(output);
    List<String> command = new ArrayList<>(List.of(java("javac"), "-J-Xmx1g", "-encoding", "UTF-8", "-Xlint:all",
        "-Werror", "-d", output.toString()));
    if (internalAsm)
      command.addAll(List.of("--add-exports", ASM + "=ALL-UNNAMED", "--add-exports", ASM + ".tree=ALL-UNNAMED"));
    else if (classpath == null)
      command.addAll(List.of("--release", "21"));
    else
      command.addAll(List.of("--release", "21", "-cp", classpath.toString()));
    sources.forEach(source -> command.add(source.toString()));
    ProcessCapture.require(root, command, 180);
  }

  /** Copies the official JAR's non-class resources (lang, achievements) for the mapped twin. */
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
    try (Stream<Path> files = Files.list(directory)) {
      return new ArrayList<>(files.filter(path -> path.toString().endsWith(".java")).sorted().toList());
    }
  }

  private static String java(String tool) {
    return Path.of(System.getProperty("java.home")).resolve("bin").resolve(tool).toString();
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
