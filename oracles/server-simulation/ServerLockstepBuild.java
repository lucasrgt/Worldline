import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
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
  private static final String COMPLETE = ".complete";
  private final Path root;
  private final Path out;
  private final ServerLockstepGame game;

  ServerLockstepBuild(Path root, Path out, ServerLockstepGame game) {
    this.root = root;
    this.out = out;
    this.game = game;
  }

  /**
   * Returns classes-<key> for the current inputs. Each input set gets its own tree, staged privately and
   * published by an atomic rename under a file lock, so a harness edit never deletes classes that a
   * verify already running in this worktree still loads. Trees for other input sets are pruned after a day.
   */
  Path build() throws Exception {
    Path mapped = game.mappedBin(root);
    require(Files.isRegularFile(mapped.resolve("net/minecraft/src/World.class")),
        "mapped server classes are missing for " + game.id + ": " + mapped);
    Path official = game.officialJar(root);
    String key = new CompileStamp(out.resolve("classes"), game.buildInputs(root)).digest();
    Path classes = out.resolve("classes-" + key);
    if (Files.isRegularFile(classes.resolve(COMPLETE)))
      return classes;
    Files.createDirectories(out);
    try (FileChannel channel = FileChannel.open(out.resolve("classes.lock"), StandardOpenOption.CREATE,
        StandardOpenOption.WRITE)) {
      FileLock lock = channel.lock();
      try {
        if (!Files.isRegularFile(classes.resolve(COMPLETE))) {
          Path staging = out.resolve(classes.getFileName() + ".staging");
          for (Path stale : List.of(staging, classes))
            if (Files.exists(stale))
              SafeTreeDelete.delete(stale); // incomplete: no process can have started from it
          compile(staging, mapped, official);
          Files.writeString(staging.resolve(COMPLETE), key + "\n");
          Files.move(staging, classes, StandardCopyOption.ATOMIC_MOVE);
        }
        prune(classes);
      } finally {
        lock.release();
      }
    }
    return classes;
  }

  private void compile(Path classes, Path mapped, Path official) throws Exception {
    Path lockstep = root.resolve("oracles/server-simulation");
    List<Path> common = sources(lockstep.resolve("common"));
    common.add(root.resolve("oracles/harness/HexDigest.java"));
    common.addAll(sources(root.resolve("oracles/harness/direct")));
    common.add(root.resolve("oracles/wire/sync/NetworkWriterSchedule.java")); // the wire's writer schedule
    javac(classes.resolve("launcher"), null, sources(lockstep.resolve("launcher")), false);
    List<Path> agent = sources(lockstep.resolve("agent"));
    agent.add(root.resolve("oracles/harness/HexDigest.java"));
    javac(classes.resolve("agent"), null, agent, true);
    ServerLockstepAgent.jar(classes);
    javac(classes.resolve("generator"), null, sources(lockstep.resolve("generator")), false);
    List<Path> mappedSources = new ArrayList<>(common);
    mappedSources.addAll(sources(lockstep.resolve(game.mappedSources)));
    javac(classes.resolve("mapped"), mapped, mappedSources, false);
    List<Path> officialSources = new ArrayList<>(common);
    officialSources.addAll(sources(lockstep.resolve(game.officialSources)));
    javac(classes.resolve("official"), official, officialSources, false);
    if (Files.isDirectory(root.resolve("local/workspaces/" + game.id)))
      Files.copy(root.resolve("local/workspaces/" + game.id + "/conf/mappings.tiny"),
          classes.resolve("official/worldline-names.tiny"));
    extractResources(official, classes.resolve("resources"));
  }

  /** Deletes complete trees of other input sets (and the pre-keyed classes/ tree) published over a day ago. */
  private void prune(Path keep) throws IOException {
    FileTime cutoff = FileTime.from(Instant.now().minus(Duration.ofDays(1)));
    List<Path> trees;
    try (Stream<Path> listing = Files.list(out)) {
      trees = listing.filter(path -> path.getFileName().toString().startsWith("classes")
          && Files.isDirectory(path) && !path.equals(keep)).toList();
    }
    for (Path tree : trees) {
      boolean legacy = tree.getFileName().toString().equals("classes");
      Path marker = legacy ? out.resolve("classes.stamp") : tree.resolve(COMPLETE);
      if (Files.isRegularFile(marker) && Files.getLastModifiedTime(marker).compareTo(cutoff) < 0) {
        SafeTreeDelete.delete(tree);
        if (legacy)
          Files.delete(marker);
      }
    }
  }

  private void javac(Path output, Path classpath, List<Path> sources, boolean internalAsm) throws Exception {
    Files.createDirectories(output);
    List<String> command = new ArrayList<>(List.of(java("javac"), "-J-Xmx1g", "-encoding", "UTF-8",
        "-Xlint:all,-options", "-Werror", "-d", output.toString()));
    if (internalAsm)
      command.addAll(List.of("--add-exports", ASM + "=ALL-UNNAMED", "--add-exports", ASM + ".tree=ALL-UNNAMED"));
    else if (classpath == null)
      command.addAll(List.of("--release", "8"));
    else
      command.addAll(List.of("--release", "8", "-cp", classpath.toString()));
    sources.forEach(source -> command.add(source.toString()));
    ProcessCapture.require(root, command, 180);
  }

  /** Builds Java-8 mapped server classes and a Java-8 lockstep-agent JAR for non-modular twins. */
  static Path[] prepareNonModular(Path root, Path classes, ServerLockstepGame game, TwinJava twin)
      throws Exception {
    Path mappedR8 = TwinJava.compileMappedRelease8(root, game.id, classes.resolve("mapped-r8"), false);
    Path agentJar = classes.resolve("lockstep-agent-r8.jar");
    Path lockstep = root.resolve("oracles/server-simulation");
    List<Path> agentSrc = sources(lockstep.resolve("agent"));
    agentSrc.add(root.resolve("oracles/harness/HexDigest.java"));
    CompileStamp stamp = new CompileStamp(classes.resolve("agent-r8-stamp"), agentSrc);
    if (!stamp.current() || !Files.isRegularFile(agentJar)) {
      stamp.invalidate();
      Path outDir = classes.resolve("agent-r8");
      if (Files.exists(outDir)) SafeTreeDelete.delete(outDir);
      Files.createDirectories(outDir);
      Path twinJavac = twin.javac();
      List<String> cmd = new ArrayList<>();
      if (twinJavac != null) {
        cmd.addAll(List.of(twinJavac.toString(), "-J-Xmx1g", "-encoding", "UTF-8",
            "-XDignore.symbol.file", "-Xlint:all,-options", "-Werror", "-d", outDir.toString()));
      } else {
        cmd.addAll(List.of(java("javac"), "-J-Xmx1g", "-encoding", "UTF-8", "-source", "8",
            "-target", "8", "--add-exports", ASM + "=ALL-UNNAMED",
            "--add-exports", ASM + ".tree=ALL-UNNAMED", "-Xlint:all,-options", "-Werror",
            "-d", outDir.toString()));
      }
      agentSrc.forEach(s -> cmd.add(s.toString()));
      ProcessCapture.require(root, cmd, 180);
      ServerLockstepAgent.jar(classes, "agent-r8", "lockstep-agent-r8.jar");
      stamp.write();
    }
    return new Path[] {mappedR8, agentJar};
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
