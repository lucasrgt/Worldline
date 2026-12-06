import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Proves per-case dependency tracking on fake class-load logs: both log formats, the inner and lambda class
 * mapping, the constant-holder closure, the narrowed digest, the committed file round trip, and the JVM flags
 * of {@link JvmThroughput}. No game JVM starts.
 */
public final class CaseDependenciesTest {
  private CaseDependenciesTest() {
  }

  public static void main(String[] arguments) throws Exception {
    Path directory = Files.createTempDirectory("worldline-case-dependencies-");
    try {
      Path modern = directory.resolve("modern.log"), legacy = directory.resolve("legacy.log");
      Files.writeString(modern, "[0.010s][info][class,load] java.lang.Object source: shared objects file\n"
          + "[0.020s][info][class,load] worldline.driver.Walk source: file:/x/classes/\n"
          + "[0.021s][info][class,load] worldline.driver.Walk$Step source: file:/x/classes/\n"
          + "[0.022s][info][class,load] Runner$$Lambda/0x0000000801001234 source: Runner\n");
      Files.writeString(legacy, "<tty>[Loaded worldline.driver.Jump from file:/x/classes/]\n</tty>\n");
      Set<String> loaded = CaseDependencies.loaded(List.of(modern, legacy));
      CaseLedgerTest.require(loaded.equals(Set.of("java.lang.Object", "worldline.driver.Walk",
          "worldline.driver.Walk$Step", "Runner$$Lambda/0x0000000801001234", "worldline.driver.Jump")),
          "log parsing drifted: " + loaded);
      Map<String, String> sources = new TreeMap<>(Map.of(
          "oracles/x/driver/src/worldline/driver/Walk.java",
          "package worldline.driver;\nclass Walk { int a = Limits.MAX; }",
          "oracles/x/driver/src/worldline/driver/Jump.java", "package worldline.driver;\nclass Jump {}",
          "oracles/x/driver/src/worldline/driver/Limits.java",
          "package worldline.driver;\nclass Limits { static final int MAX = 3; }",
          "oracles/x/driver/src/worldline/driver/Swim.java", "package worldline.driver;\nclass Swim {}",
          "oracles/harness/Runner.java", "class Runner { /* Swim */ }",
          "oracles/harness/Unused.java", "class Unused {}"));
      List<String> set = CaseDependencies.closure(loaded, sources);
      CaseLedgerTest.require(set.equals(List.of("oracles/harness/Runner.java",
          "oracles/x/driver/src/worldline/driver/Jump.java", "oracles/x/driver/src/worldline/driver/Limits.java",
          "oracles/x/driver/src/worldline/driver/Walk.java")), "closure drifted: " + set);
      Path ledger = directory.resolve("ledger.tsv");
      CaseDependencies dependencies = CaseDependencies.load(ledger);
      TreeMap<String, String> files = new TreeMap<>();
      sources.keySet().forEach(path -> files.put(path, "1"));
      files.put("oracles/x/script.properties", "1");
      String whole = dependencies.digest("walk", files);
      dependencies.record("walk", List.of(modern, legacy), sources);
      CaseDependencies reread = CaseDependencies.load(ledger);
      CaseLedgerTest.require(set.equals(reread.of("walk")) && reread.of("other") == null, "round trip drifted");
      String narrowed = reread.digest("walk", files);
      CaseLedgerTest.require(!narrowed.equals(whole) && reread.digest("other", files).equals(whole),
          "only a recorded case narrows");
      TreeMap<String, String> unusedEdit = new TreeMap<>(files);
      unusedEdit.put("oracles/harness/Unused.java", "2");
      unusedEdit.put("oracles/x/driver/src/worldline/driver/Swim.java", "2");
      CaseLedgerTest.require(reread.digest("walk", unusedEdit).equals(narrowed), "an unloaded edit moved the key");
      for (String moved : List.of("oracles/x/driver/src/worldline/driver/Limits.java", "oracles/x/script.properties",
          "oracles/harness/Runner.java")) {
        TreeMap<String, String> edit = new TreeMap<>(files);
        edit.put(moved, "2");
        CaseLedgerTest.require(!reread.digest("walk", edit).equals(narrowed),
            "an edit of " + moved + " kept the key");
      }
      flags(directory);
    } finally {
      SafeTreeDelete.delete(directory);
    }
    System.out.println("  case dependencies self-test: passed");
  }

  private static void flags(Path directory) throws Exception {
    Path eight = Files.createDirectories(directory.resolve("jdk8/bin")), modern = Files.createDirectories(
        directory.resolve("jdk21/bin"));
    Files.writeString(eight.getParent().resolve("release"), "JAVA_VERSION=\"1.8.0_514\"\n");
    Files.writeString(modern.getParent().resolve("release"), "JAVA_VERSION=\"21.0.13\"\n");
    CaseLedgerTest.require(JvmThroughput.major(eight.resolve("java").toString()) == 8
        && JvmThroughput.major(modern.resolve("java").toString()) == 21, "java version drifted");
    Path logs = Files.createDirectories(directory.resolve("logs"));
    JvmThroughput.classLogs(logs);
    try {
      List<String> eightCommand = JvmThroughput.command(List.of(eight.resolve("java").toString(), "-cp", "a",
          "Main"));
      List<String> modernCommand = JvmThroughput.command(List.of(modern.resolve("java").toString(), "Main"));
      CaseLedgerTest.require(eightCommand.contains("-XX:+TraceClassLoading")
          && eightCommand.contains("-XX:-DisplayVMOutput")
          && eightCommand.get(eightCommand.size() - 1).equals("Main"),
          "JDK 8 class log flags drifted: " + eightCommand);
      CaseLedgerTest.require(modernCommand.stream().anyMatch(flag -> flag.startsWith(
          "-Xlog:class+load=info:file=" + logs)), "JDK 21 class log flags drifted: " + modernCommand);
    } finally {
      JvmThroughput.classLogs(null);
    }
    CaseLedgerTest.require(JvmThroughput.command(List.of(eight.resolve("java").toString(), "Main")).stream()
        .noneMatch(flag -> flag.contains("class")), "class logging outlived its thread setting");
    CaseLedgerTest.require(JvmThroughput.appCds(List.of("/j/bin/java", "-cp", "a:b", "Main")).get(1)
        .matches("-XX:SharedArchiveFile=.*/\\.cache/worldline/cds/[0-9a-f]{32}\\.jsa"),
        "AppCDS archive path drifted");
  }
}
