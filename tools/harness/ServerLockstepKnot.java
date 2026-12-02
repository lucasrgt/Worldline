import java.io.File;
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
  private static Path preparedMappings;
  private static Path stationApiAgent;

  private ServerLockstepKnot() {
  }

  /**
   * Generates classes/intermediary from classes/official with LockstepRemap and the variant's
   * pinned intermediary mappings, and builds the StationAPI headless agent when needed.
   */
  static synchronized void prepare(Path root, Path classes, ServerLockstepVariant variant, Path official)
      throws Exception {
    Path mappings = variant.mappings();
    Path twinDir = classes.resolve(TWIN);
    if (!Files.isDirectory(twinDir) || !mappings.equals(preparedMappings)) {
      if (Files.exists(twinDir))
        SafeTreeDelete.delete(twinDir);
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
          official.toString(), classes.resolve("official").toString(), twinDir.toString()));
      System.out.print(ProcessCapture.require(root, run, 180));
      preparedMappings = mappings;
    }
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
    StringBuilder path = new StringBuilder(classes.resolve(TWIN).toString());
    for (Path entry : variant.classpath())
      path.append(File.pathSeparator).append(entry);
    path.append(File.pathSeparator).append(official);
    command.addAll(List.of("-cp", path.toString(), "net.fabricmc.loader.impl.launch.knot.KnotServer",
        script.toString(), trace.toString(), world.toString()));
    return command;
  }

  private static String tool(String name) {
    return Path.of(System.getProperty("java.home")).resolve("bin").resolve(name).toString();
  }
}
