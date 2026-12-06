import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Runs JaCoCo 0.8.12 coverage on the mapped twin across the worldgen evidence suite for Beta
 * 1.7.3 or Minecraft 1.2.5, keeping at most 2 concurrent -Xmx1g JVM processes.
 */
final class TerrainCoverage {
  private static final String VERSION = "0.8.12";

  private TerrainCoverage() {
  }

  static void runAll(Path root, Path out, TerrainGameVersion game, TerrainTwinExec exec,
      Path evidenceDir) throws Exception {
    Path agent = jar(root, "org.jacoco.agent-" + VERSION + "-runtime.jar");
    Path cli = jar(root, "org.jacoco.cli-" + VERSION + "-nodeps.jar");
    Path covDir = out.resolve("coverage");
    TerrainProcess.deleteTree(covDir);
    Path execDir = covDir.resolve("exec");
    Path dumpDir = covDir.resolve("dumped");
    Files.createDirectories(execDir);
    Files.createDirectories(dumpDir);

    int jobs = TerrainProcess.maxJobs();
    List<RunSpec> runs = collectRuns(game, evidenceDir);
    System.out.println("terrain coverage [" + game.id + "]: executing " + runs.size()
        + " mapped-twin runs with JaCoCo " + VERSION + " (max " + jobs + " concurrent, -Xmx1g)");
    List<Path> execFiles = new ArrayList<Path>();
    for (int i = 0; i < runs.size(); i += jobs) {
      int end = Math.min(i + jobs, runs.size());
      List<Process> batch = new ArrayList<Process>(jobs);
      List<Path> labels = new ArrayList<Path>(jobs);
      List<Path> batchDumps = new ArrayList<Path>(jobs);
      for (int j = i; j < end; j++) {
        RunSpec spec = runs.get(j);
        Path execFile = execDir.resolve(spec.tag + ".exec");
        Path runDump = covDir.resolve("dump-" + spec.tag);
        execFiles.add(execFile);
        batchDumps.add(runDump);
        List<String> jvmArgs = Arrays.asList(
            "-javaagent:" + agent + "=destfile=" + execFile
                + ",inclnolocationclasses=true,excludes=Terrain*:Mapped*:Official*:HexDigest*",
            "-Dterrain.dump=" + runDump);
        Path world = exec.cleanWorld("cov-" + spec.tag);
        if (spec.realStart) {
          Path ow = covDir.resolve("traces/" + spec.tag + "-dim0.trace");
          Path ne = game.realStartDimensions.length > 1
              ? covDir.resolve("traces/" + spec.tag + "-dim-1.trace") : null;
          Path log = covDir.resolve("logs/" + spec.tag + ".log");
          labels.add(log);
          batch.add(exec.launchRealStart("mapped", spec.seed, ow, ne, world, log, jvmArgs));
        } else {
          Path trace = covDir.resolve("traces/" + spec.tag + ".trace");
          labels.add(trace.resolveSibling(trace.getFileName() + ".log"));
          batch.add(exec.launchRegion("mapped", spec.seed, spec.worldType, spec.dim,
              spec.region, spec.load, trace, world, jvmArgs, false, false));
        }
      }
      exec.waitPair(batch, labels);
      for (Path runDump : batchDumps) {
        copyMissingClasses(runDump, dumpDir);
        TerrainProcess.deleteTree(runDump);
      }
    }

    Path merged = covDir.resolve("merged.exec");
    mergeExec(root, cli, execFiles, merged);
    List<String> classNames = game.is125()
        ? TerrainCoverage125Classes.CLASSES : TerrainCoverageReport.WORLDGEN_CLASSES;
    Path worldgenClasses = stageWorldgenClasses(root, game, classNames, dumpDir,
        covDir.resolve("worldgen-classes"));
    Path xml = covDir.resolve("worldgen.xml");
    Path html = covDir.resolve("html");
    Path src = game.mappedSrc(root);
    TerrainProcess.runCapture(root, Arrays.asList(TerrainProcess.javaTool("java"), "-Xmx1g",
        "-jar", cli.toString(), "report", merged.toString(),
        "--classfiles", worldgenClasses.toString(),
        "--sourcefiles", src.toString(),
        "--xml", xml.toString(), "--html", html.toString()), 300);
    TerrainCoverageReport.summarize(root, game, covDir, xml);
  }

