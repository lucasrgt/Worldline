import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/** Proves the reseal step keys: a producer edit moves exactly its steps, written evidence moves none. */
public final class GameJdkResealTest {
  private GameJdkResealTest() {
  }

  public static void main(String[] arguments) throws Exception {
    Path root = Files.createTempDirectory("worldline-reseal-keys-");
    try {
      Properties manifest = new Properties();
      manifest.setProperty("vanilla/server-simulation.producers", "oracles/server-simulation/official/");
      manifest.setProperty("vanilla/wire.producers", "oracles/wire/");
      for (String path : List.of("oracles/server-simulation/official/A.java", "oracles/wire/W.java",
          "evidence/b1.7.3/vanilla/server-simulation/x.sha256", "gate/Gate.java"))
        write(root, path, "1");
      ProcessCapture.require(root, List.of("git", "init", "--quiet"), 60);
      GameJdkReseal.Step server = find("server-b173"), wire = find("wire-b173"), gate = find("gate");
      String s = GameJdkReseal.key(root, server, "8", manifest), w = GameJdkReseal.key(root, wire, "8", manifest);
      String g = GameJdkReseal.key(root, gate, "8", manifest);
      write(root, "evidence/b1.7.3/vanilla/server-simulation/x.sha256", "2");
      CaseLedgerTest.require(GameJdkReseal.key(root, server, "8", manifest).equals(s),
          "written evidence moved a key");
      write(root, "oracles/server-simulation/official/A.java", "2");
      CaseLedgerTest.require(!GameJdkReseal.key(root, server, "8", manifest).equals(s)
          && GameJdkReseal.key(root, wire, "8", manifest).equals(w), "a producer edit did not move exactly its step");
      CaseLedgerTest.require(!GameJdkReseal.key(root, gate, "8", manifest).equals(g),
          "the gate step ignores oracles/");
      CaseLedgerTest.require(!GameJdkReseal.key(root, wire, "21", manifest).equals(w),
          "the canonical JDK is not keyed");
    } finally {
      SafeTreeDelete.delete(root);
    }
    everyPinHasAStep();
    System.out.println("  reseal step keys self-test: passed");
  }

  /** Every entry with a PIN has a step or is secondary: an entry without either could never be canonical. */
  private static void everyPinHasAStep() throws Exception {
    Path root = Path.of("").toAbsolutePath().normalize();
    Properties manifest = new Properties();
    try (var in = Files.newInputStream(root.resolve("evidence/manifest.properties"))) {
      manifest.load(in);
    }
    GameJdk jdk = GameJdk.load(root);
    Set<String> missing = new TreeSet<>();
    for (String key : manifest.stringPropertyNames())
      if (key.endsWith(".pin"))
        missing.add(key.substring(0, key.length() - ".pin".length()));
    for (GameJdkReseal.Step step : GameJdkReseal.STEPS)
      for (String entry : step.entries()) {
        CaseLedgerTest.require(manifest.containsKey(entry + ".pin"), step.id() + " names no entry: " + entry);
        CaseLedgerTest.require(!jdk.secondaryEntries().contains(entry), step.id() + " reseals secondary " + entry);
        missing.remove(entry);
      }
    missing.removeAll(jdk.secondaryEntries());
    CaseLedgerTest.require(missing.isEmpty(), "no reseal step and not secondary: " + missing);
  }

  private static GameJdkReseal.Step find(String id) {
    return GameJdkReseal.STEPS.stream().filter(step -> step.id().equals(id)).findFirst().orElseThrow();
  }

  private static void write(Path root, String path, String text) throws Exception {
    Files.createDirectories(root.resolve(path).getParent());
    Files.writeString(root.resolve(path), text);
  }
}
