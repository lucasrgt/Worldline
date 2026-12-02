import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The {@code knot} launch of a server-simulation variant: the official server JAR under Fabric's
 * Knot loader (Babric or Ornithe), which remaps it to the variant's pinned intermediary namespace
 * at launch and applies any mods' mixins. The process runs {@code KnotServer}; LockstepAgent
 * replaces {@code MinecraftServer.main} with the intermediary twin's main. For {@code stationapi}
 * variants, the StationAPI headless agent (tools/harness/stationapi) also runs reload workers
 * inline. See docs/reference/server-simulation.md.
 */
final class ServerLockstepKnot {
  static final String TWIN = "intermediary";
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private static final String COMPLETE = ".complete";
  private static final Map<Path, Path> twinDirs = new ConcurrentHashMap<>();
  private static Path stationApiAgent;

  private ServerLockstepKnot() {
  }

  /**
   * Generates an intermediary twin from classes/official with LockstepRemap and the variant's pinned
   * intermediary mappings, and builds the StationAPI headless agent when needed. Each twin directory is
   * keyed by the bytes it is made from, so Babric and Ornithe variants (different mappings) never share
   * one, and a twin is published once by an atomic rename under a file lock: concurrent harness
   * processes reuse it instead of deleting classes another twin process is still loading.
   */
  static synchronized void prepare(Path root, Path classes, ServerLockstepVariant variant, Path official)
      throws Exception {
    Path twinDir = twinDir(root, classes, variant, official);
    if (!Files.isRegularFile(twinDir.resolve(COMPLETE))) {
      Files.createDirectories(classes);
      try (FileChannel channel = FileChannel.open(classes.resolve(TWIN + ".lock"), StandardOpenOption.CREATE,
          StandardOpenOption.WRITE)) {
        FileLock lock = channel.lock(); // across harness processes; the JVM lock is this method's monitor
        try {
          if (!Files.isRegularFile(twinDir.resolve(COMPLETE)))
            remap(root, classes, variant.mappings(), official, twinDir);
        } finally {
          lock.release();
        }
      }
    }
    twinDirs.put(variant.mappings(), twinDir);
    if (variant.hooks.equals("stationapi") && (stationApiAgent == null || !Files.isRegularFile(stationApiAgent))) {
      String built = ProcessCapture.require(root, List.of(tool("java"), "-Xmx1g",
          root.resolve("tools/harness/stationapi/StationApiAgentBuilder.java").toString(), root.toString()), 300);
      for (String line : built.split("\n"))
        if (line.startsWith("agentJar="))
          stationApiAgent = Path.of(line.substring(9).trim());
      if (stationApiAgent == null || !Files.isRegularFile(stationApiAgent))
        throw new IllegalStateException("the StationAPI headless agent was not built");
    }
  }

  /** The intermediary twin directory {@link #prepare} published for this variant's mappings. */
  static Path preparedTwin(ServerLockstepVariant variant) {
    Path twinDir = twinDirs.get(variant.mappings());
    if (twinDir == null)
      throw new IllegalStateException("the intermediary twin was not prepared for " + variant.mappings());
    return twinDir;
  }