  private static List<RunSpec> collectRuns(TerrainGameVersion game, Path evidenceDir)
      throws IOException {
    List<RunSpec> runs = new ArrayList<RunSpec>();
    addPlanRuns(runs, game.dimensions, TerrainSeeds.readSeeds(evidenceDir.resolve("seeds.txt")));
    Path extraOrigin = evidenceDir.resolve("origin-halo-seeds.txt");
    if (Files.isRegularFile(extraOrigin))
      addPlanRuns(runs, game.dimensions, TerrainSeeds.readSeeds(extraOrigin));
    Path realStart = evidenceDir.resolve("real-start-seeds.txt");
    if (Files.isRegularFile(realStart)) {
      for (TerrainSeeds.SeedEntry entry : TerrainSeeds.readSeeds(realStart).seeds)
        runs.add(new RunSpec("real-start-" + entry.name, entry.seed, "DEFAULT", 0, null, null,
            true));
    }
    for (TerrainSeeds.TargetedCase tc : TerrainSeeds.readTargetedCases(
        evidenceDir.resolve("targeted-cases.txt"))) {
      for (int dim : tc.dims)
        runs.add(new RunSpec(tc.name + "-dim" + dim, tc.seed, tc.worldType, dim,
            tc.region, tc.load, false));
    }
    return runs;
  }

  private static void addPlanRuns(List<RunSpec> runs, int[] dims, TerrainSeeds.SeedPlan plan) {
    for (TerrainSeeds.SeedEntry entry : plan.seeds)
      for (int dim : dims)
        runs.add(new RunSpec(entry.name + "-dim" + dim, entry.seed, "DEFAULT", dim,
            plan.region, plan.load, false));
  }

  private static void mergeExec(Path root, Path cli, List<Path> execFiles, Path merged)
      throws Exception {
    List<String> cmd = new ArrayList<String>(Arrays.asList(
        TerrainProcess.javaTool("java"), "-Xmx1g", "-jar", cli.toString(), "merge"));
    for (Path f : execFiles)
      cmd.add(f.toString());
    cmd.add("--destfile");
    cmd.add(merged.toString());
    TerrainProcess.runCapture(root, cmd, 300);
  }

  private static Path stageWorldgenClasses(Path root, TerrainGameVersion game,
      List<String> classNames, Path dumped, Path target) throws IOException {
    Path mappedBin = game.mappedBin(root);
    Path pkg = target.resolve("net/minecraft/src");
    Files.createDirectories(pkg);
    for (String name : classNames) {
      String rel = "net/minecraft/src/" + name + ".class";
      Path from = Files.isRegularFile(dumped.resolve(rel))
          ? dumped.resolve(rel) : mappedBin.resolve(rel);
      TerrainProcess.require(Files.isRegularFile(from), "missing worldgen class: " + rel);
      Files.copy(from, target.resolve(rel), StandardCopyOption.REPLACE_EXISTING);
    }
    return target;
  }

  private static void copyMissingClasses(Path fromDir, Path toDir) throws IOException {
    if (!Files.isDirectory(fromDir))
      return;
    try (Stream<Path> walk = Files.walk(fromDir)) {
      List<Path> files = walk.filter(Files::isRegularFile).collect(Collectors.toList());
      for (Path file : files) {
        Path dest = toDir.resolve(fromDir.relativize(file));
        if (!Files.exists(dest)) {
          Files.createDirectories(dest.getParent());
          Files.copy(file, dest);
        }
      }
    }
  }

  private static Path jar(Path root, String name) {
    Path jar = root.resolve("local/jacoco").resolve(name);
    if (!Files.isRegularFile(jar))
      throw new IllegalStateException("coverage needs " + root.relativize(jar)
          + " (Maven Central org.jacoco " + VERSION + "; keep it under local/)");
    return jar;
  }

  private static final class RunSpec {
    final String tag;
    final long seed;
    final String worldType;
    final int dim;
    final int[] region;
    final int[] load;
    final boolean realStart;

    RunSpec(String tag, long seed, String worldType, int dim, int[] region, int[] load,
        boolean realStart) {
      this.tag = tag;
      this.seed = seed;
      this.worldType = worldType;
      this.dim = dim;
      this.region = region;
      this.load = load;
      this.realStart = realStart;
    }
  }
}
