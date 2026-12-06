import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The {@code knot} launch of a server-simulation variant: the official server JAR under Fabric's
 * Knot loader (Babric or Ornithe), which remaps it to the variant's pinned intermediary namespace
 * at launch and applies any mods' mixins. The process runs {@code KnotServer}; LockstepAgent
 * replaces {@code MinecraftServer.main} with the intermediary twin's main. For {@code stationapi}
 * variants, the StationAPI headless agent (loaders/stationapi/headless) also runs reload workers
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
          root.resolve("loaders/stationapi/headless/StationApiAgentBuilder.java").toString(), root.toString()), 300);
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
  static List<String> command(Path classes, ServerLockstepVariant variant, Path official, List<String> gameOptions,
      List<String> lockstepAgent, List<String> extraAgent, Path script, Path trace, Path world, TwinJava twin) {
    List<String> command = new ArrayList<>(List.of(twin.executable(), "-Xmx1g"));
    if (twin.isModular()) {
      command.addAll(List.of("--add-exports", ASM + "=ALL-UNNAMED", "--add-exports", ASM + ".tree=ALL-UNNAMED",
          "--add-opens", "java.base/java.util=ALL-UNNAMED", "--add-opens", "java.base/java.lang=ALL-UNNAMED"));
    }
    command.add("-Djava.awt.headless=true");
    command.addAll(gameOptions); // the game's own twin options, as for the official twin (1.2.5: hashCode=2)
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
    String host = "net.fabricmc.loader.impl.launch.knot.KnotServer";
    command.add("-cp");
    command.add(path.toString());
    if (variant.bridge != null)
      command.addAll(variant.bridge.launch(world, variant.archive(variant.bridge.mappings), host));
    else
      command.add(host);
    command.addAll(List.of(script.toString(), trace.toString(), world.toString()));
    return command;
  }

  /**
   * classes-<build>/intermediary-<key>. The key hashes the mappings, the official JAR and the remapper; the
   * enclosing class tree is already keyed by what classes/official was built from.
   */
  private static Path twinDir(Path root, Path classes, ServerLockstepVariant variant, Path official)
      throws IOException {
    MessageDigest digest = HexDigest.sha256();
    for (Path file : List.of(variant.mappings(), official,
        root.resolve("oracles/server-simulation/remap/LockstepRemap.java")))
      digestFile(digest, file);
    return classes.resolve(TWIN + "-" + HexDigest.hex(digest.digest()).substring(0, 16));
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
    javac.add(root.resolve("oracles/server-simulation/remap/LockstepRemap.java").toString());
    ProcessCapture.require(root, javac, 180);
    List<String> run = new ArrayList<>(List.of(tool("java"), "-Xmx1g"));
    run.addAll(exports);
    run.addAll(List.of("-cp", remap.toString(), "LockstepRemap", mappings.toString(),
        official.toString(), classes.resolve("official").toString(), staging.toString()));
    System.out.print(ProcessCapture.require(root, run, 180));
    Files.writeString(staging.resolve(COMPLETE), mappings + "\n");
    Files.move(staging, twinDir, StandardCopyOption.ATOMIC_MOVE);
  }

  /** The game's agent policy lines for a twin process: in intermediary names under Knot. */
  static List<String> policy(ServerLockstepGame game, String side, ServerLockstepVariant variant)
      throws IOException {
    return variant != null && variant.launch.equals("knot")
        ? intermediaryPolicy(game.policyLines("official"), variant.mappings()) : game.policyLines(side);
  }

  /**
   * Renames the official server names in the game's agent policy lines ({@code noop OWNER#NAME(DESC)},
   * {@code comparable OWNER FIELD...}, {@code tickset OWNER FIELD}) to the variant's intermediary names,
   * since Knot loads the game remapped. Every name must be in the mappings.
   */
  static List<String> intermediaryPolicy(List<String> officialLines, Path mappingsJar) throws IOException {
    if (officialLines.isEmpty())
      return officialLines;
    Map<String, String> classes = new java.util.HashMap<>(), members = new java.util.HashMap<>();
    String owner = null;
    int column = -1;
    try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(mappingsJar.toFile())) {
      String text = new String(zip.getInputStream(zip.getEntry("mappings/mappings.tiny")).readAllBytes(),
          java.nio.charset.StandardCharsets.UTF_8);
      for (String line : text.split("\n")) {
        String[] p = line.split("\t", -1);
        if (column < 0) {
          column = List.of(p).indexOf("serverOfficial") - 2; // header: tiny 2 0 namespaces...
          if (column < 1) throw new IllegalStateException(mappingsJar + " has no serverOfficial namespace");
        } else if (p[0].equals("c")) {
          owner = p.length > column && !p[column].isEmpty() ? p[column] : null;
          if (owner != null) classes.put(owner, p[1]);
        } else if (owner != null && p.length > column + 2 && !p[column + 2].isEmpty()) {
          members.put(owner + "#" + p[column + 2] + " " + p[2], p[3]); // the descriptor is intermediary
        }
      }
    }
    List<String> lines = new ArrayList<>();
    for (String line : officialLines) {
      String[] word = line.split(" ");
      StringBuilder out = new StringBuilder(word[0]);
      String type = null;
      for (int index = 1; index < word.length; index++) {
        String token = word[index];
        int hash = token.indexOf('#'), paren = token.indexOf('(');
        if (hash > 0) {
          type = token.substring(0, hash);
          String desc = remapDesc(token.substring(paren), classes);
          out.append(' ').append(rename(classes, type)).append('#')
              .append(rename(members, type + "#" + token.substring(hash + 1, paren) + " " + desc)).append(desc);
        } else if (type == null) {
          type = token;
          out.append(' ').append(rename(classes, token));
        } else {
          String prefix = type + "#" + token + " ";
          List<String> fields = members.keySet().stream() // a field key's descriptor never starts with (
              .filter(key -> key.startsWith(prefix) && !key.startsWith("(", prefix.length())).toList();
          if (fields.size() != 1)
            throw new IllegalStateException("no single field " + prefix + "in " + mappingsJar);
          String field = fields.get(0);
          out.append(' ').append(members.get(field));
        }
      }
      lines.add(out.toString());
    }
    return lines;
  }

  private static String rename(Map<String, String> names, String key) {
    String name = names.get(key);
    if (name == null) throw new IllegalStateException("no intermediary name for " + key);
    return name;
  }

  private static String remapDesc(String desc, Map<String, String> classes) {
    java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("L([^;]+);").matcher(desc);
    StringBuilder out = new StringBuilder();
    while (matcher.find())
      matcher.appendReplacement(out, "L" + classes.getOrDefault(matcher.group(1), matcher.group(1)) + ";");
    return matcher.appendTail(out).toString();
  }

  private static String tool(String name) {
    return Path.of(System.getProperty("java.home")).resolve("bin").resolve(name).toString();
  }
}
