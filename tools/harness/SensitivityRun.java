import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Private mapped-twin launches for the sensitivity command. Outputs stay in a fresh diagnostic directory. */
final class SensitivityRun {
  interface Arm {
    void run(Path directory, List<String> options) throws Exception;
  }

  static String caseName(String selector) {
    String name = selector.substring("sensitivity-".length());
    if (!name.matches("[a-z0-9-]+"))
      throw new IllegalArgumentException("invalid sensitivity case: " + name);
    return name;
  }

  static Path directory() throws Exception {
    Path base = Path.of(System.getenv("WORLDLINE_SENSITIVITY_DIR")).toRealPath();
    for (String root : List.of(".worldline/sensitivity", "local/reports/sensitivity-atlas")) {
      Path dir = Path.of(root);
      if (Files.isDirectory(dir)) {
        Path runs = dir.toRealPath();
        if (base.startsWith(runs) && !base.equals(runs)) return base;
      }
    }
    throw new IllegalArgumentException("run sensitivity through tools/harness/sensitivity/run.py");
  }

  static void pair(Path mapped, Arm launch) throws Exception {
    pair(mapped, launch, System.getenv("WORLDLINE_SENSITIVITY_SHA256"));
  }

  static void pair(Path mapped, Arm launch, String expected) throws Exception {
    Path base = directory();
    String mutation = System.getenv("WORLDLINE_SENSITIVITY_MUTANT");
    if (expected == null || !expected.matches("[a-f0-9]{64}"))
      throw new IllegalArgumentException("missing expected hash of frozen observation");
    for (String arm : List.of("control", "candidate")) {
      Path dir = Files.createDirectory(base.resolve(arm));
      List<String> args = arm.equals("control") ? List.of() : List.of(
          "-Dsensitivity.mapped=" + mapped.toRealPath(), "-Xbootclasspath/a:" + base.resolve("hooks.jar"),
          "-javaagent:" + base.resolve("lockstep-agent.jar") + "=sensitivity:" + mutation);
      launch.run(dir, args);
      String hash = HexDigest.sha256Hex(Files.readAllBytes(dir.resolve("observation")));
      if (arm.equals("control") && !expected.equals(hash))
        return;
    }
  }

  private SensitivityRun() {}
}
