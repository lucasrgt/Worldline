import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Orchestrates the worldgen oracle across two twins (mapped RetroMCP server and untouched official
 * Beta 1.7.3 server JAR), running each twin twice (4 separate JVM processes total, max 2
 * concurrent) and requiring all four {@code terrain-trace 1} files to be byte-identical.
 */
public final class TerrainRunner {
  private static final String EVIDENCE = "tools/harness/terrain/evidence";
  private static final int[] DIMENSIONS = {0, -1};
  private final Path root = Path.of("").toAbsolutePath().normalize();
  private final Path out = root.resolve(".worldline/terrain");

  public static void main(String[] arguments) {
    try {
      new TerrainRunner().execute(arguments);
    } catch (Exception error) {
      System.err.println("terrain oracle failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(String[] args) throws Exception {
    TerrainProcess.require(Runtime.version().feature() == 21,
        "terrain oracle is pinned to JDK 21");
    TerrainProcess.require(args.length >= 1,
        "usage: verify | freeze | coverage | generate-N | run SEED DIM | real-start SEED | check-m111");
    Files.createDirectories(out);
    TerrainBuilder.JarInfo jar = TerrainBuilder.verifyOfficialJar(root);
    Path classes = TerrainBuilder.buildTwins(root, out, jar.path());
    TerrainTwinExec exec = new TerrainTwinExec(root, out, classes, jar);
    String cmd = args[0];
    if ("verify".equals(cmd) || "freeze".equals(cmd)) {
      String only = "freeze".equals(cmd) && args.length == 2 ? args[1] : null;
      runEvidence(exec, "freeze".equals(cmd), only);
    } else if ("coverage".equals(cmd)) {
      TerrainCoverage.runAll(root, out, exec, root.resolve(EVIDENCE));
    } else if (cmd.startsWith("generate-")) {
      runGenerated(exec, Integer.parseInt(cmd.substring("generate-".length())));
    } else if ("run".equals(cmd)) {
      TerrainProcess.require(args.length == 3, "usage: run SEED DIM");
      long seed = Long.parseLong(args[1]);
      int dim = Integer.parseInt(args[2]);
      String sha = exec.agreeRegion("adhoc-" + seed, seed, dim,
          TerrainSeeds.DEFAULT_REGION, TerrainSeeds.DEFAULT_LOAD, false);
      System.out.println("terrain oracle: seed=" + seed + " dim=" + dim
          + " 4 processes MATCH, sha256 " + sha);
    } else if ("real-start".equals(cmd)) {
      TerrainProcess.require(args.length == 2, "usage: real-start SEED");
      long seed = Long.parseLong(args[1]);
      String[] shas = exec.agreeRealStart("adhoc-" + seed, seed);
      System.out.println("terrain oracle: real-start seed=" + seed
          + " dim=0 4 processes MATCH, sha256 " + shas[0]);
      System.out.println("terrain oracle: nether-real-start seed=" + seed
          + " dim=-1 4 processes MATCH, sha256 " + shas[1]);
    } else if ("check-m111".equals(cmd)) {
      String sha = exec.agreeRegion("m111-check", 17320110707L, 0,
          TerrainSeeds.DEFAULT_REGION, TerrainSeeds.DEFAULT_LOAD, true);
      System.out.println("  m111-check (seed=17320110707, dim=0): 4 processes MATCH, sha256 " + sha);
      TerrainCrossCheck.verify(root, out.resolve("m111-check-dim0-official-1.trace.log"));
    } else {
      throw new IllegalArgumentException("unknown command: " + cmd);
    }
  }

  private void runEvidence(TerrainTwinExec exec, boolean freeze, String only) throws Exception {
    Path evidenceDir = root.resolve(EVIDENCE);
    int totalTraces = 0;
    if (only == null) {
      // Always verify base frozen digests unchanged (never overwrite base digests.sha256).
      totalTraces += runPlanSuite(exec, evidenceDir.resolve("seeds.txt"),
          evidenceDir.resolve("digests.sha256"), false, true);
    }
    Path extraSeeds = evidenceDir.resolve("origin-halo-seeds.txt");
    if ((only == null || "origin-halo".equals(only)) && Files.isRegularFile(extraSeeds)) {
      totalTraces += runPlanSuite(exec, extraSeeds,
          evidenceDir.resolve("origin-halo-digests.sha256"), freeze, false);
    }
    Path realSeeds = evidenceDir.resolve("real-start-seeds.txt");
    if ((only == null || "real-start".equals(only)) && Files.isRegularFile(realSeeds)) {
      totalTraces += runRealStartSuite(exec, realSeeds,
          evidenceDir.resolve("real-start-digests.sha256"), freeze);
    }
    Path targeted = evidenceDir.resolve("targeted-cases.txt");
    if ((only == null || "targeted".equals(only)) && Files.isRegularFile(targeted)) {
      totalTraces += runTargetedSuite(exec, targeted,
          evidenceDir.resolve("targeted-digests.sha256"), freeze);
    }
    System.out.println("terrain oracle: " + (freeze ? "froze/verified " : "verified ")
        + totalTraces + " traces (" + (totalTraces * 4) + " trace checks), ALL MATCH");
  }

  private int runPlanSuite(TerrainTwinExec exec, Path seedsFile, Path digestsFile,
      boolean freeze, boolean checkM111) throws Exception {
    TerrainSeeds.SeedPlan plan = TerrainSeeds.readSeeds(seedsFile);
    Map<String, String> expected = freeze ? new LinkedHashMap<>()
        : TerrainSeeds.readDigests(digestsFile);
    Map<String, String> actual = new LinkedHashMap<>();
    for (TerrainSeeds.SeedEntry entry : plan.seeds())
      for (int dim : DIMENSIONS) {
        String key = entry.name() + ":" + dim;
        boolean m111 = checkM111 && "m111".equals(entry.name()) && dim == 0;
        String sha = exec.agreeRegion(entry.name(), entry.seed(), dim,
            plan.region(), plan.load(), m111);
        actual.put(key, sha);
        reportCheck(freeze, entry.name(), entry.seed(), dim, sha, expected.get(key), key);
        if (m111)
          TerrainCrossCheck.verify(root, out.resolve("m111-dim0-official-1.trace.log"));
      }
    finishSuite(freeze, digestsFile,
        "# Frozen worldgen origin-halo terrain-trace 1 SHA-256 digests (name dimension sha256)",
        expected, actual);
    return actual.size();
  }

  private int runRealStartSuite(TerrainTwinExec exec, Path seedsFile, Path digestsFile,
      boolean freeze) throws Exception {
    TerrainSeeds.SeedPlan plan = TerrainSeeds.readSeeds(seedsFile);
    Map<String, String> expected = freeze ? new LinkedHashMap<>()
        : TerrainSeeds.readDigests(digestsFile);
    Map<String, String> actual = new LinkedHashMap<>();
    for (TerrainSeeds.SeedEntry entry : plan.seeds()) {
      String[] shas = exec.agreeRealStart(entry.name(), entry.seed());
      String owName = "real-start-" + entry.name();
      String neName = "nether-real-start-" + entry.name();
      actual.put(owName + ":0", shas[0]);
      actual.put(neName + ":-1", shas[1]);
      reportCheck(freeze, owName, entry.seed(), 0, shas[0], expected.get(owName + ":0"),
          owName + ":0");
      reportCheck(freeze, neName, entry.seed(), -1, shas[1], expected.get(neName + ":-1"),
          neName + ":-1");
    }
    finishSuite(freeze, digestsFile,
        "# Frozen worldgen real-start terrain-trace 1 SHA-256 digests (name dimension sha256)",
        expected, actual);
    return actual.size();
  }

  private int runTargetedSuite(TerrainTwinExec exec, Path casesFile, Path digestsFile,
      boolean freeze) throws Exception {
    List<TerrainSeeds.TargetedCase> cases = TerrainSeeds.readTargetedCases(casesFile);
    Map<String, String> expected = freeze ? new LinkedHashMap<>()
        : TerrainSeeds.readDigests(digestsFile);
    Map<String, String> actual = new LinkedHashMap<>();
    for (TerrainSeeds.TargetedCase tc : cases)
      for (int dim : tc.dims()) {
        String key = tc.name() + ":" + dim;
        String sha = exec.agreeRegion(tc.name(), tc.seed(), dim, tc.region(), tc.load(), false);
        actual.put(key, sha);
        reportCheck(freeze, tc.name(), tc.seed(), dim, sha, expected.get(key), key);
      }
    finishSuite(freeze, digestsFile,
        "# Frozen worldgen targeted terrain-trace 1 SHA-256 digests (name dimension sha256)",
        expected, actual);
    return actual.size();
  }

  private void reportCheck(boolean freeze, String name, long seed, int dim, String sha,
      String want, String key) {
    if (freeze) {
      System.out.println("  froze " + name + " (seed=" + seed + ", dim=" + dim
          + "): 4 processes MATCH, sha256 " + sha);
      return;
    }
    TerrainProcess.require(want != null, "missing frozen digest for " + key);
    TerrainProcess.require(want.equals(sha),
        key + " diverged from frozen sha256 " + want + ": " + sha);
    System.out.println("  " + name + " (seed=" + seed + ", dim=" + dim
        + "): 4 processes MATCH, frozen sha256 " + sha);
  }

  private void finishSuite(boolean freeze, Path digestsFile, String header,
      Map<String, String> expected, Map<String, String> actual) throws Exception {
    if (freeze) {
      TerrainSeeds.writeDigests(digestsFile, header, actual);
      System.out.println("  wrote " + actual.size() + " digests to "
          + root.relativize(digestsFile));
    } else {
      TerrainProcess.require(expected.size() == actual.size(),
          "extra unexpected entries in " + root.relativize(digestsFile));
    }
  }

  private void runGenerated(TerrainTwinExec exec, int count) throws Exception {
    List<TerrainSeeds.SeedEntry> generated = TerrainSeeds.generate(count);
    System.out.println("terrain oracle: generated " + count
        + " seeds from master seed " + TerrainSeeds.MASTER_SEED);
    for (TerrainSeeds.SeedEntry entry : generated)
      for (int dim : DIMENSIONS) {
        String sha = exec.agreeRegion(entry.name(), entry.seed(), dim,
            TerrainSeeds.DEFAULT_REGION, TerrainSeeds.DEFAULT_LOAD, false);
        System.out.println("  " + entry.name() + " (seed=" + entry.seed()
            + ", dim=" + dim + "): 4 processes MATCH, sha256 " + sha);
      }
  }
}
