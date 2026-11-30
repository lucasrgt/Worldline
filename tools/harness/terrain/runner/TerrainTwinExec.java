import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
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
  private final TerrainBuilder.JarInfo jar;

  TerrainTwinExec(Path root, Path out, Path classes, TerrainBuilder.JarInfo jar) {
    this.root = root;
    this.out = out;
    this.classes = classes;
    this.jar = jar;
  }

  String agreeRegion(String name, long seed, int dim, int[] region, int[] load, boolean metrics)
      throws Exception {
    String tag = name + "-dim" + dim;
    List<Path> traces = new ArrayList<>(4);
    for (String twin : TWINS) {
      List<Process> pair = new ArrayList<>(2);
      List<Path> pairTraces = new ArrayList<>(2);
      for (int run = 1; run <= 2; run++) {
        Path world = cleanWorld(tag + "-" + twin + "-" + run);
        Path trace = out.resolve(tag + "-" + twin + "-" + run + ".trace");
        pairTraces.add(trace);
        traces.add(trace);
        pair.add(launchRegion(twin, seed, dim, region, load, trace, world, List.of(), metrics));
      }
      waitPair(pair, pairTraces);
    }
    requireIdentical(traces);
    Files.copy(traces.get(0), out.resolve(tag + ".trace"), StandardCopyOption.REPLACE_EXISTING);
    return HexDigest.sha256Hex(Files.readAllBytes(traces.get(0)));
  }

  String[] agreeRealStart(String name, long seed) throws Exception {
    String tag = "real-start-" + name;
    List<Path> owTraces = new ArrayList<>(4);
    List<Path> netherTraces = new ArrayList<>(4);
    for (String twin : TWINS) {
      List<Process> pair = new ArrayList<>(2);
      List<Path> pairLogs = new ArrayList<>(2);
      for (int run = 1; run <= 2; run++) {
        Path world = cleanWorld(tag + "-" + twin + "-" + run);
        Path owTrace = out.resolve(tag + "-dim0-" + twin + "-" + run + ".trace");
        Path netherTrace = out.resolve("nether-" + tag + "-dim-1-" + twin + "-" + run + ".trace");
        Path log = out.resolve(tag + "-" + twin + "-" + run + ".log");
        owTraces.add(owTrace);
        netherTraces.add(netherTrace);
        pairLogs.add(log);
        pair.add(launchRealStart(twin, seed, owTrace, netherTrace, world, log, List.of()));
      }
      waitPair(pair, pairLogs);
    }
    requireIdentical(owTraces);
    requireIdentical(netherTraces);
    Files.copy(owTraces.get(0), out.resolve(tag + "-dim0.trace"),
        StandardCopyOption.REPLACE_EXISTING);
    Files.copy(netherTraces.get(0), out.resolve("nether-" + tag + "-dim-1.trace"),
        StandardCopyOption.REPLACE_EXISTING);
    return new String[] {
        HexDigest.sha256Hex(Files.readAllBytes(owTraces.get(0))),
        HexDigest.sha256Hex(Files.readAllBytes(netherTraces.get(0)))
    };
  }

  Process launchRegion(String twin, long seed, int dim, int[] region, int[] load,
      Path trace, Path world, List<String> extraJvmArgs, boolean metrics) throws IOException {
    List<String> appArgs = new ArrayList<>(List.of(
        Long.toString(seed), Integer.toString(dim),
        Integer.toString(region[0]), Integer.toString(region[1]),
        Integer.toString(region[2]), Integer.toString(region[3]),
        Integer.toString(load[0]), Integer.toString(load[1]),
        Integer.toString(load[2]), Integer.toString(load[3]),
        jar.sha256(), trace.toString(), world.toString()));
    if (metrics)
      appArgs.add("--m111-metrics");
    Path log = trace.resolveSibling(trace.getFileName() + ".log");
    return startTwin(twin, appArgs, world, log, extraJvmArgs);
  }

  Process launchRealStart(String twin, long seed, Path owTrace, Path netherTrace, Path world,
      Path log, List<String> extraJvmArgs) throws IOException {
    List<String> appArgs = List.of("--real-start", Long.toString(seed), jar.sha256(),
        owTrace.toString(), netherTrace.toString(), world.toString());
    return startTwin(twin, appArgs, world, log, extraJvmArgs);
  }

  void waitPair(List<Process> processes, List<Path> labels) throws Exception {
    for (int i = 0; i < processes.size(); i++) {
      Process process = processes.get(i);
      if (!process.waitFor(600, TimeUnit.SECONDS)) {
        processes.forEach(TerrainProcess::destroyTree);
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

  private Process startTwin(String twin, List<String> appArgs, Path world, Path log,
      List<String> extraJvmArgs) throws IOException {
    Path mappedBin = root.resolve("local/workspaces/b1.7.3/minecraft_server/bin");
    String sep = java.io.File.pathSeparator;
    String gameCp = "mapped".equals(twin)
        ? mappedBin + sep + classes.resolve("resources") : jar.path().toString();
    String main = "mapped".equals(twin) ? "MappedTerrainMain" : "OfficialTerrainMain";
    List<String> cmd = new ArrayList<>(List.of(TerrainProcess.javaTool("java"), "-Xmx1g",
        "--add-exports", TerrainBuilder.ASM + "=ALL-UNNAMED",
        "--add-exports", TerrainBuilder.ASM + ".tree=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED", "-Djava.awt.headless=true"));
    cmd.addAll(extraJvmArgs);
    cmd.addAll(List.of("-cp", classes.resolve("launcher").toString(), "TerrainLauncher",
        classes.resolve(twin) + sep + gameCp, main));
    cmd.addAll(appArgs);
    Files.createDirectories(log.toAbsolutePath().getParent());
    return TerrainProcess.headless(cmd, world).redirectErrorStream(true)
        .redirectOutput(log.toFile()).start();
  }

  private static void requireIdentical(List<Path> traces) throws IOException {
    for (int i = 1; i < traces.size(); i++)
      TerrainProcess.require(Files.mismatch(traces.get(0), traces.get(i)) == -1,
          "terrain traces differ: " + traces.get(0) + " vs " + traces.get(i)
              + " (first diff " + firstDiff(traces.get(0), traces.get(i)) + ")");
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
