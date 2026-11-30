import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * Runs every save-format oracle case across 4 isolated JVM processes (2 mapped + 2 official,
 * launched in sequential pairs of 2 to cap host memory), verifies 4-way byte-identical digests
 * and schemas, and freezes or checks committed evidence.
 */
public final class SavesRunner {
  record CaseSpec(String name, String savePath, String seedFrom) {
  }

  private static final List<CaseSpec> ALL_CASES = List.of(
      new CaseSpec("fresh-world", "save-all", null),
      new CaseSpec("fresh-world-stop", "stop", null),
      new CaseSpec("scripted-world", "save-all", null),
      new CaseSpec("scripted-world-stop", "stop", null),
      new CaseSpec("roundtrip-reload", "save-all", "scripted-world"),
      new CaseSpec("roundtrip-reload-stop", "stop", "scripted-world-stop"),
      new CaseSpec("autosave-unload-reload", "autosave", null));
  private static final String[] TWINS = {"mapped", "official"};
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";

  private final Path root;
  private final Path out;
  private final Path classes;
  private final Path officialJar;
  private final Path evidenceDir;

  private SavesRunner(Path root, Path out, Path classes, Path officialJar) {
    this.root = root;
    this.out = out;
    this.classes = classes;
    this.officialJar = officialJar;
    this.evidenceDir = root.resolve("tools/harness/saves/evidence");
  }

