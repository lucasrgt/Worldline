import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Selects frozen inputs or staged lighting scripts for lighting verification and sensitivity. */
final class ServerLockstepSensitivity {
  private static final String LIGHTING_DIR = "evidence/b1.7.3/vanilla/lighting";

  interface Arm {
    void launch(String side, Path script, Path dir, List<String> options) throws Exception;
  }

  static Path lightScript(Path root) {
    return root.resolve(LIGHTING_DIR + "/light-pair.script");
  }

  static List<Path> lightingScripts(Path root) throws IOException {
    Path dir = VerifyMode.evidence(root.resolve(LIGHTING_DIR));
    try (Stream<Path> files = Files.list(dir)) {
      List<Path> scripts = files.filter(path -> path.toString().endsWith(".script")).sorted().toList();
      if (scripts.isEmpty()) throw new IllegalStateException("no lighting scripts under " + LIGHTING_DIR);
      return scripts;
    }
  }

  static void runLighting(ServerLockstep server, Path root, Path out, ServerLockstepGame game,
      Path classes, String selector) throws Exception {
    boolean freeze = selector.startsWith("freeze");
    List<Path> scripts = lightingScripts(root);
    String entry = "vanilla/lighting";
    if (freeze && !ServerLockstepCoverage.enabled() && server.twin().recordsEvidence())
      server.proof = FreezeProof.load(root, VerifyReceipt.receipts(root, entry), List.of("artifacts",
          "tools/harness/lockstep/" + game.mappedSources), server.twin().version());
    List<String> failures = new ArrayList<>();
    try {
      for (Path script : scripts)
        try {
          System.out.print(server.evidence(classes, script, freeze));
        } catch (Exception error) {
          failures.add(error.getMessage());
        }
    } finally {
      ObservedHashes.write(root, entry, selector, server.twin().version(), server.checked, server.differ);
    }
    if (!failures.isEmpty()) throw new IllegalStateException(String.join("; ", failures));
    String proofs = server.confirmed.isEmpty() ? "" : " (" + (server.checked.size() - server.confirmed.size())
        + " run 4/4, " + server.confirmed.size() + " confirmed against their 4/4 run)";
    if (server.twin().recordsEvidence())
      VerifyReceipt.write(root, entry, selector, "4/4 MATCH" + proofs, server.checked, server.confirmed);
    if (ServerLockstepCoverage.enabled())
      ServerLockstepCoverage.aggregate(root, out, scripts.stream().map(ServerLockstep::stem).toList(),
          game, out.resolve("coverage/lighting-coverage.tsv"));
  }

  /** A script line "observe-light-updates 1" turns on the agent's light probe. */
  static boolean observesLight(Path script) throws IOException {
    return Files.readAllLines(script).stream().map(String::trim).anyMatch(s -> s.matches("observe-light-updates +1"));
  }

  static void run(ServerLockstep server, Path root, ServerLockstepGame game, Path classes, String selector)
      throws Exception {
    run(root, game, selector, (side, script, dir, options) -> {
      Path trace = dir.resolve("observation"), world = Files.createDirectory(dir.resolve("world"));
      Process child = server.launch(classes, side, script, trace, world, options, List.of(), null, Map.of());
      ServerLockstepProcesses.finish(List.of(child), List.of(trace), 0);
    });
  }

  static void run(Path root, ServerLockstepGame game, String selector, Arm arm) throws Exception {
    String name = SensitivityRun.caseName(selector);
    if (name.equals("light-profile")) {
      Path dir = SensitivityRun.directory(), script = dir.resolve("observed.script");
      Path official = Files.createDirectory(dir.resolve("official"));
      arm.launch("official", script, official, List.of());
      String sha = ServerLockstepProcesses.sha(official.resolve("observation"));
      SensitivityRun.pair(game.mappedBin(root),
          (output, options) -> arm.launch("mapped", script, output, options), sha);
    } else {
      Path script = name.equals("light-pair") ? lightScript(root) : game.evidence(root).resolve(name + ".script");
      SensitivityRun.pair(game.mappedBin(root), (output, options) -> arm.launch("mapped", script, output, options));
    }
  }

  private ServerLockstepSensitivity() {}
}
