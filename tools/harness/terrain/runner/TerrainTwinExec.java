import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Launches twin JVM processes with strict resource bounds (-Xmx1g, headless environment, and at
 * most 2 concurrent game processes by running twin pairs sequentially).
 */
final class TerrainTwinExec {
  private static final String[] TWINS = {"mapped", "official"};
  private final Path root;
  private final Path out;
  private final Path classes;
  private final TerrainGameVersion game;
  private final TerrainBuilder.JarInfo jar;
  private final TwinJava twin;
  private final Path[] preRewritten;

  TerrainTwinExec(Path root, Path out, Path classes, TerrainGameVersion game,
      TerrainBuilder.JarInfo jar, TwinJava twin, Path[] preRewritten) {
    this.root = root;
    this.out = out;
    this.classes = classes;
    this.game = game;
    this.jar = jar;
    this.twin = twin;
    this.preRewritten = preRewritten;
  }

  String agreeRegion(String name, long seed, String worldType, int dim, int[] region, int[] load,
      boolean metrics, boolean biomeSummary) throws Exception {
    String tag = name + "-dim" + dim;
    int jobs = TerrainProcess.maxJobs();
    List<Path> traces = new ArrayList<Path>(4);
    for (String twin : VerifyMode.twins(TWINS)) {
      List<Process> pair = new ArrayList<Process>(jobs);
      List<Path> pairTraces = new ArrayList<Path>(jobs);
      for (int run = 1; run <= VerifyMode.runs(); run++) {
        Path world = cleanWorld(tag + "-" + twin + "-" + run);
        Path trace = out.resolve(tag + "-" + twin + "-" + run + ".trace");
        pairTraces.add(trace);
        traces.add(trace);
        pair.add(launchRegion(twin, seed, worldType, dim, region, load, trace, world,
            Collections.<String>emptyList(), metrics, biomeSummary));
        if (pair.size() >= jobs || run == VerifyMode.runs()) {
          waitPair(pair, pairTraces);
          pair.clear();
          pairTraces.clear();
        }
      }
    }
    requireIdentical(traces);
    Files.copy(traces.get(0), out.resolve(tag + ".trace"), StandardCopyOption.REPLACE_EXISTING);
    return HexDigest.sha256Hex(Files.readAllBytes(traces.get(0)));
  }

  String[] agreeRealStart(String name, long seed) throws Exception {
    String tag = "real-start-" + name;
    int jobs = TerrainProcess.maxJobs();
    boolean hasNether = game.realStartDimensions.length > 1;
    List<Path> owTraces = new ArrayList<Path>(4);
    List<Path> netherTraces = new ArrayList<Path>(4);
    for (String twin : VerifyMode.twins(TWINS)) {
      List<Process> pair = new ArrayList<Process>(jobs);
      List<Path> pairLogs = new ArrayList<Path>(jobs);
      for (int run = 1; run <= VerifyMode.runs(); run++) {
        Path world = cleanWorld(tag + "-" + twin + "-" + run);
        Path owTrace = out.resolve(tag + "-dim0-" + twin + "-" + run + ".trace");
        Path neTrace = hasNether
            ? out.resolve("nether-" + tag + "-dim-1-" + twin + "-" + run + ".trace") : null;
        Path log = out.resolve(tag + "-" + twin + "-" + run + ".log");
        owTraces.add(owTrace);
        if (hasNether)
          netherTraces.add(neTrace);
        pairLogs.add(log);
        pair.add(launchRealStart(twin, seed, owTrace, neTrace, world, log,
            Collections.<String>emptyList()));
        if (pair.size() >= jobs || run == VerifyMode.runs()) {
          waitPair(pair, pairLogs);
          pair.clear();
          pairLogs.clear();
        }
      }
    }
    requireIdentical(owTraces);
    Files.copy(owTraces.get(0), out.resolve(tag + "-dim0.trace"),
        StandardCopyOption.REPLACE_EXISTING);
    String owSha = HexDigest.sha256Hex(Files.readAllBytes(owTraces.get(0)));
    if (!hasNether)
      return new String[] {owSha};
    requireIdentical(netherTraces);
    Files.copy(netherTraces.get(0), out.resolve("nether-" + tag + "-dim-1.trace"),
        StandardCopyOption.REPLACE_EXISTING);
    return new String[] {owSha, HexDigest.sha256Hex(Files.readAllBytes(netherTraces.get(0)))};
  }

  Process launchRegion(String twin, long seed, String worldType, int dim, int[] region, int[] load,
      Path trace, Path world, List<String> extraJvmArgs, boolean metrics, boolean biomeSummary)
      throws IOException {
    List<String> appArgs = new ArrayList<String>(Arrays.asList(
        Long.toString(seed), Integer.toString(dim),
        Integer.toString(region[0]), Integer.toString(region[1]),
        Integer.toString(region[2]), Integer.toString(region[3]),
        Integer.toString(load[0]), Integer.toString(load[1]),
        Integer.toString(load[2]), Integer.toString(load[3]),
        jar.sha256, trace.toString(), world.toString()));
    if (worldType != null && !"DEFAULT".equals(worldType)) {
      appArgs.add("--type");
      appArgs.add(worldType);
    }
    if (metrics)
      appArgs.add("--m111-metrics");
    if (biomeSummary)
      appArgs.add("--biome-summary");
    Path log = trace.resolveSibling(trace.getFileName() + ".log");
    return startTwin(twin, appArgs, world, log, extraJvmArgs);
  }

