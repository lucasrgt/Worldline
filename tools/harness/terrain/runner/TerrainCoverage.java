import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Runs JaCoCo 0.8.12 coverage on the mapped twin across the full worldgen evidence suite, keeping
 * at most 2 concurrent -Xmx1g JVM processes and reporting line and branch coverage across all
 * Beta 1.7.3 worldgen classes.
 */
final class TerrainCoverage {
  private static final String VERSION = "0.8.12";
  private static final int[] DIMENSIONS = {0, -1};

  private TerrainCoverage() {
  }

  static void runAll(Path root, Path out, TerrainTwinExec exec, Path evidenceDir)
      throws Exception {
    Path agent = jar(root, "org.jacoco.agent-" + VERSION + "-runtime.jar");
    Path cli = jar(root, "org.jacoco.cli-" + VERSION + "-nodeps.jar");
    Path covDir = out.resolve("coverage");
    TerrainProcess.deleteTree(covDir);
    Path execDir = covDir.resolve("exec");
    Path dumpDir = covDir.resolve("dumped");
    Files.createDirectories(execDir);
    Files.createDirectories(dumpDir);

    List<RunSpec> runs = collectRuns(evidenceDir);
    System.out.println("terrain coverage: executing " + runs.size()
        + " mapped-twin runs with JaCoCo " + VERSION + " (max 2 concurrent, -Xmx1g)");
    List<Path> execFiles = new ArrayList<>();
    for (int i = 0; i < runs.size(); i += 2) {
      int end = Math.min(i + 2, runs.size());
      List<Process> batch = new ArrayList<>(2);
      List<Path> labels = new ArrayList<>(2);
      List<Path> batchDumps = new ArrayList<>(2);
      for (int j = i; j < end; j++) {
        RunSpec spec = runs.get(j);
        Path execFile = execDir.resolve(spec.tag + ".exec");
        Path runDump = covDir.resolve("dump-" + spec.tag);
        execFiles.add(execFile);
        batchDumps.add(runDump);
        List<String> jvmArgs = List.of(
            "-javaagent:" + agent + "=destfile=" + execFile
                + ",inclnolocationclasses=true,excludes=Terrain*:Mapped*:Official*:HexDigest*",
            "-Dterrain.dump=" + runDump);
        Path world = exec.cleanWorld("cov-" + spec.tag);
        if (spec.realStart) {
          Path ow = covDir.resolve("traces/" + spec.tag + "-dim0.trace");
          Path ne = covDir.resolve("traces/" + spec.tag + "-dim-1.trace");
          Path log = covDir.resolve("logs/" + spec.tag + ".log");
          labels.add(log);
          batch.add(exec.launchRealStart("mapped", spec.seed, ow, ne, world, log, jvmArgs));
        } else {
          Path trace = covDir.resolve("traces/" + spec.tag + ".trace");
          labels.add(trace.resolveSibling(trace.getFileName() + ".log"));
          batch.add(exec.launchRegion("mapped", spec.seed, spec.dim, spec.region, spec.load,
              trace, world, jvmArgs, false));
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
    Path worldgenClasses = stageWorldgenClasses(root, dumpDir, covDir.resolve("worldgen-classes"));
    Path xml = covDir.resolve("worldgen.xml");
    Path html = covDir.resolve("html");
    Path src = root.resolve("local/workspaces/b1.7.3/minecraft_server/src");
    TerrainProcess.runCapture(root, List.of(TerrainProcess.javaTool("java"), "-Xmx1g",
        "-jar", cli.toString(), "report", merged.toString(),
        "--classfiles", worldgenClasses.toString(),
        "--sourcefiles", src.toString(),
        "--xml", xml.toString(), "--html", html.toString()), 300);
    TerrainCoverageReport.summarize(root, covDir, xml);
  }

  private static List<RunSpec> collectRuns(Path evidenceDir) throws IOException {
    List<RunSpec> runs = new ArrayList<>();
    addPlanRuns(runs, TerrainSeeds.readSeeds(evidenceDir.resolve("seeds.txt")));
    Path extraOrigin = evidenceDir.resolve("origin-halo-seeds.txt");
    if (Files.isRegularFile(extraOrigin))
      addPlanRuns(runs, TerrainSeeds.readSeeds(extraOrigin));
    Path realStart = evidenceDir.resolve("real-start-seeds.txt");
    if (Files.isRegularFile(realStart)) {
      for (TerrainSeeds.SeedEntry entry : TerrainSeeds.readSeeds(realStart).seeds())
        runs.add(new RunSpec("real-start-" + entry.name(), entry.seed(), 0, null, null, true));
    }
    for (TerrainSeeds.TargetedCase tc : TerrainSeeds.readTargetedCases(
        evidenceDir.resolve("targeted-cases.txt"))) {
      for (int dim : tc.dims())
        runs.add(new RunSpec(tc.name() + "-dim" + dim, tc.seed(), dim,
            tc.region(), tc.load(), false));
    }
    return runs;
  }

  private static void addPlanRuns(List<RunSpec> runs, TerrainSeeds.SeedPlan plan) {
    for (TerrainSeeds.SeedEntry entry : plan.seeds())
      for (int dim : DIMENSIONS)
        runs.add(new RunSpec(entry.name() + "-dim" + dim, entry.seed(), dim,
            plan.region(), plan.load(), false));
  }

  private static void mergeExec(Path root, Path cli, List<Path> execFiles, Path merged)
      throws Exception {
    List<String> cmd = new ArrayList<>(List.of(TerrainProcess.javaTool("java"), "-Xmx1g",
        "-jar", cli.toString(), "merge"));
    for (Path f : execFiles)
      cmd.add(f.toString());
    cmd.add("--destfile");
    cmd.add(merged.toString());
    TerrainProcess.runCapture(root, cmd, 300);
  }

  private static Path stageWorldgenClasses(Path root, Path dumped, Path target)
      throws IOException {
    Path mappedBin = root.resolve("local/workspaces/b1.7.3/minecraft_server/bin");
    Path pkg = target.resolve("net/minecraft/src");
    Files.createDirectories(pkg);
    for (String name : TerrainCoverageReport.WORLDGEN_CLASSES) {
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
      for (Path file : walk.filter(Files::isRegularFile).toList()) {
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

  private record RunSpec(String tag, long seed, int dim, int[] region, int[] load,
      boolean realStart) {
  }
}
