import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Selects frozen inputs or a staged lighting script for the mapped-twin sensitivity command. */
final class ServerLockstepSensitivity {
  interface Arm {
    void launch(String side, Path script, Path dir, List<String> options) throws Exception;
  }

  static Path lightScript(Path root) {
    return root.resolve("evidence/b1.7.3/vanilla/lighting/light-pair.script");
  }

  /** A script line "observe-light-updates 1" turns on the agent's light probe. */
  static boolean observesLight(Path script) throws java.io.IOException {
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
