import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * Runs every save-format oracle case across 4 isolated JVM processes (2 mapped + 2 official),
 * verifies 4-way byte-identical digests and schemas, and freezes or checks committed evidence.
 */
public final class SavesRunner {
  private static final List<String> ALL_CASES = List.of(
      "fresh-world", "scripted-world", "roundtrip-reload", "autosave-unload-reload");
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
    if (!ALL_CASES.contains(command)) {
      throw new IllegalArgumentException(
          "usage: SavesOracle verify|freeze|" + String.join("|", ALL_CASES));
    }
    if (command.equals("roundtrip-reload")) {
      CaseOutcome scripted = runCase("scripted-world", false);
      CaseOutcome reload = runCase("roundtrip-reload", true);
      String diff = SavesEvidence.agreeRoundTripDiff(scripted.snapshots(), reload.snapshots());
      System.out.println("  roundtrip-reload: 4 processes MATCH, digest sha256 "
          + SavesEvidence.sha256(reload.digestText()));
      System.out.println("  roundtrip-diff sha256 " + SavesEvidence.sha256(diff));
      return;
    }
    CaseOutcome outcome = runCase(command, false);
    System.out.println("  " + command + ": 4 processes MATCH, digest sha256 "
        + SavesEvidence.sha256(outcome.digestText()));
  }

  private void runAllAndCheck(boolean freeze) throws Exception {
    Map<String, CaseOutcome> outcomes = new TreeMap<>();
    Map<String, String> digests = new TreeMap<>();
    SchemaCollector[] mergedSchemas = new SchemaCollector[4];
    for (int index = 0; index < 4; index++) {
      mergedSchemas[index] = new SchemaCollector();
    }
    for (String caseName : ALL_CASES) {
      CaseOutcome outcome = runCase(caseName, caseName.equals("roundtrip-reload"));
      outcomes.put(caseName, outcome);
      digests.put(caseName, outcome.digestText());
      for (int index = 0; index < 4; index++) {
        mergedSchemas[index].mergeFrom(outcome.snapshots().get(index).schemas());
      }
    }
    Map<String, String> agreedSchemas = SavesEvidence.agreeSchemas("merged", mergedSchemas);
    String roundTripDiff = SavesEvidence.agreeRoundTripDiff(
        outcomes.get("scripted-world").snapshots(),
        outcomes.get("roundtrip-reload").snapshots());
    if (freeze) {
      SavesEvidence.freeze(root, evidenceDir, ALL_CASES, digests, roundTripDiff, agreedSchemas);
    } else {
      SavesEvidence.verify(evidenceDir, ALL_CASES, digests, roundTripDiff, agreedSchemas);
    }
  }

  private record CaseOutcome(String caseName, String digestText,
      List<WorldDigest.WorldSnapshot> snapshots) {
  }

  private CaseOutcome runCase(String caseName, boolean seedFromScripted) throws Exception {
    List<Path> runDirs = new ArrayList<>(4);
    List<Path> logs = new ArrayList<>(4);
    List<Process> processes = new ArrayList<>(4);
    for (String twin : TWINS) {
      for (int run = 1; run <= 2; run++) {
        String tag = caseName + "-" + twin + "-" + run;
        Path runDir = out.resolve("runs").resolve(tag);
        SavesEvidence.deleteTree(runDir);
        Files.createDirectories(runDir);
        if (seedFromScripted) {
          Path sourceWorld = out.resolve("runs")
              .resolve("scripted-world-" + twin + "-" + run).resolve("world");
          SavesEvidence.copyTree(sourceWorld, runDir.resolve("world"));
        }
        Path log = out.resolve("logs").resolve(tag + ".log");
        Files.createDirectories(log.getParent());
        runDirs.add(runDir);
        logs.add(log);
        processes.add(launch(twin, caseName, runDir, log));
      }
    }
    awaitAll(processes, logs);
    List<WorldDigest.WorldSnapshot> snapshots = new ArrayList<>(4);
    SchemaCollector[] perRunSchemas = new SchemaCollector[4];
    for (int index = 0; index < 4; index++) {
      WorldDigest.WorldSnapshot snap = WorldDigest.inspect(caseName,
          runDirs.get(index).resolve("world"));
      snapshots.add(snap);
      perRunSchemas[index] = snap.schemas();
    }
    String baseline = snapshots.get(0).digestText();
    for (int index = 1; index < 4; index++) {
      String other = snapshots.get(index).digestText();
      if (!baseline.equals(other)) {
        throw new IllegalStateException(caseName + " digest mismatch between run 0 and run "
            + index + ": " + SavesEvidence.firstDifference(baseline, other));
      }
    }
    SavesEvidence.agreeSchemas(caseName, perRunSchemas);
    Files.writeString(out.resolve(caseName + ".digest"), baseline, StandardCharsets.UTF_8);
    return new CaseOutcome(caseName, baseline, snapshots);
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
    return new ProcessBuilder(command).directory(runDir.toFile())
        .redirectErrorStream(true).redirectOutput(log.toFile()).start();
  }

  private static String javaTool(String name) {
    return Path.of(System.getProperty("java.home")).resolve("bin").resolve(name).toString();
  }
}