  Process launchRealStart(String twin, long seed, Path owTrace, Path netherTrace, Path world,
      Path log, List<String> extraJvmArgs) throws IOException {
    List<String> appArgs = new ArrayList<String>();
    appArgs.add("--real-start");
    appArgs.add(Long.toString(seed));
    appArgs.add(jar.sha256);
    appArgs.add(owTrace.toString());
    if (netherTrace != null)
      appArgs.add(netherTrace.toString());
    appArgs.add(world.toString());
    return startTwin(twin, appArgs, world, log, extraJvmArgs);
  }

  void waitPair(List<Process> processes, List<Path> labels) throws Exception {
    for (int i = 0; i < processes.size(); i++) {
      Process process = processes.get(i);
      if (!process.waitFor(600, TimeUnit.SECONDS)) {
        for (Process p : processes)
          TerrainProcess.destroyTree(p);
        throw new IllegalStateException("terrain twin timed out: " + labels.get(i));
      }
      TerrainProcess.require(process.exitValue() == 0,
          "terrain twin failed (see " + labels.get(i) + ")");
    }
  }

  Path cleanWorld(String runName) throws IOException {
    Path world = out.resolve("runs").resolve(runName);
    TerrainProcess.deleteTree(world);
    Files.createDirectories(world);
    return world;
  }

  private Process startTwin(String side, List<String> appArgs, Path world, Path log,
      List<String> extraJvmArgs) throws IOException {
    String sep = java.io.File.pathSeparator;
    String main = game.mainClass(side);
    List<String> cmd;
    if (twin.isModular()) {
      Path mappedBin = game.mappedBin(root);
      String gameCp = "mapped".equals(side)
          ? mappedBin + sep + classes.resolve("resources") : jar.path.toString();
      cmd = new ArrayList<String>(Arrays.asList(
          twin.executable(), "-Xmx1g",
          "--add-exports", TerrainBuilder.ASM + "=ALL-UNNAMED",
          "--add-exports", TerrainBuilder.ASM + ".tree=ALL-UNNAMED",
          "--add-opens", "java.base/java.lang=ALL-UNNAMED", "-Djava.awt.headless=true"));
      String cmp = game.comparableSpec(side);
      if (cmp != null)
        cmd.add("-Dterrain.comparable=" + cmp);
      String noop = game.noopSpec(side);
      if (noop != null)
        cmd.add("-Dterrain.noop=" + noop);
      cmd.addAll(extraJvmArgs);
      cmd.addAll(Arrays.asList("-cp", classes.resolve("launcher").toString(), "TerrainLauncher",
          classes.resolve(side) + sep + gameCp, main));
    } else {
      String gameCp = "mapped".equals(side)
          ? preRewritten[0] + sep + classes.resolve("resources") : preRewritten[1].toString();
      cmd = new ArrayList<String>(Arrays.asList(
          twin.executable(), "-Xmx1g", "-Djava.awt.headless=true"));
      cmd.addAll(extraJvmArgs);
      cmd.addAll(Arrays.asList("-cp", classes.resolve(side) + sep + gameCp, main));
    }
    cmd.addAll(appArgs);
    Files.createDirectories(log.toAbsolutePath().getParent());
    return GameSlots.start(TerrainProcess.headless(JvmThroughput.command(cmd), world).redirectErrorStream(true)
        .redirectOutput(log.toFile()), "terrain " + log.getFileName());
  }

  private static void requireIdentical(List<Path> traces) throws IOException {
    byte[] base = Files.readAllBytes(traces.get(0));
    for (int i = 1; i < traces.size(); i++) {
      byte[] other = Files.readAllBytes(traces.get(i));
      TerrainProcess.require(Arrays.equals(base, other),
          "terrain traces differ: " + traces.get(0) + " vs " + traces.get(i)
              + " (first diff " + firstDiff(traces.get(0), traces.get(i)) + ")");
    }
  }

  private static String firstDiff(Path left, Path right) throws IOException {
    List<String> a = Files.readAllLines(left, StandardCharsets.UTF_8);
    List<String> b = Files.readAllLines(right, StandardCharsets.UTF_8);
    for (int i = 0; i < Math.min(a.size(), b.size()); i++)
      if (!a.get(i).equals(b.get(i)))
        return "line " + (i + 1) + ": " + a.get(i) + " | " + b.get(i);
    return "line " + (Math.min(a.size(), b.size()) + 1) + ": length";
  }
}
