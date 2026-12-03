import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * Runs every save-format oracle case across 4 isolated JVM processes (2 mapped + 2 official,
 * launched in sequential pairs of 2 to cap host memory), verifies 4-way byte-identical digests
 * and schemas, and freezes or checks committed evidence for Beta 1.7.3 and Minecraft 1.2.5.
 */
public final class SavesRunner {
  private static final String[] TWINS = {"mapped", "official"};
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";

  private final Path root;
  private final Path out;
  private final Path classes;
  private final Path officialJar;
  private final SavesGameVersion game;
  private final Path evidenceDir;
  private TwinJava twin;
  private Path[] preRewritten;

  private SavesRunner(Path root, Path out, Path classes, Path officialJar, String gameId) {
    this.root = root;
    this.out = out;
    this.classes = classes;
    this.officialJar = officialJar;
    this.game = SavesGameVersion.of(gameId);
    this.evidenceDir = game.evidenceDir(root);
  }

  public static void main(String[] arguments) {
    try {
      if (arguments.length != 6) {
        throw new IllegalArgumentException(
            "usage: SavesRunner ROOT OUT CLASSES OFFICIAL_JAR GAME COMMAND");
      }
      new SavesRunner(Paths.get(arguments[0]), Paths.get(arguments[1]),
          Paths.get(arguments[2]), Paths.get(arguments[3]), arguments[4]).execute(arguments[5]);
    } catch (Exception error) {
      System.err.println("saves oracle failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(String command) throws Exception {
    VerifyMode.require(command.equals("verify"), command);
    twin = TwinJava.resolve();
    if (command.equals("freeze") && !twin.recordsEvidence()) throw new IllegalStateException(GameJdk.FREEZE);
    if (!twin.isModular()) {
      Path mappedR8 = TwinJava.compileMappedRelease8(root, game.id, classes.resolve("mapped-r8"), false);
      Path preMapped = TwinJava.runPreRewrite(root, classes.resolve("launcher"), List.of(),
          "SavesRewriter", "all", mappedR8, classes.resolve("prerewritten-mapped"),
          nonNull(game.comparableSpec("mapped")), nonNull(game.noopSpec("mapped")));
      Path preOfficial = TwinJava.runPreRewrite(root, classes.resolve("launcher"), List.of(),
          "SavesRewriter", "all", officialJar, classes.resolve("prerewritten-official.jar"),
          nonNull(game.comparableSpec("official")), nonNull(game.noopSpec("official")));
      preRewritten = new Path[] {preMapped, preOfficial};
    }
    if (command.equals("verify") || command.equals("freeze")) {
      runAllAndCheck(command.equals("freeze"));
      return;
    }
    if (command.startsWith("sensitivity-") && !game.is125()) {
      SavesGameVersion.CaseSpec spec = findCase(SensitivityRun.caseName(command));
      if (spec == null)
        throw new IllegalArgumentException("unknown saves case: " + command);
      SensitivityRun.pair(game.mappedBin(root), (dir, options) -> {
        Path run = Files.createDirectory(dir.resolve("run"));
        if (spec.seedFrom() != null) {
          Path seed = Files.createDirectory(dir.resolve("seed"));
          sensitivityLaunch(spec.seedFrom(), seed, dir.resolve("seed.log"), options);
          SavesEvidence.copyTree(seed.resolve("world"), run.resolve("world"));
        }
        sensitivityLaunch(spec.name(), run, dir.resolve("observation.log"),
            spec.seedFrom() == null ? options : List.of());
        var snapshot = WorldDigest.inspect(spec.name(), spec.savePath(), run.resolve("world"), false);
        Files.writeString(dir.resolve("observation"), snapshot.digestText());
      });
      return;
    }
    if (command.equals("coverage")) {
      SavesCoverage.runAll(root, out, officialJar, game, this);
      return;
    }
    SavesGameVersion.CaseSpec spec = findCase(command);
    if (spec == null) {
      List<String> names = new ArrayList<String>();
      for (SavesGameVersion.CaseSpec c : game.cases) {
        names.add(c.name());
      }
      throw new IllegalArgumentException(
          "usage: SavesOracle verify|freeze|coverage|" + String.join("|", names)
              + " [--game b1.7.3|1.2.5]");
    }
    if (spec.seedFrom() != null) {
      SavesGameVersion.CaseSpec seed = findCase(spec.seedFrom());
      CaseOutcome before = runCase(seed);
      CaseOutcome after = runCase(spec);
      String diff = SavesEvidence.agreeRoundTripDiff(before.snapshots, after.snapshots);
      System.out.println("  " + spec.name() + " [save-path=" + spec.savePath()
          + "]: 4 processes MATCH, digest sha256 " + SavesEvidence.sha256(after.digestText));
      System.out.println("  roundtrip-diff sha256 " + SavesEvidence.sha256(diff));
      return;
    }
    CaseOutcome outcome = runCase(spec);
    System.out.println("  " + spec.name() + " [save-path=" + spec.savePath()
        + "]: 4 processes MATCH, digest sha256 " + SavesEvidence.sha256(outcome.digestText));
  }

  private SavesGameVersion.CaseSpec findCase(String name) {
    for (SavesGameVersion.CaseSpec spec : game.cases) {
      if (spec.name().equals(name)) {
        return spec;
      }
    }
    return null;
  }

  private void runAllAndCheck(boolean freeze) throws Exception {
    Map<String, CaseOutcome> outcomes = new TreeMap<String, CaseOutcome>();
    Map<String, String> digests = new TreeMap<String, String>();
    int processes = VerifyMode.count(4);
    SchemaCollector[] mergedSchemas = new SchemaCollector[processes];
    for (int index = 0; index < processes; index++) {
      mergedSchemas[index] = new SchemaCollector(game.is125());
    }
    for (SavesGameVersion.CaseSpec spec : game.cases) {
      CaseOutcome outcome = runCase(spec);
      outcomes.put(spec.name(), outcome);
      digests.put(spec.name(), outcome.digestText);
      for (int index = 0; index < processes; index++) {
        mergedSchemas[index].mergeFrom(outcome.snapshots.get(index).schemas());
      }
    }
    Map<String, String> agreedSchemas = SavesEvidence.agreeSchemas("merged", mergedSchemas);
    Map<String, String> diffs = new LinkedHashMap<String, String>();
    diffs.put("roundtrip-diff.txt", SavesEvidence.agreeRoundTripDiff(
        outcomes.get("scripted-world").snapshots,
        outcomes.get("roundtrip-reload").snapshots));
    diffs.put("roundtrip-diff-stop.txt", SavesEvidence.agreeRoundTripDiff(
        outcomes.get("scripted-world-stop").snapshots,
        outcomes.get("roundtrip-reload-stop").snapshots));
    Path localDir = root.resolve("local/evidence").resolve(game.id).resolve("vanilla/saves");
    Map<String, String> cases = new TreeMap<String, String>();
    for (Map<String, String> group : Arrays.asList(digests, diffs, agreedSchemas)) {
      for (Map.Entry<String, String> entry : group.entrySet()) {
        cases.put(entry.getKey(), SavesEvidence.sha256(entry.getValue()));
      }
    }
    ObservedHashes.write(root, (game.is125() ? "1.2.5/" : "") + "vanilla/saves", freeze ? "freeze" : "verify",
        twin.version(), cases,
        freeze ? Collections.<String, String>emptyMap() : ObservedHashes.differing(cases, name -> Arrays.asList(
            evidenceDir.resolve(name + ".digest"), evidenceDir.resolve(name), evidenceDir.resolve("schemas/" + name)),
            text -> !RoundTripDiffSummary.isSummary(text)));
    if (freeze) SavesEvidence.freeze(root, evidenceDir, localDir, game.cases, digests, diffs, agreedSchemas);
    else SavesEvidence.verify(root, evidenceDir, localDir, game.cases, digests, diffs, agreedSchemas, true); // all
    if (twin.recordsEvidence())
      VerifyReceipt.write(root, (game.is125() ? "1.2.5/" : "") + "vanilla/saves", freeze ? "freeze" : "verify",
          "4/4 MATCH", cases);
  }

  private static final class CaseOutcome {
    final String digestText;
    final List<WorldDigest.WorldSnapshot> snapshots;

    CaseOutcome(String digestText, List<WorldDigest.WorldSnapshot> snapshots) {
      this.digestText = digestText;
      this.snapshots = snapshots;
    }
  }

  private CaseOutcome runCase(SavesGameVersion.CaseSpec spec) throws Exception {
    int maxJobs = savesJobs();
    List<Path> runDirs = new ArrayList<Path>(4);
    for (String twin : VerifyMode.twins(TWINS)) {
      List<Process> batch = new ArrayList<Process>(maxJobs);
      List<Path> batchLogs = new ArrayList<Path>(maxJobs);
      for (int run = 1; run <= VerifyMode.runs(); run++) {
        String tag = spec.name() + "-" + twin + "-" + run;
        Path runDir = out.resolve("runs").resolve(tag);
        SavesEvidence.deleteTree(runDir);
        Files.createDirectories(runDir);
        if (spec.seedFrom() != null) {
          Path sourceWorld = out.resolve("runs")
              .resolve(spec.seedFrom() + "-" + twin + "-" + run).resolve("world");
          SavesEvidence.copyTree(sourceWorld, runDir.resolve("world"));
        }
        Path log = out.resolve("logs").resolve(tag + ".log");
        Files.createDirectories(log.getParent());
        runDirs.add(runDir);
        batchLogs.add(log);
        batch.add(launch(twin, spec.name(), runDir, log, Collections.<String>emptyList()));
        if (batch.size() >= maxJobs) {
          awaitAll(batch, batchLogs);
          batch.clear();
          batchLogs.clear();
        }
      }
      if (!batch.isEmpty()) {
        awaitAll(batch, batchLogs);
      }
    }
    List<WorldDigest.WorldSnapshot> snapshots = new ArrayList<WorldDigest.WorldSnapshot>(4);
    SchemaCollector[] perRunSchemas = new SchemaCollector[runDirs.size()];
    for (int index = 0; index < runDirs.size(); index++) {
      WorldDigest.WorldSnapshot snap = WorldDigest.inspect(spec.name(), spec.savePath(),
          runDirs.get(index).resolve("world"), game.is125());
      snapshots.add(snap);
      perRunSchemas[index] = snap.schemas();
    }
    String baseline = snapshots.get(0).digestText();
    for (int index = 1; index < runDirs.size(); index++) {
      String other = snapshots.get(index).digestText();
      if (!baseline.equals(other)) {
        throw new IllegalStateException(spec.name() + " digest mismatch between run 0 and run "
            + index + ": " + SavesEvidence.firstDifference(baseline, other));
      }
    }
    SavesEvidence.agreeSchemas(spec.name(), perRunSchemas);
    SavesEvidence.writeUtf8(out.resolve(spec.name() + ".digest"), baseline);
    return new CaseOutcome(baseline, snapshots);
  }

  private void sensitivityLaunch(String name, Path world, Path log, List<String> options) throws Exception {
    awaitAll(List.of(launch("mapped", name, world, log, options)), List.of(log));
  }

  static void awaitAll(List<Process> processes, List<Path> logs) throws Exception {
    for (int index = 0; index < processes.size(); index++) {
      Process process = processes.get(index);
      if (!process.waitFor(300, TimeUnit.SECONDS)) {
        for (Process p : processes) {
          p.destroyForcibly();
        }
        throw new IllegalStateException("save twin timed out: " + logs.get(index));
      }
      if (process.exitValue() != 0) {
        String output = SavesEvidence.readUtf8(logs.get(index));
        throw new IllegalStateException("save twin failed (exit " + process.exitValue()
            + ", log " + logs.get(index) + "):\n" + output);
      }
    }
  }

  Process launch(String side, String caseName, Path runDir, Path log, List<String> extraJvmArgs)
      throws IOException {
    String main = game.mainClass(side);
    List<String> command;
    if (twin.isModular()) {
      Path mappedBin = game.mappedBin(root);
      String gameCp = side.equals("mapped")
          ? mappedBin + File.pathSeparator + classes.resolve("resources")
          : officialJar.toString();
      command = new ArrayList<String>(Arrays.asList(
          twin.executable(), "-Xmx1g",
          "--add-exports", ASM + "=ALL-UNNAMED",
          "--add-exports", ASM + ".tree=ALL-UNNAMED",
          "--add-opens", "java.base/java.lang=ALL-UNNAMED",
          "-Djava.awt.headless=true"));
      command.addAll(game.jvmOptions());
      String cmp = game.comparableSpec(side);
      if (cmp != null) {
        command.add("-Dsaves.comparable=" + cmp);
      }
      String noop = game.noopSpec(side);
      if (noop != null) {
        command.add("-Dsaves.noop=" + noop);
      }
      command.addAll(extraJvmArgs);
      command.addAll(Arrays.asList(
          "-cp", classes.resolve("launcher").toString(),
          "SavesLauncher",
          classes.resolve(side) + File.pathSeparator + gameCp,
          main, caseName, runDir.toString()));
    } else {
      String gameCp = side.equals("mapped")
          ? preRewritten[0] + File.pathSeparator + classes.resolve("resources")
          : preRewritten[1].toString();
      command = new ArrayList<String>(Arrays.asList(
          twin.executable(), "-Xmx1g", "-Djava.awt.headless=true"));
      command.addAll(game.jvmOptions());
      command.addAll(extraJvmArgs);
      command.addAll(Arrays.asList(
          "-cp", classes.resolve(side) + File.pathSeparator + gameCp,
          main, caseName, runDir.toString()));
    }
    ProcessBuilder builder = new ProcessBuilder(JvmThroughput.command(command)).directory(runDir.toFile())
        .redirectErrorStream(true).redirectOutput(log.toFile());
    TwinJava.stripDisplay(builder);
    return GameSlots.start(builder, "saves " + log.getFileName());
  }

  private static String nonNull(String s) {
    return s == null ? "" : s;
  }

  private static int savesJobs() {
    String raw = System.getenv("WORLDLINE_SAVES_JOBS");
    if (raw == null || raw.trim().isEmpty()) {
      return 2;
    }
    int parsed = Integer.parseInt(raw.trim());
    return parsed < 1 ? 1 : (parsed > 2 ? 2 : parsed);
  }
}