  public static void main(String[] arguments) {
    try {
      if (arguments.length != 5) {
        throw new IllegalArgumentException(
            "usage: SavesRunner ROOT OUT CLASSES OFFICIAL_JAR COMMAND");
      }
      new SavesRunner(Path.of(arguments[0]), Path.of(arguments[1]),
          Path.of(arguments[2]), Path.of(arguments[3])).execute(arguments[4]);
    } catch (Exception error) {
      System.err.println("saves oracle failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(String command) throws Exception {
    if (command.equals("verify") || command.equals("freeze")) {
      runAllAndCheck(command.equals("freeze"));
      return;
    }
    CaseSpec spec = findCase(command);
    if (spec == null) {
      List<String> names = ALL_CASES.stream().map(CaseSpec::name).toList();
      throw new IllegalArgumentException(
          "usage: SavesOracle verify|freeze|" + String.join("|", names));
    }
    if (spec.seedFrom() != null) {
      CaseSpec seed = findCase(spec.seedFrom());
      CaseOutcome before = runCase(seed);
      CaseOutcome after = runCase(spec);
      String diff = SavesEvidence.agreeRoundTripDiff(before.snapshots(), after.snapshots());
      System.out.println("  " + spec.name() + " [save-path=" + spec.savePath()
          + "]: 4 processes MATCH, digest sha256 " + SavesEvidence.sha256(after.digestText()));
      System.out.println("  roundtrip-diff sha256 " + SavesEvidence.sha256(diff));
      return;
    }
    CaseOutcome outcome = runCase(spec);
    System.out.println("  " + spec.name() + " [save-path=" + spec.savePath()
        + "]: 4 processes MATCH, digest sha256 " + SavesEvidence.sha256(outcome.digestText()));
  }

  private static CaseSpec findCase(String name) {
    for (CaseSpec spec : ALL_CASES) {
      if (spec.name().equals(name)) {
        return spec;
      }
    }
    return null;
  }

  private void runAllAndCheck(boolean freeze) throws Exception {
    Map<String, CaseOutcome> outcomes = new TreeMap<>();
    Map<String, String> digests = new TreeMap<>();
    SchemaCollector[] mergedSchemas = new SchemaCollector[4];
    for (int index = 0; index < 4; index++) {
      mergedSchemas[index] = new SchemaCollector();
    }
    for (CaseSpec spec : ALL_CASES) {
      CaseOutcome outcome = runCase(spec);
      outcomes.put(spec.name(), outcome);
      digests.put(spec.name(), outcome.digestText());
      for (int index = 0; index < 4; index++) {
        mergedSchemas[index].mergeFrom(outcome.snapshots().get(index).schemas());
      }
    }
    Map<String, String> agreedSchemas = SavesEvidence.agreeSchemas("merged", mergedSchemas);
    Map<String, String> diffs = new LinkedHashMap<>();
    diffs.put("roundtrip-diff.txt", SavesEvidence.agreeRoundTripDiff(
        outcomes.get("scripted-world").snapshots(),
        outcomes.get("roundtrip-reload").snapshots()));
    diffs.put("roundtrip-diff-stop.txt", SavesEvidence.agreeRoundTripDiff(
        outcomes.get("scripted-world-stop").snapshots(),
        outcomes.get("roundtrip-reload-stop").snapshots()));
    if (freeze) {
      SavesEvidence.freeze(root, evidenceDir, ALL_CASES, digests, diffs, agreedSchemas);
    } else {
      SavesEvidence.verify(evidenceDir, ALL_CASES, digests, diffs, agreedSchemas);
    }
  }

  private record CaseOutcome(String caseName, String digestText,
      List<WorldDigest.WorldSnapshot> snapshots) {
  }

  private CaseOutcome runCase(CaseSpec spec) throws Exception {
    List<Path> runDirs = new ArrayList<>(4);
    for (String twin : TWINS) {
      List<Process> batch = new ArrayList<>(2);
      List<Path> batchLogs = new ArrayList<>(2);
      for (int run = 1; run <= 2; run++) {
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
        batch.add(launch(twin, spec.name(), runDir, log));
      }
      awaitAll(batch, batchLogs);
    }
    List<WorldDigest.WorldSnapshot> snapshots = new ArrayList<>(4);
    SchemaCollector[] perRunSchemas = new SchemaCollector[4];
    for (int index = 0; index < 4; index++) {
      WorldDigest.WorldSnapshot snap = WorldDigest.inspect(spec.name(), spec.savePath(),
          runDirs.get(index).resolve("world"));
      snapshots.add(snap);
      perRunSchemas[index] = snap.schemas();
    }
    String baseline = snapshots.get(0).digestText();
    for (int index = 1; index < 4; index++) {
      String other = snapshots.get(index).digestText();
      if (!baseline.equals(other)) {
        throw new IllegalStateException(spec.name() + " digest mismatch between run 0 and run "
            + index + ": " + SavesEvidence.firstDifference(baseline, other));
      }
    }
    SavesEvidence.agreeSchemas(spec.name(), perRunSchemas);
    Files.writeString(out.resolve(spec.name() + ".digest"), baseline, StandardCharsets.UTF_8);
    return new CaseOutcome(spec.name(), baseline, snapshots);
  }

  private static void awaitAll(List<Process> processes, List<Path> logs) throws Exception {
    for (int index = 0; index < processes.size(); index++) {
      Process process = processes.get(index);
      if (!process.waitFor(300, TimeUnit.SECONDS)) {
        processes.forEach(Process::destroyForcibly);
        throw new IllegalStateException("save twin timed out: " + logs.get(index));
      }
      if (process.exitValue() != 0) {
        String output = Files.readString(logs.get(index), StandardCharsets.UTF_8);
        throw new IllegalStateException("save twin failed (exit " + process.exitValue()
            + ", log " + logs.get(index) + "):\n" + output);
      }
    }
  }

  private Process launch(String twin, String caseName, Path runDir, Path log) throws IOException {
    Path mappedBin = root.resolve("local/workspaces/b1.7.3/minecraft_server/bin");
    String gameCp = twin.equals("mapped")
        ? mappedBin + File.pathSeparator + classes.resolve("resources")
        : officialJar.toString();
    String main = twin.equals("mapped") ? "MappedSavesMain" : "OfficialSavesMain";
    List<String> command = List.of(
        javaTool("java"),
        "-Xmx1g",
        "--add-exports", ASM + "=ALL-UNNAMED",
        "--add-exports", ASM + ".tree=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED",
        "-Djava.awt.headless=true",
        "-cp", classes.resolve("launcher").toString(),
        "SavesLauncher",
        classes.resolve(twin) + File.pathSeparator + gameCp,
        main,
        caseName,
        runDir.toString());
    ProcessBuilder builder = new ProcessBuilder(command).directory(runDir.toFile())
        .redirectErrorStream(true).redirectOutput(log.toFile());
    builder.environment().remove("DISPLAY");
    builder.environment().remove("WAYLAND_DISPLAY");
    return builder.start();
  }

  private static String javaTool(String name) {
    return Path.of(System.getProperty("java.home")).resolve("bin").resolve(name).toString();
  }
}
