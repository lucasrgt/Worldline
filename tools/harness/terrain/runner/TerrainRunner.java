import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Orchestrates the terrain generation oracle across two twins (mapped RetroMCP server and
 * untouched official Beta 1.7.3 server JAR), running each twin twice (4 separate JVM processes
 * total) and requiring all four {@code terrain-trace 1} files to be byte-identical.
 */
public final class TerrainRunner {
  private static final String EVIDENCE = "tools/harness/terrain/evidence";
  private static final String[] TWINS = {"mapped", "official"};
  private static final int[] DIMENSIONS = {0, -1};
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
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
        "usage: verify | freeze | generate-N | run SEED DIM | check-m111");
    Files.createDirectories(out);
    JarInfo jar = verifyOfficialJar();
    Path classes = buildTwins(jar.path());
    String cmd = args[0];
    if ("verify".equals(cmd) || "freeze".equals(cmd)) {
      runEvidence(classes, jar, "freeze".equals(cmd));
    } else if (cmd.startsWith("generate-")) {
      int count = Integer.parseInt(cmd.substring("generate-".length()));
      runGenerated(classes, jar, count);
    } else if ("run".equals(cmd)) {
      TerrainProcess.require(args.length == 3, "usage: run SEED DIM");
      long seed = Long.parseLong(args[1]);
      int dim = Integer.parseInt(args[2]);
      String sha = agree(classes, jar, "adhoc-" + seed, seed, dim,
          TerrainSeeds.DEFAULT_REGION, TerrainSeeds.DEFAULT_LOAD, false);
      System.out.println("terrain oracle: seed=" + seed + " dim=" + dim
          + " 4 processes MATCH, sha256 " + sha);
    } else if ("check-m111".equals(cmd)) {
      runM111Check(classes, jar);
    } else {
      throw new IllegalArgumentException("unknown command: " + cmd);
    }
  }

  private void runEvidence(Path classes, JarInfo jar, boolean freeze) throws Exception {
    Path evidenceDir = root.resolve(EVIDENCE);
    TerrainSeeds.SeedPlan plan = TerrainSeeds.readSeeds(evidenceDir.resolve("seeds.txt"));
    Path digestsFile = evidenceDir.resolve("digests.sha256");
    Map<String, String> expected = freeze ? new LinkedHashMap<>()
        : TerrainSeeds.readDigests(digestsFile);
    Map<String, String> actual = new LinkedHashMap<>();
    for (TerrainSeeds.SeedEntry entry : plan.seeds())
      for (int dim : DIMENSIONS) {
        String key = entry.name() + ":" + dim;
        boolean m111 = "m111".equals(entry.name()) && dim == 0;
        String sha = agree(classes, jar, entry.name(), entry.seed(), dim,
            plan.region(), plan.load(), m111);
        actual.put(key, sha);
        if (freeze) {
          System.out.println("  froze " + entry.name() + " (seed=" + entry.seed()
              + ", dim=" + dim + "): 4 processes MATCH, sha256 " + sha);
        } else {
          String want = expected.get(key);
          TerrainProcess.require(want != null, "missing frozen digest for " + key);
          TerrainProcess.require(want.equals(sha),
              key + " diverged from frozen sha256 " + want + ": " + sha);
          System.out.println("  " + entry.name() + " (seed=" + entry.seed()
              + ", dim=" + dim + "): 4 processes MATCH, frozen sha256 " + sha);
        }
        if (m111)
          TerrainCrossCheck.verify(root, out.resolve("m111-dim0-official-1.trace.log"));
      }
    if (freeze) {
      TerrainSeeds.writeDigests(digestsFile, actual);
      System.out.println("terrain oracle: froze " + actual.size()
          + " traces to " + root.relativize(digestsFile));
    } else {
      TerrainProcess.require(expected.size() == actual.size(),
          "extra unexpected entries in " + root.relativize(digestsFile));
      System.out.println("terrain oracle: verified " + actual.size()
          + " traces (" + (actual.size() * 4) + " processes), ALL MATCH");
    }
  }

  private void runGenerated(Path classes, JarInfo jar, int count) throws Exception {
    List<TerrainSeeds.SeedEntry> generated = TerrainSeeds.generate(count);
    System.out.println("terrain oracle: generated " + count
        + " seeds from master seed " + TerrainSeeds.MASTER_SEED);
    for (TerrainSeeds.SeedEntry entry : generated)
      for (int dim : DIMENSIONS) {
        String sha = agree(classes, jar, entry.name(), entry.seed(), dim,
            TerrainSeeds.DEFAULT_REGION, TerrainSeeds.DEFAULT_LOAD, false);
        System.out.println("  " + entry.name() + " (seed=" + entry.seed()
            + ", dim=" + dim + "): 4 processes MATCH, sha256 " + sha);
      }
  }

  private void runM111Check(Path classes, JarInfo jar) throws Exception {
    String sha = agree(classes, jar, "m111-check", 17320110707L, 0,
        TerrainSeeds.DEFAULT_REGION, TerrainSeeds.DEFAULT_LOAD, true);
    System.out.println("  m111-check (seed=17320110707, dim=0): 4 processes MATCH, sha256 " + sha);
    TerrainCrossCheck.verify(root, out.resolve("m111-check-dim0-official-1.trace.log"));
  }

  private String agree(Path classes, JarInfo jar, String name, long seed, int dim,
      int[] region, int[] load, boolean metrics) throws Exception {
    String tag = name + "-dim" + dim;
    List<Path> traces = new ArrayList<>(4);
    for (String twin : TWINS) {
      List<Process> batch = new ArrayList<>(2);
      List<Path> batchTraces = new ArrayList<>(2);
      for (int run = 1; run <= 2; run++) {
        Path world = out.resolve("runs/" + tag + "-" + twin + "-" + run);
        TerrainProcess.deleteTree(world);
        Files.createDirectories(world);
        Path trace = out.resolve(tag + "-" + twin + "-" + run + ".trace");
        traces.add(trace);
        batchTraces.add(trace);
        boolean cov = TerrainCoverage.enabled() && "official".equals(twin) && run == 1;
        List<String> agent = cov ? TerrainCoverage.agentOptions(root, out, tag) : List.of();
        batch.add(launch(classes, jar, twin, seed, dim, region, load, trace, world, agent, metrics));
      }
      for (int i = 0; i < batch.size(); i++) {
        Process process = batch.get(i);
        if (!process.waitFor(600, TimeUnit.SECONDS)) {
          batch.forEach(TerrainProcess::destroyTree);
          throw new IllegalStateException("terrain twin timed out: " + batchTraces.get(i));
        }
        TerrainProcess.require(process.exitValue() == 0,
            "terrain twin failed (see " + batchTraces.get(i) + ".log)");
      }
    }
    for (int i = 1; i < traces.size(); i++)
      TerrainProcess.require(Files.mismatch(traces.get(0), traces.get(i)) == -1,
          "terrain traces differ: " + traces.get(0) + " vs " + traces.get(i)
              + " (first diff " + firstDiff(traces.get(0), traces.get(i)) + ")");
    Files.copy(traces.get(0), out.resolve(tag + ".trace"), StandardCopyOption.REPLACE_EXISTING);
    if (TerrainCoverage.enabled())
      TerrainCoverage.report(root, out, tag, jar.path());
    return HexDigest.sha256Hex(Files.readAllBytes(traces.get(0)));
  }

  private Process launch(Path classes, JarInfo jar, String twin, long seed, int dim,
      int[] region, int[] load, Path trace, Path world, List<String> agent, boolean metrics)
      throws IOException {
    Path mappedBin = root.resolve("local/workspaces/b1.7.3/minecraft_server/bin");
    String sep = java.io.File.pathSeparator;
    String gameCp = "mapped".equals(twin)
        ? mappedBin + sep + classes.resolve("resources") : jar.path().toString();
    String main = "mapped".equals(twin) ? "MappedTerrainMain" : "OfficialTerrainMain";
    List<String> cmd = new ArrayList<>(List.of(TerrainProcess.javaTool("java"), "-Xmx1g",
        "--add-exports", ASM + "=ALL-UNNAMED", "--add-exports", ASM + ".tree=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED", "-Djava.awt.headless=true"));
    cmd.addAll(agent);
    cmd.addAll(List.of("-cp", classes.resolve("launcher").toString(), "TerrainLauncher",
        classes.resolve(twin) + sep + gameCp, main, Long.toString(seed), Integer.toString(dim),
        Integer.toString(region[0]), Integer.toString(region[1]),
        Integer.toString(region[2]), Integer.toString(region[3]),
        Integer.toString(load[0]), Integer.toString(load[1]),
        Integer.toString(load[2]), Integer.toString(load[3]),
        jar.sha256(), trace.toString(), world.toString()));
    if (metrics)
      cmd.add("--m111-metrics");
    Path log = trace.resolveSibling(trace.getFileName() + ".log");
    return new ProcessBuilder(cmd).directory(world.toFile()).redirectErrorStream(true)
        .redirectOutput(log.toFile()).start();
  }

  private Path buildTwins(Path officialJar) throws Exception {
    Path classes = out.resolve("classes");
    Path terrain = root.resolve("tools/harness/terrain");
    Path mappedBin = root.resolve("local/workspaces/b1.7.3/minecraft_server/bin");
    TerrainProcess.require(Files.isRegularFile(mappedBin.resolve("net/minecraft/src/World.class")),
        "mapped server classes missing under " + root.relativize(mappedBin));
    for (String sub : List.of("launcher", "mapped", "official", "resources"))
      TerrainProcess.deleteTree(classes.resolve(sub));
    javac(classes.resolve("launcher"), null,
        TerrainProcess.javaSources(terrain.resolve("launcher")), true);
    List<Path> common = TerrainProcess.javaSources(terrain.resolve("common"));
    common.add(root.resolve("tools/harness/HexDigest.java"));
    List<Path> mappedSrc = new ArrayList<>(common);
    mappedSrc.addAll(TerrainProcess.javaSources(terrain.resolve("mapped")));
    javac(classes.resolve("mapped"), mappedBin, mappedSrc, false);
    List<Path> officialSrc = new ArrayList<>(common);
    officialSrc.addAll(TerrainProcess.javaSources(terrain.resolve("official")));
    javac(classes.resolve("official"), officialJar, officialSrc, false);
    extractResources(officialJar, classes.resolve("resources"));
    return classes;
  }

  private void javac(Path output, Path classpath, List<Path> sources, boolean asm)
      throws Exception {
    Files.createDirectories(output);
    List<String> cmd = new ArrayList<>(List.of(TerrainProcess.javaTool("javac"),
        "-encoding", "UTF-8", "-Xlint:all", "-Werror", "-d", output.toString()));
    if (asm)
      cmd.addAll(List.of("--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED"));
    else
      cmd.addAll(List.of("--release", "21", "-cp", classpath.toString()));
    sources.forEach(s -> cmd.add(s.toString()));
    TerrainProcess.runCapture(root, cmd, 180);
  }

  private static void extractResources(Path jar, Path output) throws IOException {
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        String name = entry.getName();
        if (entry.isDirectory() || name.endsWith(".class")
            || name.startsWith("META-INF/") || name.contains(".."))
          continue;
        Path target = output.resolve(name);
        Files.createDirectories(target.getParent());
        Files.write(target, zip.readAllBytes());
      }
    }
  }

  private JarInfo verifyOfficialJar() throws Exception {
    Properties desc = new Properties();
    try (InputStream in = Files.newInputStream(
        root.resolve("artifacts/minecraft-b1.7.3-server.properties"))) {
      desc.load(in);
    }
    Path jar = root.resolve(desc.getProperty("local.path"));
    TerrainProcess.require(Files.isRegularFile(jar), "official server JAR missing: " + jar);
    String sha = HexDigest.sha256Hex(Files.readAllBytes(jar));
    String expected = desc.getProperty("expected.sha256");
    TerrainProcess.require(sha.equals(expected),
        "official server JAR sha256 mismatch: expected " + expected + ", got " + sha);
    return new JarInfo(jar, sha);
  }

  private static String firstDiff(Path left, Path right) throws IOException {
    List<String> a = Files.readAllLines(left, StandardCharsets.UTF_8);
    List<String> b = Files.readAllLines(right, StandardCharsets.UTF_8);
    for (int i = 0; i < Math.min(a.size(), b.size()); i++)
      if (!a.get(i).equals(b.get(i)))
        return "line " + (i + 1) + ": " + a.get(i) + " | " + b.get(i);
    return "line " + (Math.min(a.size(), b.size()) + 1) + ": length";
  }

  private record JarInfo(Path path, String sha256) {
  }
}
