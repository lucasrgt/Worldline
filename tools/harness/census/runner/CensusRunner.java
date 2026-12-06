import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Orchestrates the Beta 1.7.3 entity and item behavioral census across both twins (RetroMCP mapped
 * server and untouched official Beta 1.7.3 server JAR). Runs twin pairs sequentially (at most 2
 * concurrent game JVMs, each capped at -Xmx1g and headless) for 4 processes total, requiring every
 * emitted TSV to be byte-identical across all 4 runs.
 */
public final class CensusRunner {
  private static final String[] TWINS = {"mapped", "official"};
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private final Path root = Path.of("").toAbsolutePath().normalize();
  private final Path out = root.resolve(".worldline/census");
  private final Path censusRoot = root.resolve("behavior/functional-census");
  private TwinJava twin;
  private Path[] preRewritten;

  public static void main(String[] arguments) {
    try {
      new CensusRunner().execute(arguments);
    } catch (Exception error) {
      System.err.println("entity/item census failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(String[] args) throws Exception {
    CensusProcess.require(Runtime.version().feature() == 21,
        "entity/item census is pinned to JDK 21");
    boolean sensitivity = args.length == 1 && args[0].startsWith("sensitivity-");
    CensusProcess.require(args.length == 1
        && ("verify".equals(args[0]) || "freeze".equals(args[0]) || sensitivity),
        "usage: CensusRunner verify|freeze|sensitivity-all");
    boolean freeze = "freeze".equals(args[0]);
    VerifyMode.require(!freeze && !sensitivity, args[0]);
    twin = TwinJava.resolve();
    CensusProcess.require(!freeze || twin.recordsEvidence(), GameJdk.FREEZE);
    Files.createDirectories(out);
    JarInfo jar = verifyOfficialJar();
    Path classes = buildTwins(jar.path());
    if (sensitivity) {
      CensusSensitivity.run(root, args[0], (workDir, outputDir, log, options) ->
          launchTwin(classes, jar, "mapped", workDir, outputDir, log, options));
      return;
    }
    if (!twin.isModular()) {
      Path mappedR8 = TwinJava.compileMappedRelease8(root, "b1.7.3", classes.resolve("mapped-r8"), false);
      Path preMapped = TwinJava.runPreRewrite(root, classes.resolve("launcher"), List.of(),
          "CensusRewriter", "all", mappedR8, classes.resolve("prerewritten-mapped"));
      Path preOfficial = TwinJava.runPreRewrite(root, classes.resolve("launcher"), List.of(),
          "CensusRewriter", "all", jar.path(), classes.resolve("prerewritten-official.jar"));
      preRewritten = new Path[] {preMapped, preOfficial};
    }
    List<Path> runOutputs = runFourProcesses(classes, jar);
    CensusEvidence.agreeAll(runOutputs);
    java.util.Map<String, String> observed = new java.util.TreeMap<>(), differ = new java.util.TreeMap<>();
    for (String rel : CensusEvidence.RELATIVE_FILES) {
      Path frozen = censusRoot.resolve(rel);
      observed.put(rel, HexDigest.sha256Hex(Files.readAllBytes(runOutputs.get(0).resolve(rel))));
      if (!freeze && Files.isRegularFile(frozen) && Files.mismatch(frozen, runOutputs.get(0).resolve(rel)) != -1L)
        differ.put(rel, HexDigest.sha256Hex(Files.readAllBytes(frozen)));
    }
    ObservedHashes.write(root, "census", freeze ? "freeze" : "verify", twin.version(), observed, differ);
    if (freeze) {
      CensusEvidence.freeze(censusRoot, runOutputs.get(0));
      System.out.println("entity/item census: froze "
          + CensusEvidence.RELATIVE_FILES.size()
          + " TSV files (4 processes MATCH, max 2 concurrent JVMs)");
    } else {
      CensusEvidence.verify(censusRoot, runOutputs.get(0), true); // lists every differing file, then fails
      System.out.println("entity/item census: verified "
          + CensusEvidence.RELATIVE_FILES.size()
          + " TSV files (" + VerifyMode.agreement("4 processes MATCH, max 2 concurrent JVMs") + "), ALL MATCH");
    }
  }

  private List<Path> runFourProcesses(Path classes, JarInfo jar) throws Exception {
    List<Path> outputs = new ArrayList<>(4);
    for (String twin : VerifyMode.twins(TWINS)) {
      List<Process> pair = new ArrayList<>(2);
      List<Path> logs = new ArrayList<>(2);
      for (int run = 1; run <= VerifyMode.runs(); run++) {
        String tag = twin + "-" + run;
        Path runDir = out.resolve("runs").resolve(tag);
        CensusProcess.deleteTree(runDir);
        Path outputDir = runDir.resolve("output");
        Path workDir = runDir.resolve("work");
        Files.createDirectories(outputDir);
        Files.createDirectories(workDir);
        Path log = out.resolve("logs").resolve(tag + ".log");
        Files.createDirectories(log.getParent());
        outputs.add(outputDir);
        logs.add(log);
        pair.add(launchTwin(classes, jar, twin, workDir, outputDir, log));
      }
      awaitPair(twin, pair, logs);
    }
    return outputs;
  }

  private static void awaitPair(String twin, List<Process> pair, List<Path> logs)
      throws Exception {
    for (int index = 0; index < pair.size(); index++) {
      Process process = pair.get(index);
      if (!process.waitFor(600, TimeUnit.SECONDS)) {
        pair.forEach(CensusProcess::destroyTree);
        throw new IllegalStateException("census twin timed out: " + twin + "-" + (index + 1));
      }
      if (process.exitValue() != 0) {
        String text = Files.readString(logs.get(index), StandardCharsets.UTF_8);
        throw new IllegalStateException("census twin " + twin + "-" + (index + 1)
            + " failed (exit " + process.exitValue() + "):\n" + text);
      }
    }
  }

  private Process launchTwin(Path classes, JarInfo jar, String side, Path workDir,
      Path outputDir, Path log) throws IOException {
    return launchTwin(classes, jar, side, workDir, outputDir, log, List.of());
  }

  private Process launchTwin(Path classes, JarInfo jar, String side, Path workDir,
      Path outputDir, Path log, List<String> extraJvmArgs) throws IOException {
    String sep = File.pathSeparator;
    String main = "mapped".equals(side) ? "MappedCensusMain" : "OfficialCensusMain";
    List<String> cmd = new ArrayList<>();
    if (twin.isModular()) {
      Path mappedBin = root.resolve("local/workspaces/b1.7.3/minecraft_server/bin");
      String gameCp = "mapped".equals(side)
          ? mappedBin + sep + classes.resolve("resources")
          : jar.path().toString();
      cmd.addAll(List.of(
          twin.executable(),
          "-Xmx1g",
          "--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED",
          "--add-opens", "java.base/java.lang=ALL-UNNAMED",
          "-Djava.awt.headless=true"));
      cmd.addAll(extraJvmArgs);
      cmd.addAll(List.of(
          "-cp", classes.resolve("launcher").toString(),
          "CensusLauncher",
          classes.resolve(side) + sep + gameCp,
          main,
          workDir.toString(),
          outputDir.toString(),
          jar.sha256()));
    } else {
      String gameCp = "mapped".equals(side)
          ? preRewritten[0] + sep + classes.resolve("resources")
          : preRewritten[1].toString();
      cmd.addAll(List.of(
          twin.executable(),
          "-Xmx1g",
          "-Djava.awt.headless=true"));
      cmd.addAll(extraJvmArgs);
      cmd.addAll(List.of(
          "-cp", classes.resolve(side) + sep + gameCp,
          main,
          workDir.toString(),
          outputDir.toString(),
          jar.sha256()));
    }
    return CensusProcess.startHeadless(workDir, cmd, log);
  }

  private Path buildTwins(Path officialJar) throws Exception {
    Path classes = out.resolve("classes");
    Path censusDir = root.resolve("tools/harness/census");
    Path mappedBin = root.resolve("local/workspaces/b1.7.3/minecraft_server/bin");
    CensusProcess.require(Files.isRegularFile(mappedBin.resolve("net/minecraft/src/World.class")),
        "mapped server classes missing under " + root.relativize(mappedBin));
    for (String sub : List.of("launcher", "mapped", "official", "resources")) {
      CensusProcess.deleteTree(classes.resolve(sub));
    }
    javac(classes.resolve("launcher"), null,
        CensusProcess.javaSources(censusDir.resolve("launcher")), true);
    List<Path> common = CensusProcess.javaSources(censusDir.resolve("common"));
    common.add(root.resolve("oracles/harness/HexDigest.java"));
    List<Path> mappedSrc = new ArrayList<>(common);
    mappedSrc.addAll(CensusProcess.javaSources(censusDir.resolve("mapped")));
    javac(classes.resolve("mapped"), mappedBin, mappedSrc, false);
    List<Path> officialSrc = new ArrayList<>(common);
    officialSrc.addAll(CensusProcess.javaSources(censusDir.resolve("official")));
    javac(classes.resolve("official"), officialJar, officialSrc, false);
    extractResources(officialJar, classes.resolve("resources"));
    return classes;
  }

  private void javac(Path output, Path classpath, List<Path> sources, boolean asm)
      throws Exception {
    Files.createDirectories(output);
    List<String> cmd = new ArrayList<>(List.of(
        CensusProcess.javaTool("javac"), "-J-Xmx1g", "-encoding", "UTF-8",
        "-Xlint:all,-options", "-Werror", "-d", output.toString()));
    if (asm) {
      cmd.addAll(List.of("--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED"));
    } else {
      cmd.addAll(List.of("--release", "8", "-cp", classpath.toString()));
    }
    sources.forEach(s -> cmd.add(s.toString()));
    CensusProcess.runCapture(root, cmd, 180);
  }

  private static void extractResources(Path jar, Path output) throws IOException {
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        String name = entry.getName();
        if (entry.isDirectory() || name.endsWith(".class")
            || name.startsWith("META-INF/") || name.contains("..")) {
          continue;
        }
        Path target = output.resolve(name);
        Files.createDirectories(target.getParent());
        Files.write(target, zip.readAllBytes());
      }
    }
  }

  private JarInfo verifyOfficialJar() throws Exception {
    Properties desc = new Properties();
    try (InputStream in = Files.newInputStream(
        root.resolve("games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties"))) {
      desc.load(in);
    }
    Path jar = root.resolve(desc.getProperty("local.path"));
    CensusProcess.require(Files.isRegularFile(jar), "official server JAR missing: " + jar);
    String sha = HexDigest.sha256Hex(Files.readAllBytes(jar));
    String expected = desc.getProperty("expected.sha256");
    CensusProcess.require(sha.equals(expected),
        "official server JAR sha256 mismatch: expected " + expected + ", got " + sha);
    return new JarInfo(jar, sha);
  }

  private record JarInfo(Path path, String sha256) {
  }
}
