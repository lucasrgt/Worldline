import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

/**
 * Self-tests of verify-fast and the incremental gate that never start Minecraft.
 *
 * <ul>
 *   <li>Selection: sample changed files select exactly the oracle families they feed (a render-only
 *       file selects render, a lockstep file selects every server-simulation target, a document
 *       selects nothing), and the dependency map covers every manifest entry.
 *   <li>Refusal: every freeze, seal, coverage and qualify command exits non-zero with "refuses" when
 *       fast mode is asked for, by {@code WORLDLINE_VERIFY=fast} or by {@code --fast}. Each runs in
 *       an empty directory, so a command that stopped refusing fails on missing sources instead of
 *       touching evidence.
 * </ul>
 * The live mutation check (a one-byte change to a frozen hash must fail verify-fast) needs the game;
 * {@code Gate.java --changed} runs it ({@link VerifyFastCanary}).
 */
public final class VerifyFastTest {
  private static final Path ROOT = Path.of("").toAbsolutePath().normalize();
  private static final List<String> FAST = List.of("lighting", "server-simulation", "wire", "client-seams",
      "client-simulation", "worldgen", "saves", "render", "census");

  private VerifyFastTest() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 0)
      throw new IllegalArgumentException("no arguments expected");
    selection();
    games();
    refusals();
    System.out.println("  verify-fast self-test: passed");
  }

  private static void selection() throws Exception {
    ChangedOracles oracles = new ChangedOracles(ROOT);
    List<ChangedOracles.Target> targets = oracles.targets();
    Set<String> families = new TreeSet<>();
    targets.forEach(target -> families.add(family(target.id())));
    require(families.containsAll(FAST) && families.contains("protocol"), "dependency map lacks families: "
        + families);
    long lockstep = targets.stream().filter(target -> family(target.id()).equals("server-simulation")).count();
    require(lockstep >= 9, "expected the vanilla and variant server-simulation targets, found " + lockstep);
    expect(oracles, targets, "oracles/rendering/runner/RenderRunner.java", "render");
    expect(oracles, targets, "oracles/rendering/scenes/new-scene.scene", "render");
    expect(oracles, targets, "oracles/server-simulation/common/LockstepClient.java", "lighting", "server-simulation");
    expect(oracles, targets, "oracles/server-simulation/ServerLockstepVariants.java", "lighting",
            "server-simulation");
    expect(oracles, targets, "evidence/b1.7.3/vanilla/server-simulation/m1-world.sha256", "lighting",
            "server-simulation");
    expect(oracles, targets, "oracles/worldgen/runner/TerrainRunner.java", "worldgen");
    expect(oracles, targets, "oracles/saves/inspector/SavesRunner.java", "saves");
    expect(oracles, targets, "oracles/saves/inspector/RegionInspector.java", "saves", "wire");
    expect(oracles, targets, "oracles/wire/proxy/WireRunner.java", "wire");
    expect(oracles, targets, "census/functional/recorder/runner/CensusRunner.java", "census");
    expect(oracles, targets, "oracles/client-simulation/runner/ClientstepRunner.java", "client-seams",
        "client-simulation");
    expect(oracles, targets, "docs/STATUS.md");
    expect(oracles, targets, "gate/Gate.java");
    List<String> every = new ArrayList<>(FAST);
    every.add("protocol"); // --qualify refuses fast mode through VerifyMode too
    every.add("realtime"); // the real-time runner reads the mode for its run count
    expect(oracles, targets, "oracles/harness/VerifyMode.java", every.toArray(String[]::new));
    Map<ChangedOracles.Target, String> all = oracles.select(targets,
        List.of("oracles/server-simulation/common/LockstepClient.java"));
    long selectedLockstep = all.keySet().stream().filter(t -> family(t.id()).equals("server-simulation")).count();
    require(selectedLockstep == lockstep, "a lockstep source selected " + selectedLockstep
        + " of " + lockstep + " server-simulation targets");
  }

  /** A change that feeds only 1.2.5 selects the 1.2.5 targets and entries, and nothing of b1.7.3. */
  private static void games() throws Exception {
    ChangedOracles oracles = new ChangedOracles(ROOT);
    List<ChangedOracles.Target> targets = oracles.targets();
    java.util.Properties manifest = EvidencePin.load(ROOT.resolve(EvidencePin.MANIFEST));
    long games = 0;
    for (ChangedOracles.Target target : targets) {
      if (!target.id().startsWith("1.2.5/") || target.id().contains("#"))
        continue;
      games++;
      Set<String> selected = new TreeSet<>();
      oracles.select(targets, List.of(manifest.getProperty(target.id() + ".pin").trim())).keySet()
          .forEach(other -> selected.add(other.id().replaceFirst("#.*", "")));
      require(selected.contains(target.id()), "the PIN of " + target.id() + " selected " + selected);
    }
    require(games == EvidencePin.list(manifest, "1.2.5.entries").size(), "verify-fast has " + games
        + " 1.2.5 targets");
    List<String> entries = ChangedDomains.entries(manifest);
    Set<String> keys = new TreeSet<>();
    targets.stream().map(ChangedOracles.Target::id).filter(id -> !id.contains("#") && !id.startsWith("render")
        && !id.equals("census")).forEach(keys::add);
    require(new TreeSet<>(entries).equals(keys), "--qualify-changed walks " + entries + ", the manifest has " + keys);
    ChangedDomains domains = new ChangedDomains(ROOT);
    Set<String> qualify = new TreeSet<>();
    for (String entry : entries)
      if (domains.selection(manifest, entry, List.of("oracles/server-simulation/ServerLockstepGame.java")) != null)
        qualify.add(entry);
    require(qualify.equals(Set.of("1.2.5/vanilla/server-simulation", "1.2.5/forge-1.2.5/server-simulation",
        "1.2.5/forge-1.2.5+packdoctor/server-simulation", "1.2.5/forge-1.2.5+bridgeprobe/server-simulation",
        "1.2.5/ornithe/server-simulation", "1.2.5/ornithe+probe/server-simulation")),
        "a 1.2.5-only producer change makes --qualify-changed replay " + qualify);
  }

  private static void expect(ChangedOracles oracles, List<ChangedOracles.Target> targets, String file,
      String... families) {
    Set<String> selected = new TreeSet<>();
    oracles.select(targets, List.of(file)).keySet().forEach(target -> selected.add(family(target.id())));
    require(selected.equals(new TreeSet<>(List.of(families))), file + " selected " + selected + ", expected "
        + List.of(families));
  }

  /** server-simulation for "ornithe/server-simulation", render for "render#options". */
  static String family(String id) {
    String base = id.contains("#") ? id.substring(0, id.indexOf('#')) : id;
    return base.substring(base.lastIndexOf('/') + 1);
  }

  private static void refusals() throws Exception {
    Path empty = ROOT.resolve(".worldline/verify-fast-test");
    if (Files.exists(empty))
      SafeTreeDelete.delete(empty);
    Files.createDirectories(empty);
    String classpath = System.getenv("WORLDLINE_HARNESS_CP");
    require(classpath != null && !classpath.isBlank(), "WORLDLINE_HARNESS_CP is not set");
    List<List<String>> commands = new ArrayList<>();
    for (String[] entry : new String[][] {{"oracles/worldgen/TerrainOracle", "freeze"},
        {"oracles/saves/SavesOracle", "freeze"}, {"oracles/saves/SavesOracle", "coverage"},
        {"oracles/wire/WireOracle", "freeze"}, {"oracles/wire/WireOracle", "replay-freeze"},
        {"oracles/wire/WireOracle", "record"},
        {"oracles/rendering/RenderOracle", "freeze"}, {"oracles/rendering/RenderOracle", "options-freeze"},
        {"census/functional/recorder/EntityItemCensus", "freeze"},
        {"oracles/client-simulation/ClientLockstep", "freeze"},
        {"oracles/client-simulation/ClientLockstep", "seams-freeze"},
        {"oracles/client-simulation/ClientLockstep", "connect-freeze"},
        {"oracles/client-simulation/ClientLockstep", "window-freeze"},
        {"oracles/client-simulation/ClientLockstep", "freeze-ornithe"},
        {"oracles/realtime/RealtimeOracle", "freeze"},
        {"gate/Gate", "--server-lockstep", "freeze"}, {"gate/Gate", "--server-lockstep", "freeze-lighting"},
        {"gate/Gate", "--server-lockstep", "freeze-ornithe"},
        {"gate/Gate", "--qualify", "protocol"}, {"gate/Gate", "--qualify-changed"}})
      commands.add(source(entry));
    commands.add(List.of(java(), "-cp", classpath, "EvidencePin", "seal", "vanilla/saves"));
    commands.add(List.of(java(), "-cp", classpath, "ChangedDomains", "run"));
    commands.add(List.of(java(), "-cp", classpath, "ExternalConformance", "--qualify=vanilla/protocol"));
    // Each command stops before it does any work, so half the processors can hold one each.
    var pool = java.util.concurrent.Executors.newFixedThreadPool(
        Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors() / 2)));
    List<java.util.concurrent.Future<?>> running = new ArrayList<>();
    for (List<String> command : commands)
      running.add(pool.submit(() -> { refused(command, empty, "fast"); return null; }));
    pool.shutdown();
    for (var result : running)
      result.get();
    List<String> flagged = new ArrayList<>(source(new String[] {"oracles/worldgen/TerrainOracle", "freeze"}));
    flagged.add("--fast");
    refused(flagged, empty, null);
    List<String> gate = new ArrayList<>(source(new String[] {"gate/Gate", "--server-lockstep", "freeze"}));
    gate.add("--fast");
    refused(gate, empty, null);
    String invalid = run(List.of(java(), "-cp", classpath, "EvidencePin", "seal", "vanilla/saves"), empty, "quick");
    require(invalid.contains("must be fast or full"), "WORLDLINE_VERIFY=quick was not rejected:\n" + invalid);
    SafeTreeDelete.delete(empty);
  }

  private static List<String> source(String[] entry) {
    List<String> command = new ArrayList<>(List.of(java(), "-Xmx256m",
        ROOT.resolve(entry[0] + ".java").toString()));
    command.addAll(List.of(entry).subList(1, entry.length));
    return command;
  }

  private static void refused(List<String> command, Path directory, String mode) throws Exception {
    String output = run(command, directory, mode);
    require(output.contains("refuses"), String.join(" ", command) + " did not refuse fast mode:\n" + output);
  }

  /** Runs a command that must fail and returns its output. */
  private static String run(List<String> command, Path directory, String mode) throws Exception {
    ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true);
    builder.environment().remove(VerifyMode.ENV);
    if (mode != null)
      builder.environment().put(VerifyMode.ENV, mode);
    Process process = builder.start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    require(process.waitFor(120, TimeUnit.SECONDS), "timed out: " + command);
    require(process.exitValue() != 0, String.join(" ", command) + " exited 0 in fast mode:\n" + output);
    return output;
  }

  private static String java() {
    return Path.of(System.getProperty("java.home"), "bin", "java").toString();
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
