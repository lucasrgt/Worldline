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

  /** The client case's script: client simulation evidence, its multiplayer cases, else the client seams. */
  static Path script(String selector, Path evidence, Path root, String game) {
    Path script = evidence.resolve(caseName(selector) + ".script");
    Path connect = evidence.resolve("connect").resolve(script.getFileName());
    Path seam = root.resolve("evidence/" + game + "/vanilla/client-seams/" + script.getFileName());
    for (Path found : List.of(script, connect, seam)) if (Files.isRegularFile(found)) return found;
    return script;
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
    throw new IllegalArgumentException("run sensitivity through oracles/harness/sensitivity/run.py");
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
      if (arm.equals("control") && reuse(expected, dir)) continue;
      List<String> args = arm.equals("control") ? List.of() : List.of(
          "-Dsensitivity.mapped=" + mapped.toRealPath(), "-Xbootclasspath/a:" + base.resolve("hooks.jar"),
          "-javaagent:" + base.resolve("lockstep-agent.jar") + "=sensitivity:" + mutation);
      launch.run(dir, args);
      String hash = HexDigest.sha256Hex(Files.readAllBytes(dir.resolve("observation")));
      if (arm.equals("control") && !expected.equals(hash))
        return;
    }
  }

  /**
   * A campaign that already verified this case's control in an earlier run passes that observation
   * in WORLDLINE_SENSITIVITY_CONTROL; it stands in for the control only when it still hashes to the
   * frozen value, so a stale or edited file falls back to a fresh control run.
   */
  static boolean reuse(String expected, Path dir) throws Exception {
    String cached = System.getenv("WORLDLINE_SENSITIVITY_CONTROL");
    if (cached == null || cached.isEmpty() || !Files.isRegularFile(Path.of(cached))) return false;
    byte[] bytes = Files.readAllBytes(Path.of(cached));
    if (!expected.equals(HexDigest.sha256Hex(bytes))) return false;
    Files.write(dir.resolve("observation"), bytes);
    return true;
  }

  private SensitivityRun() {}
}
