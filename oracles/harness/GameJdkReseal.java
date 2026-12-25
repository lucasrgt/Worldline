import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * {@code java gate/Gate.java --reseal-jdk [--plan | --local | --seal | STEP...]}: freezes every domain
 * again on the canonical game JDK of {@link GameJdk}, then seals each entry whose steps all finished.
 *
 * <p>Each step is one freeze (or the protocol qualify) run with {@code WORLDLINE_TWIN_JAVA} on the canonical JDK
 * and {@code WORLDLINE_FREEZE_FULL=1}: a JDK change voids every 4/4 proof, so every case runs both twins twice.
 * Steps run in the order listed (vanilla server simulation before the loader variants it is compared with) and
 * log to {@code .worldline/reseal-jdk/STEP.log}. Each finished step is recorded in the step ledger
 * {@code .worldline/reseal-jdk/ledger.tsv} ({@link CaseLedger}) under its input key ({@link #key}): the command,
 * the canonical JDK, and the files of its entries' {@code producers} (never the evidence a freeze writes). A step
 * is done when it holds a PASS under its current key, so a stopped reseal resumes where it stopped and a step
 * whose inputs changed since it ran runs again. {@code --adopt-markers} records the old unkeyed {@code STEP.done}
 * markers as passes under the current keys, once, by explicit request. Without arguments every step that runs
 * headless on any host runs; {@code --local} adds the steps that need the owner's PC (a real window and the
 * pinned Mesa: window client cases and render) or a quiet machine (realtime).
 * {@code --seal} seals the entries all of whose steps are done ({@code EvidencePin seal}, which records
 * the canonical JDK in the PIN) and prints {@code GameJdk status}.
 * Entries in {@code secondary.entries} are never touched.
 */
final class GameJdkReseal {
  private static final String L = "oracles/client-simulation/ClientLockstep.java";
  /** What the render steps compile and read; {@code GameJdkResealTest} holds it against RenderOracle's own list. */
  static final List<String> RENDER = List.of("oracles/rendering/", "toolchains/",
      "games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties", "oracles/harness/HexDigest.java",
      "oracles/harness/JvmThroughput.java", "oracles/harness/CompileStamp.java", "oracles/harness/VerifyMode.java",
      "oracles/harness/GameSlots.java", "oracles/harness/BoundedSleep.java", "oracles/harness/TwinJava.java",
      "oracles/harness/GameJdk.java", "oracles/harness/ObservedHashes.java", "oracles/harness/SensitivityRun.java");
  private static final List<String> TREES = List.of("gate/", "platform/", "playtest/", "games/", "loaders/",
      "toolchains/", "census/", "oracles/");

  record Step(String id, boolean local, String command, List<String> entries) { }

  static final List<Step> STEPS = List.of(
      step("gate", "gate/Gate.java"), // the static gate: checks the tree and builds the modules the protocol replays
      step("server-b173", "gate/Gate.java --server-lockstep freeze", "vanilla/server-simulation"),
      step("server-b173-lighting", "gate/Gate.java --server-lockstep freeze-lighting", "vanilla/lighting"),
      step("server-b173-modloadermp", "gate/Gate.java --server-lockstep freeze-modloadermp",
          "modloadermp/server-simulation"),
      step("server-b173-modloadermp+probe", "gate/Gate.java --server-lockstep freeze-modloadermp+probe",
          "modloadermp+probe/server-simulation"),
      step("server-b173-modloadermp+packdoctor", "gate/Gate.java --server-lockstep freeze-modloadermp+packdoctor",
          "modloadermp+packdoctor/server-simulation"),
      step("server-b173-modloadermp+jarmod", "gate/Gate.java --server-lockstep freeze-modloadermp+jarmod",
          "modloadermp+jarmod/server-simulation"),
      step("server-b173-lazuli-loader", "gate/Gate.java --server-lockstep freeze-lazuli-loader",
          "lazuli-loader/server-simulation"),
      step("server-b173-lazuli-loader+modloadermp", "gate/Gate.java --server-lockstep"
          + " freeze-lazuli-loader+modloadermp",
          "lazuli-loader+modloadermp/server-simulation"),
      step("server-b173-lazuli-loader+modloadermp+probe", "gate/Gate.java --server-lockstep"
          + " freeze-lazuli-loader+modloadermp+probe",
          "lazuli-loader+modloadermp+probe/server-simulation"),
      step("server-b173-lazuli-loader+modloadermp+packdoctor", "gate/Gate.java --server-lockstep"
          + " freeze-lazuli-loader+modloadermp+packdoctor",
          "lazuli-loader+modloadermp+packdoctor/server-simulation"),
      step("server-b173-lazuli-loader+modloadermp+jarmod", "gate/Gate.java --server-lockstep"
          + " freeze-lazuli-loader+modloadermp+jarmod",
          "lazuli-loader+modloadermp+jarmod/server-simulation"),
      step("server-b173-ornithe", "gate/Gate.java --server-lockstep freeze-ornithe", "ornithe/server-simulation"),
      step("server-125", "gate/Gate.java --server-lockstep freeze --game 1.2.5", "1.2.5/vanilla/server-simulation"),
      step("server-125-forge", "gate/Gate.java --server-lockstep freeze-forge-1.2.5 --game 1.2.5",
          "1.2.5/forge-1.2.5/server-simulation"),
      step("server-125-forge+packdoctor", "gate/Gate.java --server-lockstep"
          + " freeze-forge-1.2.5+packdoctor --game 1.2.5",
          "1.2.5/forge-1.2.5+packdoctor/server-simulation"),
      step("server-125-forge+bridgeprobe", "gate/Gate.java --server-lockstep"
          + " freeze-forge-1.2.5+bridgeprobe --game 1.2.5",
          "1.2.5/forge-1.2.5+bridgeprobe/server-simulation"),
      step("server-125-ornithe", "gate/Gate.java --server-lockstep freeze-ornithe --game 1.2.5",
          "1.2.5/ornithe/server-simulation"),
      step("client-b173", L + " freeze", "vanilla/client-simulation"),
      step("client-b173-connect", L + " connect-freeze", "vanilla/client-simulation"),
      local(step("client-b173-window", L + " window-freeze", "vanilla/client-simulation")),
      step("client-b173-seams", L + " seams-freeze", "vanilla/client-seams"),
      step("client-125", L + " freeze --game 1.2.5", "1.2.5/vanilla/client-simulation"),
      step("client-125-seams", L + " --game 1.2.5 seams-freeze", "1.2.5/vanilla/client-seams"),
      step("wire-b173", "oracles/wire/WireOracle.java freeze --all", "vanilla/wire"),
      step("wire-125", "oracles/wire/WireOracle.java freeze --game 1.2.5 --all", "1.2.5/vanilla/wire"),
      step("saves-b173", "oracles/saves/SavesOracle.java freeze", "vanilla/saves"),
      step("saves-125", "oracles/saves/SavesOracle.java freeze --game 1.2.5", "1.2.5/vanilla/saves"),
      step("worldgen-b173", "oracles/worldgen/TerrainOracle.java freeze", "vanilla/worldgen"),
      step("worldgen-125", "oracles/worldgen/TerrainOracle.java freeze --game 1.2.5", "1.2.5/vanilla/worldgen"),
      step("protocol-b173", "gate/Gate.java --qualify protocol", "vanilla/protocol"),
      step("protocol-125", "oracles/protocol/protocol125/Protocol29Oracle.java freeze", "1.2.5/vanilla/protocol"),
      step("protocol-125-forge", "oracles/protocol/protocol125/Protocol29Oracle.java freeze --variant forge-1.2.5",
          "1.2.5/forge-1.2.5/protocol"),
      local(step("realtime", "oracles/realtime/RealtimeOracle.java freeze", "vanilla/realtime")),
      step("census", "census/functional/recorder/EntityItemCensus.java freeze"),
      local(step("render", "oracles/rendering/RenderOracle.java freeze")),
      local(step("render-options", "oracles/rendering/RenderOracle.java options-freeze")));

  private GameJdkReseal() {
  }

  /** A step that needs the owner's PC: a real window, the pinned Mesa, or a quiet host. */
  private static Step local(Step step) {
    return new Step(step.id(), true, step.command(), step.entries());
  }

  private static Step step(String id, String command, String... entries) {
    return new Step(id, false, command, List.of(entries));
  }

  public static void main(String[] arguments) throws Exception {
    Path root = Path.of("").toAbsolutePath().normalize();
    List<String> given = List.of(arguments);
    List<String> ids = given.stream().filter(name -> !name.startsWith("--")).toList();
    for (String name : given)
      require(List.of("--plan", "--seal", "--local", "--adopt-markers").contains(name)
          || STEPS.stream().anyMatch(step -> step.id().equals(name)), "unknown step " + name + "; --plan lists them");
    List<Step> selected = new ArrayList<>(); // no step named: every step that runs here, --local adds the PC's
    for (Step step : STEPS)
      if (ids.isEmpty() ? given.contains("--local") || !step.local() : ids.contains(step.id()))
        selected.add(step);
    Steps steps = new Steps(root);
    if (given.contains("--plan")) {
      for (Step step : STEPS)
        System.out.printf("  %-46s %-6s %-5s %s%n", step.id(), step.local() ? "local" : "any",
            steps.state(step), "java " + step.command());
      return;
    }
    if (given.contains("--adopt-markers")) {
      steps.adopt();
      return;
    }
    if (given.contains("--seal")) {
      seal(root, steps);
      return;
    }
    Path java8 = canonical(root);
    for (Step step : selected)
      if (!steps.done(step))
        run(root, java8, step, steps);
    System.out.println("reseal-jdk: " + selected.size() + " steps done; next: --seal");
  }

  /** The canonical JDK's home, after checking that its java reports the canonical build. */
  private static Path canonical(Path root) throws Exception {
    GameJdk jdk = GameJdk.load(root);
    Path home = jdk.localPath(root);
    require(Files.isExecutable(home.resolve("bin/java")), "unpack the canonical JDK into " + root.relativize(home));
    Process process = new ProcessBuilder(home.resolve("bin/java").toString(), "-version").redirectErrorStream(true)
        .start();
    String version = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    require(process.waitFor() == 0 && version.contains("(build " + jdk.canonical() + ")"),
        root.relativize(home) + " is not " + GameJdk.pinValue(jdk.canonical()) + ":\n" + version);
    return home;
  }

  private static void run(Path root, Path java8, Step step, Steps steps) throws Exception {
    Path log = root.resolve(".worldline/reseal-jdk/" + step.id() + ".log");
    Files.createDirectories(log.getParent());
    List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java")
        .toString(), "-Xmx1g"));
    command.addAll(List.of(step.command().split(" ")));
    ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true)
        .redirectOutput(log.toFile());
    Map<String, String> environment = builder.environment();
    environment.remove("WORLDLINE_GAME_JAVA");
    environment.remove("WORLDLINE_VERIFY");
    environment.put("WORLDLINE_TWIN_JAVA", java8.toString());
    if (!step.id().equals("gate")) // the gate freezes nothing, and its self-tests check that proofs are reused
      environment.put("WORLDLINE_FREEZE_FULL", "1");
    if (!step.local()) {
      environment.remove("DISPLAY");
      environment.remove("WAYLAND_DISPLAY");
      environment.remove("XAUTHORITY");
    }
    long started = System.nanoTime();
    System.out.println("reseal-jdk: " + step.id() + ": java " + step.command() + " > " + root.relativize(log));
    int exit = builder.start().waitFor();
    long seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - started);
    steps.record(step, exit == 0, "exit " + exit + " after " + seconds + "s; see " + root.relativize(log));
    require(exit == 0, step.id() + " failed (exit " + exit + ", " + seconds + "s); see " + root.relativize(log));
    System.out.println("reseal-jdk: " + step.id() + " done in " + seconds + "s");
  }

  /** Seals every entry all of whose steps are done; the PIN takes the canonical JDK from the freeze receipts. */
  private static void seal(Path root, Steps steps) throws Exception {
    GameJdk jdk = GameJdk.load(root);
    Set<String> entries = new LinkedHashSet<>(), waiting = new LinkedHashSet<>();
    for (Step step : STEPS)
      for (String entry : step.entries())
        (steps.done(step) ? entries : waiting).add(entry);
    entries.removeAll(waiting);
    entries.removeAll(jdk.secondaryEntries());
    for (String entry : entries) {
      System.out.println("reseal-jdk: seal " + entry);
      EvidencePin.seal(root, entry);
    }
    System.out.println("reseal-jdk: sealed " + entries.size() + " entries; waiting for steps: " + waiting);
    GameJdk.main(new String[] {"status"});
  }

  /**
   * The input key of a step: its command, the canonical JDK, and the path and blob id of every file of its
   * entries' producers. A step without entries keys on what it builds and reads: every tree for the gate and the
   * census, {@link #RENDER} for the render steps. The evidence a step writes is never an input, so a finished
   * step stays current.
   */
  static String key(Path root, Step step, String canonical, Properties manifest) throws Exception {
    List<String> paths = new ArrayList<>();
    for (String entry : step.entries())
      for (String producer : manifest.getProperty(entry + ".producers", "").split(","))
        if (!producer.isBlank()) paths.add(producer.trim());
    if (step.entries().isEmpty())
      paths.addAll(step.id().startsWith("render") ? RENDER : TREES);
    paths.add(step.command().split(" ")[0]);
    Map<String, String> fields = new LinkedHashMap<>();
    fields.put("command", step.command());
    fields.put("canonical.jdk", canonical);
    return CaseKeys.key("reseal-jdk", step.id(), fields, new CaseKeys(root, null).blobs(new ArrayList<>(
        new java.util.TreeSet<>(paths))));
  }

  /** The step ledger and the current key of every step. */
  static final class Steps {
    private final Path root;
    private final CaseLedger ledger;
    private final Map<String, String> keys = new LinkedHashMap<>();
    private final String canonical;

    Steps(Path root) throws Exception {
      this.root = root;
      ledger = CaseLedger.load(root.resolve(".worldline/reseal-jdk/ledger.tsv"), "step", List.of(
          "# JDK reseal steps: the latest result of each step under its input key."));
      canonical = GameJdk.load(root).canonical();
      Properties manifest = new Properties();
      try (var in = Files.newInputStream(root.resolve("evidence/manifest.properties"))) {
        manifest.load(in);
      }
      for (Step step : STEPS) keys.put(step.id(), key(root, step, canonical, manifest));
    }

    boolean done(Step step) {
      return !CaseLedger.needsRun(ledger.get(step.id()), keys.get(step.id()), false);
    }

    String state(Step step) {
      CaseLedger.Entry entry = ledger.get(step.id());
      return entry == null ? "-" : done(step) ? "done" : entry.key().equals(keys.get(step.id()))
          ? entry.result().toLowerCase(java.util.Locale.ROOT) : "stale";
    }

    void record(Step step, boolean passed, String detail) throws Exception {
      ledger.record(new CaseLedger.Entry(step.id(), passed ? CaseLedger.PASS : CaseLedger.FAIL, keys.get(step.id()),
          CaseLedger.head(root), canonical, CaseLedger.now(), passed ? CaseLedger.PASS : CaseLedger.FAIL,
          passed ? "" : detail));
    }

    /** Records each step that has an old {@code STEP.done} marker and no ledger entry as a pass now. */
    void adopt() throws Exception {
      int adopted = 0;
      for (Step step : STEPS)
        if (ledger.get(step.id()) == null
            && Files.isRegularFile(root.resolve(".worldline/reseal-jdk/" + step.id() + ".done"))) {
          record(step, true, "");
          adopted++;
        }
      System.out.println("reseal-jdk: adopted " + adopted + " unkeyed .done markers under the current keys");
    }
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new IllegalStateException(message);
  }
}
