import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Selects frozen inputs or a staged lighting script for the mapped-twin sensitivity command. */
final class ServerLockstepSensitivity {
  interface Arm {
    void launch(String twin, Path script, Path dir, List<String> options) throws Exception;
  }

  static Path lightScript(Path root) {
    return root.resolve("evidence/b1.7.3/vanilla/lighting/light-pair.script");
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
