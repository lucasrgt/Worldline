import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Orchestrates the worldgen oracle across two twins (mapped RetroMCP server and untouched official
 * server JAR) for Beta 1.7.3 and Minecraft 1.2.5, running each twin twice (4 separate JVM
 * processes total, max 2 concurrent) and requiring all four traces to be byte-identical.
 */
public final class TerrainRunner {
  private final Path root = Paths.get("").toAbsolutePath().normalize();
  private final Map<String, String> checked = new java.util.TreeMap<String, String>(); // the receipt's cases
  private final List<String> customDiffs = new ArrayList<String>(); // traces that differ: reported, then failed
  private final Map<String, String> differ = new java.util.TreeMap<String, String>(); // trace -> frozen hash
  private TwinJava twin;

  public static void main(String[] arguments) {
    try {
      new TerrainRunner().execute(arguments);
    } catch (Exception error) {
      System.err.println("terrain oracle failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(String[] rawArgs) throws Exception {
    TerrainProcess.require(TerrainProcess.javaFeature() == 21,
        "terrain oracle is pinned to JDK 21");
    String gameId = "b1.7.3";
    String worldType = "DEFAULT";
    boolean biomeSummary = false;
    List<String> pos = new ArrayList<String>();
    for (int i = 0; i < rawArgs.length; i++) {
      if ("--game".equals(rawArgs[i]) && i + 1 < rawArgs.length) {
        gameId = rawArgs[++i];
      } else if ("--type".equals(rawArgs[i]) && i + 1 < rawArgs.length) {
        worldType = rawArgs[++i];
      } else if ("--biome-summary".equals(rawArgs[i])) {
        biomeSummary = true;
      } else {
        pos.add(rawArgs[i]);
      }
    }
    TerrainProcess.require(!pos.isEmpty(),
        "usage: verify|freeze|coverage|generate-N|run SEED DIM|real-start SEED|check-m111"
            + " [--game b1.7.3|1.2.5]");
    VerifyMode.require("verify".equals(pos.get(0)), pos.get(0));
    TerrainGameVersion game = TerrainGameVersion.of(gameId);
    Path out = game.outDir(root);
    Files.createDirectories(out);
    twin = TwinJava.resolve();
    TerrainBuilder.JarInfo jar = TerrainBuilder.verifyOfficialJar(root, game);
    Path classes = TerrainBuilder.buildTwins(root, out, game, jar.path);
    Path[] pre = twin.isModular() ? null : TerrainBuilder.prepareNonModular(root, classes, game, jar.path);
    TerrainTwinExec exec = new TerrainTwinExec(root, out, classes, game, jar, twin, pre);
    String cmd = pos.get(0);
    if ("freeze".equals(cmd))
      TerrainProcess.require(twin.recordsEvidence(), GameJdk.FREEZE);
    if (cmd.startsWith("sensitivity-")) {
      TerrainSensitivity.run(root, game, exec, cmd);
    } else if ("verify".equals(cmd) || "freeze".equals(cmd)) {
      String only = "freeze".equals(cmd) && pos.size() == 2 ? pos.get(1) : null;
      runEvidence(game, out, exec, "freeze".equals(cmd), only);
    } else if ("coverage".equals(cmd)) {
      TerrainCoverage.runAll(root, out, game, exec, game.evidenceDir(root));
    } else if (cmd.startsWith("generate-")) {
      runGenerated(game, exec, Integer.parseInt(cmd.substring("generate-".length())));
    } else if ("run".equals(cmd)) {
      TerrainProcess.require(pos.size() == 3, "usage: run SEED DIM [--game ...] [--type ...]");
      long seed = Long.parseLong(pos.get(1));
      int dim = Integer.parseInt(pos.get(2));
      String sha = exec.agreeRegion("adhoc-" + seed, seed, worldType, dim,
          TerrainSeeds.DEFAULT_REGION, TerrainSeeds.DEFAULT_LOAD, false, biomeSummary);
      System.out.println("terrain oracle [" + game.id + "]: seed=" + seed + " dim=" + dim
          + " type=" + worldType + " 4 processes MATCH, sha256 " + sha);
    } else if ("real-start".equals(cmd)) {
      TerrainProcess.require(pos.size() == 2, "usage: real-start SEED [--game ...]");
      long seed = Long.parseLong(pos.get(1));
      String[] shas = exec.agreeRealStart("adhoc-" + seed, seed);
      System.out.println("terrain oracle [" + game.id + "]: real-start seed=" + seed
          + " dim=0 4 processes MATCH, sha256 " + shas[0]);
      if (shas.length > 1)
        System.out.println("terrain oracle [" + game.id + "]: nether-real-start seed=" + seed
            + " dim=-1 4 processes MATCH, sha256 " + shas[1]);
    } else if ("check-m111".equals(cmd)) {
      TerrainProcess.require(!game.is125(), "check-m111 is Beta 1.7.3 only");
      String sha = exec.agreeRegion("m111-check", 17320110707L, "DEFAULT", 0,
          TerrainSeeds.DEFAULT_REGION, TerrainSeeds.DEFAULT_LOAD, true, false);
      System.out.println("  m111-check (seed=17320110707, dim=0): 4 processes MATCH, sha256 " + sha);
      TerrainCrossCheck.verify(root, out.resolve("m111-check-dim0-official-1.trace.log"));
    } else {
      throw new IllegalArgumentException("unknown command: " + cmd);
    }
  }

  private void runEvidence(TerrainGameVersion game, Path out, TerrainTwinExec exec,
      boolean freeze, String only) throws Exception {
    Path evidenceDir = game.evidenceDir(root);
    int totalTraces = 0;
    if (only == null || (game.is125() && "seeds".equals(only))) {
      // Beta 1.7.3 base digests.sha256 is rewritten only by a freeze on the canonical game JDK (the reseal).
      boolean freezeBase = freeze && (game.is125() || twin.isCanonical());
      totalTraces += runPlanSuite(game, out, exec, evidenceDir.resolve("seeds.txt"),
          evidenceDir.resolve("digests.sha256"), freezeBase, !game.is125());
    }
    Path extraSeeds = evidenceDir.resolve("origin-halo-seeds.txt");
    if ((only == null || "origin-halo".equals(only)) && Files.isRegularFile(extraSeeds)) {
      totalTraces += runPlanSuite(game, out, exec, extraSeeds,
          evidenceDir.resolve("origin-halo-digests.sha256"), freeze, false);
    }
    Path realSeeds = evidenceDir.resolve("real-start-seeds.txt");
    if ((only == null || "real-start".equals(only)) && Files.isRegularFile(realSeeds)) {
      totalTraces += runRealStartSuite(game, exec, realSeeds,
          evidenceDir.resolve("real-start-digests.sha256"), freeze);
    }
    Path targeted = evidenceDir.resolve("targeted-cases.txt");
    if ((only == null || "targeted".equals(only)) && Files.isRegularFile(targeted)) {
      totalTraces += runTargetedSuite(game, exec, targeted,
          evidenceDir.resolve("targeted-digests.sha256"), freeze);
    }
    ObservedHashes.write(root, (game.is125() ? "1.2.5/" : "") + "vanilla/worldgen", freeze ? "freeze" : "verify",
        twin.version(), checked, differ);
    if (!customDiffs.isEmpty())
      throw new IllegalStateException("terrain oracle [" + game.id + "] jdk" + twin.major()
          + ": " + customDiffs.size() + " of " + totalTraces + " traces differ from their frozen digests");
    if (only == null && twin.recordsEvidence()) // after every check passed
      VerifyReceipt.write(root, (game.is125() ? "1.2.5/" : "") + "vanilla/worldgen", freeze ? "freeze" : "verify",
          "4/4 MATCH", checked);
    System.out.println("terrain oracle [" + game.id + "]: "
        + (freeze ? "froze/verified " : "verified ") + totalTraces + " traces ("
        + (totalTraces * VerifyMode.count(4)) + " trace checks), ALL MATCH"
        + (VerifyMode.fast() ? " " + VerifyMode.MARK : ""));
  }

  private int runPlanSuite(TerrainGameVersion game, Path out, TerrainTwinExec exec,
      Path seedsFile, Path digestsFile, boolean freeze, boolean checkM111) throws Exception {
    TerrainSeeds.SeedPlan plan = TerrainSeeds.readSeeds(seedsFile);
    Map<String, String> expected = freeze ? new LinkedHashMap<String, String>()
        : TerrainSeeds.readDigests(digestsFile);
    Map<String, String> actual = new LinkedHashMap<String, String>();
    for (TerrainSeeds.SeedEntry entry : plan.seeds)
      for (int dim : game.dimensions) {
        String key = entry.name + ":" + dim;
        boolean m111 = checkM111 && "m111".equals(entry.name) && dim == 0;
        String sha = exec.agreeRegion(entry.name, entry.seed, "DEFAULT", dim,
            plan.region, plan.load, m111, false);
        actual.put(key, sha);
        reportCheck(freeze, out.resolve(entry.name + "-dim" + dim + ".trace"),
            entry.name, entry.seed, dim, sha, expected.get(key), key);
        if (m111)
          TerrainCrossCheck.verify(root, out.resolve("m111-dim0-official-1.trace.log"));
      }
    String ver = game.is125() ? "terrain-trace 2" : "terrain-trace 1";
    finishSuite(freeze, digestsFile,
        "# Frozen worldgen origin-halo " + ver + " SHA-256 digests (name dimension sha256)",
        expected, actual);
    return actual.size();
  }

  private int runRealStartSuite(TerrainGameVersion game, TerrainTwinExec exec, Path seedsFile,
      Path digestsFile, boolean freeze) throws Exception {
    TerrainSeeds.SeedPlan plan = TerrainSeeds.readSeeds(seedsFile);
    Map<String, String> expected = freeze ? new LinkedHashMap<String, String>()
        : TerrainSeeds.readDigests(digestsFile);
    Map<String, String> actual = new LinkedHashMap<String, String>();
    Path out = game.outDir(root);
    for (TerrainSeeds.SeedEntry entry : plan.seeds) {
      String[] shas = exec.agreeRealStart(entry.name, entry.seed);
      String owName = "real-start-" + entry.name;
      actual.put(owName + ":0", shas[0]);
      reportCheck(freeze, out.resolve(owName + "-dim0.trace"), owName, entry.seed, 0, shas[0],
          expected.get(owName + ":0"), owName + ":0");
      if (shas.length > 1) {
        String neName = "nether-real-start-" + entry.name;
        actual.put(neName + ":-1", shas[1]);
        reportCheck(freeze, out.resolve(neName + "-dim-1.trace"), neName, entry.seed, -1, shas[1],
            expected.get(neName + ":-1"), neName + ":-1");
      }
    }
    String ver = game.is125() ? "terrain-trace 2" : "terrain-trace 1";
    finishSuite(freeze, digestsFile,
        "# Frozen worldgen real-start " + ver + " SHA-256 digests (name dimension sha256)",
        expected, actual);
    return actual.size();
  }

  private int runTargetedSuite(TerrainGameVersion game, TerrainTwinExec exec, Path casesFile,
      Path digestsFile, boolean freeze) throws Exception {
    List<TerrainSeeds.TargetedCase> cases = TerrainSeeds.readTargetedCases(casesFile);
    Map<String, String> expected = freeze ? new LinkedHashMap<String, String>()
        : TerrainSeeds.readDigests(digestsFile);
    Map<String, String> actual = new LinkedHashMap<String, String>();
    Path out = game.outDir(root);
    for (TerrainSeeds.TargetedCase tc : cases)
      for (int dim : tc.dims) {
        String key = tc.name + ":" + dim;
        String sha = exec.agreeRegion(tc.name, tc.seed, tc.worldType, dim, tc.region, tc.load,
            false, false);
        actual.put(key, sha);
        reportCheck(freeze, out.resolve(tc.name + "-dim" + dim + ".trace"),
            tc.name, tc.seed, dim, sha, expected.get(key), key);
      }
    String ver = game.is125() ? "terrain-trace 2" : "terrain-trace 1";
    finishSuite(freeze, digestsFile,
        "# Frozen worldgen targeted " + ver + " SHA-256 digests (name dimension sha256)",
        expected, actual);
    return actual.size();
  }

  private void reportCheck(boolean freeze, Path trace, String name, long seed, int dim, String sha,
      String want, String key) throws Exception {
    checked.put(name + ".dim" + dim, sha);
    if (freeze) {
      System.out.println("  froze " + name + " (seed=" + seed + ", dim=" + dim
          + "): 4 processes MATCH, sha256 " + sha);
      return;
    }
    TerrainProcess.require(want != null, "missing frozen digest for " + key);
    if (want.equals(sha)) {
      System.out.println("  " + name + " (seed=" + seed + ", dim=" + dim
          + "): " + VerifyMode.agreement("4 processes MATCH") + ", frozen sha256 " + sha);
      return;
    }
    String kind = "PAYLOAD_DIFF"; // every trace still runs; the run fails after the last one
    for (String major : new String[] {"8", "21"}) // a frozen header of the other JDK is R1 of the cross-JDK matrix
      if (want.equals(HexDigest.sha256Hex(TwinJava.normalizeJdkHeader(Files.readString(trace,
          StandardCharsets.UTF_8), major).getBytes(StandardCharsets.UTF_8))))
        kind = "HEADER_ONLY";
    System.out.println("  " + name + " (seed=" + seed + ", dim=" + dim + "): 4 processes MATCH, "
        + "jdk" + twin.major() + " sha256 " + sha + ", frozen " + want + " [" + kind + "]");
    customDiffs.add(key + ":" + kind);
    differ.put(key, want);
  }

  private void finishSuite(boolean freeze, Path digestsFile, String header,
      Map<String, String> expected, Map<String, String> actual) throws Exception {
    if (freeze) { // a frozen file keeps its own header line
      List<String> old = Files.isRegularFile(digestsFile) ? Files.readAllLines(digestsFile) : List.of();
      TerrainSeeds.writeDigests(digestsFile, !old.isEmpty() && old.get(0).startsWith("#") ? old.get(0) : header,
          actual);
      System.out.println("  wrote " + actual.size() + " digests to "
          + root.relativize(digestsFile));
    } else {
      TerrainProcess.require(expected.size() == actual.size(),
          "extra unexpected entries in " + root.relativize(digestsFile));
    }
  }

  private void runGenerated(TerrainGameVersion game, TerrainTwinExec exec, int count)
      throws Exception {
    List<TerrainSeeds.SeedEntry> generated = TerrainSeeds.generate(count);
    System.out.println("terrain oracle [" + game.id + "]: generated " + count
        + " seeds from master seed " + TerrainSeeds.MASTER_SEED);
    for (TerrainSeeds.SeedEntry entry : generated)
      for (int dim : game.dimensions) {
        String sha = exec.agreeRegion(entry.name, entry.seed, "DEFAULT", dim,
            TerrainSeeds.DEFAULT_REGION, TerrainSeeds.DEFAULT_LOAD, false, false);
        System.out.println("  " + entry.name + " (seed=" + entry.seed
            + ", dim=" + dim + "): 4 processes MATCH, sha256 " + sha);
      }
  }
}
