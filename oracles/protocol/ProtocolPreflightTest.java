import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** Proves the protocol preflight accepts the current layout and names each kind of broken row. */
public final class ProtocolPreflightTest {
  private static final String ROW = "m1-fixture";
  private static final String INPUTS =
      "games/b1.7.3/adapters/server/src/main/java,playtest/await/src/main/java";

  private ProtocolPreflightTest() {
  }

  public static void main(String[] arguments) throws Exception {
    NativeDifferentialCapture.selfTest();
    Path root = Files.createTempDirectory("worldline-preflight-");
    try {
      for (String source : List.of("games/b1.7.3/adapters/server/src/main/java/A.java",
          "playtest/await/src/main/java/B.java", ProtocolRowKeys.SCENARIOS + ROW + "/src/C.java"))
        write(root.resolve(source), "final class X { }\n");
      write(root.resolve("oracles/protocol/runners/DataDrivenCycle.java"), "final class DataDrivenCycle { }\n");
      write(root.resolve("games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties"), "local.path=x\n");
      require(problems(root, "").isEmpty(), "the current layout was rejected: " + problems(root, ""));
      require(fails(root, "cycle.inputs=adapters/b173-server/src/main/java\n", "invalid cycle inputs"),
          "an old-layout cycle input was accepted");
      require(fails(root, "cycle.inputs=games/../adapters/server/src/main/java\n", "invalid cycle inputs"),
          "a cycle input that escapes games/ was accepted");
      require(problems(root, "cycle.inputs=platform/gone/src/main/java\n").toString()
          .contains("no Java sources under platform/gone/src/main/java"), "a missing cycle input was accepted");
      require(problems(root, "stationapi.path=adapters/stationapi\n").toString()
          .contains("pre-restructure path: adapters/stationapi"), "an old-layout path was accepted");
      require(problems(root, "qualification.semantic-map=evidence/gone/MAP.md\n").toString()
          .contains("missing path: evidence/gone/MAP.md"), "a missing descriptor path was accepted");
      require(problems(root, "cycle.runtime.products=api,gone\n").toString()
          .contains("unknown product module gone"), "an unknown product module was accepted");
    } finally {
      SafeTreeDelete.delete(root);
    }
    System.out.println("  protocol preflight self-test: passed");
  }

  /** The preflight problems of the fixture row with {@code override} lines replacing its defaults. */
  private static List<String> problems(Path root, String override) throws Exception {
    StringBuilder text = new StringBuilder();
    for (String line : List.of("id=" + ROW, "runner.source=oracles/protocol/runners/DataDrivenCycle.java",
        "cycle.schema=1", "cycle.main=worldline.smoke.Fixture",
        "cycle.artifact=games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties",
        "cycle.trace.prefix=WORLDLINE_F_TRACE=", "cycle.signature.prefix=WORLDLINE_F_SIGNATURE=",
        "cycle.signal.prefix=WORLDLINE_F=", "cycle.args=seed", "seed=1", "cycle.inputs=" + INPUTS,
        "cycle.compile.products=api", "cycle.runtime.products=api"))
      if (!override.contains(line.substring(0, line.indexOf('=') + 1))) text.append(line).append('\n');
    write(root.resolve(ProtocolRowKeys.SMOKES + ROW + "/smoke.properties"), text + override);
    return ProtocolPreflight.row(root, new ProtocolCandidateRun(root), ROW, Set.of("api", "testapi"));
  }

  private static boolean fails(Path root, String override, String message) throws Exception {
    try {
      problems(root, override);
      return false;
    } catch (IllegalStateException expected) {
      return expected.getMessage().contains(message);
    }
  }

  private static void write(Path path, String text) throws Exception {
    Files.createDirectories(path.getParent());
    Files.writeString(path, text, StandardCharsets.UTF_8);
  }

  private static void require(boolean value, String message) {
    if (!value) throw new IllegalStateException(message);
  }
}