  /** The JVM options and main class of one knot twin process, after the lockstep agent options. */
  static List<String> command(Path classes, ServerLockstepVariant variant, Path official, List<String> lockstepAgent,
      List<String> extraAgent, Path script, Path trace, Path world) {
    List<String> command = new ArrayList<>(List.of(tool("java"), "-Xmx1g", "--add-exports", ASM + "=ALL-UNNAMED",
        "--add-exports", ASM + ".tree=ALL-UNNAMED", "--add-opens", "java.base/java.util=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED", "-Djava.awt.headless=true"));
    command.addAll(variant.jvmArgs);
    if (variant.hooks.equals("stationapi")) {
      Path bootstrap = stationApiAgent.resolveSibling("stationapi-bootstrap.jar");
      command.addAll(List.of("-Dworldline.stationapi.bootstrapJar=" + bootstrap, "-javaagent:" + stationApiAgent,
          // every identity hash is 1, so identity-keyed hash containers (StationAPI's fastutil
          // Reference maps) iterate in insertion order instead of an order that differs per process
          "-XX:+UnlockExperimentalVMOptions", "-XX:hashCode=2"));
    }
    if ("1".equals(System.getenv("WORLDLINE_LOCKSTEP_COLLECT"))) // list hazards without stopping; never accepted
      command.add("-Dlockstep.collect=true");
    command.addAll(lockstepAgent); // after any loader agent, so it sees the final bytes
    command.addAll(extraAgent); // after LockstepAgent, so JaCoCo instruments the rewritten classes
    StringBuilder path = new StringBuilder(preparedTwin(variant).toString());
    for (Path entry : variant.classpath())
      path.append(File.pathSeparator).append(entry);
    path.append(File.pathSeparator).append(official);
    command.addAll(List.of("-cp", path.toString(), "net.fabricmc.loader.impl.launch.knot.KnotServer",
        script.toString(), trace.toString(), world.toString()));
    return command;
  }

  /** classes/intermediary-<key>, where the key hashes the mappings, the official JAR, the remapper and classes/official. */
  private static Path twinDir(Path root, Path classes, ServerLockstepVariant variant, Path official)
      throws IOException {
    MessageDigest digest;
    try {
      digest = MessageDigest.getInstance("SHA-256");
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
    for (Path file : List.of(variant.mappings(), official,
        root.resolve("tools/harness/lockstep/remap/LockstepRemap.java")))
      digestFile(digest, file);
    Path compiled = classes.resolve("official");
    try (Stream<Path> files = Files.walk(compiled)) {
      for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
        digest.update(compiled.relativize(file).toString().getBytes(StandardCharsets.UTF_8));
        digestFile(digest, file);
      }
    }
    return classes.resolve(TWIN + "-" + HexFormat.of().formatHex(digest.digest(), 0, 8));
  }

  private static void digestFile(MessageDigest digest, Path file) throws IOException {
    try (InputStream in = Files.newInputStream(file)) {
      byte[] buffer = new byte[1 << 16];
      for (int n; (n = in.read(buffer)) > 0;)
        digest.update(buffer, 0, n);
    }
    digest.update((byte) 0);
  }

  /** Remaps into a private directory, then publishes it whole. Caller holds the twin lock. */
  private static void remap(Path root, Path classes, Path mappings, Path official, Path twinDir) throws Exception {
    Path staging = classes.resolve(twinDir.getFileName() + ".staging");
    if (Files.exists(staging))
      SafeTreeDelete.delete(staging);
    if (Files.exists(twinDir))
      SafeTreeDelete.delete(twinDir); // incomplete: no process can have started from it
    Path remap = classes.resolve("remap");
    List<String> exports = List.of("--add-exports", ASM + "=ALL-UNNAMED", "--add-exports",
        ASM + ".tree=ALL-UNNAMED", "--add-exports", ASM + ".commons=ALL-UNNAMED");
    List<String> javac = new ArrayList<>(List.of(tool("javac"), "-J-Xmx1g", "-encoding", "UTF-8",
        "-Xlint:all", "-Werror", "-d", remap.toString()));
    javac.addAll(exports);
    javac.add(root.resolve("tools/harness/lockstep/remap/LockstepRemap.java").toString());
    ProcessCapture.require(root, javac, 180);
    List<String> run = new ArrayList<>(List.of(tool("java"), "-Xmx1g"));
    run.addAll(exports);
    run.addAll(List.of("-cp", remap.toString(), "LockstepRemap", mappings.toString(),
        official.toString(), classes.resolve("official").toString(), staging.toString()));
    System.out.print(ProcessCapture.require(root, run, 180));
    Files.writeString(staging.resolve(COMPLETE), mappings + "\n");
    Files.move(staging, twinDir, StandardCopyOption.ATOMIC_MOVE);
  }

  private static String tool(String name) {
    return Path.of(System.getProperty("java.home")).resolve("bin").resolve(name).toString();
  }
}
