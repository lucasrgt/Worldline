import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * {@code java gate/Gate.java --reseal-jdk [--plan | --local | --seal | STEP...]}: freezes every domain
 * again on the canonical game JDK of {@link GameJdk}, then seals each entry whose steps all finished.
 *
 * <p>Each step is one freeze (or the protocol qualify) run with {@code WORLDLINE_TWIN_JAVA} on the canonical JDK
 * and {@code WORLDLINE_FREEZE_FULL=1}: a JDK change voids every 4/4 proof, so every case runs both twins twice.
 * Steps run in the order listed (vanilla server simulation before the loader variants it is compared with),
 * log to {@code .worldline/reseal-jdk/STEP.log} and leave {@code STEP.done}, so a stopped reseal resumes where
 * it stopped. Without arguments every step that runs headless on any host runs; {@code --local} adds the steps
 * that need the owner's PC (a real window and the pinned Mesa: window client cases and render). {@code --seal}
 * seals the entries all of whose steps are done ({@code EvidencePin seal}, which records the canonical JDK in the
 * PIN) and prints {@code GameJdk status}. Entries in {@code secondary.entries} are never touched.
 */
final class GameJdkReseal {
  private static final String L = "oracles/client-simulation/ClientLockstep.java";

  record Step(String id, boolean local, String command, List<String> entries) { }

  static final List<Step> STEPS = List.of(
      step("gate", "gate/Gate.java"), // the static gate: checks the tree and builds the modules the protocol replays
      step("server-b173", "gate/Gate.java --server-lockstep freeze", "vanilla/server-simulation"),
      step("server-b173-lighting", "gate/Gate.java --server-lockstep freeze-lighting", "vanilla/lighting"),
      step("server-b173-modloadermp", "gate/Gate.java --server-lockstep freeze-modloadermp",
          "modloadermp/server-simulation"),
      step("server-b173-modloadermp+probe", "gate/Gate.java --server-lockstep freeze-modloadermp+probe",
          "modloadermp+probe/server-simulation"),
      step("server-b173-ornithe", "gate/Gate.java --server-lockstep freeze-ornithe", "ornithe/server-simulation"),
      step("server-125", "gate/Gate.java --server-lockstep freeze --game 1.2.5", "1.2.5/vanilla/server-simulation"),
      step("server-125-forge", "gate/Gate.java --server-lockstep freeze-forge-1.2.5 --game 1.2.5",
          "1.2.5/forge-1.2.5/server-simulation"),
      step("client-b173", L + " freeze", "vanilla/client-simulation"),
      step("client-b173-connect", L + " connect-freeze", "vanilla/client-simulation"),
      local(step("client-b173-window", L + " window-freeze", "vanilla/client-simulation")),
      step("client-125", L + " freeze --game 1.2.5", "1.2.5/vanilla/client-simulation"),
      step("wire-b173", "oracles/wire/WireOracle.java freeze --all", "vanilla/wire"),
      step("wire-125", "oracles/wire/WireOracle.java freeze --game 1.2.5 --all", "1.2.5/vanilla/wire"),
      step("saves-b173", "oracles/saves/SavesOracle.java freeze", "vanilla/saves"),
      step("saves-125", "oracles/saves/SavesOracle.java freeze --game 1.2.5", "1.2.5/vanilla/saves"),
      step("worldgen-b173", "oracles/worldgen/TerrainOracle.java freeze", "vanilla/worldgen"),
      step("worldgen-125", "oracles/worldgen/TerrainOracle.java freeze --game 1.2.5", "1.2.5/vanilla/worldgen"),
      step("protocol-b173", "gate/Gate.java --qualify protocol", "vanilla/protocol"),
      step("protocol-125", "oracles/protocol/protocol125/Protocol29Oracle.java freeze", "1.2.5/vanilla/protocol"),
      step("census", "census/functional/recorder/EntityItemCensus.java freeze"),
      local(step("render", "oracles/rendering/RenderOracle.java freeze")),
      local(step("render-options", "oracles/rendering/RenderOracle.java options-freeze")));

  private GameJdkReseal() {
  }

  /** A step that needs the owner's PC: a real window, or the pinned Mesa of the render oracle. */
  private static Step local(Step step) {
    return new Step(step.id(), true, step.command(), step.entries());
  }

  private static Step step(String id, String command, String... entries) {
    return new Step(id, false, command.startsWith("tools/") ? command : "tools/harness/" + command,
        List.of(entries));
  }

  public static void main(String[] arguments) throws Exception {
    Path root = Path.of("").toAbsolutePath().normalize();
    List<String> given = List.of(arguments);
    List<String> ids = given.stream().filter(name -> !name.startsWith("--")).toList();
    for (String name : given)
      require(List.of("--plan", "--seal", "--local").contains(name)
          || STEPS.stream().anyMatch(step -> step.id().equals(name)), "unknown step " + name + "; --plan lists them");
    List<Step> selected = new ArrayList<>(); // no step named: every step that runs here, --local adds the PC's
    for (Step step : STEPS)
      if (ids.isEmpty() ? given.contains("--local") || !step.local() : ids.contains(step.id()))
        selected.add(step);
    if (given.contains("--plan")) {
      for (Step step : STEPS)
        System.out.printf("  %-30s %-6s %-5s %s%n", step.id(), step.local() ? "local" : "any",
            done(root, step) ? "done" : "-", "java " + step.command());
      return;
    }
    if (given.contains("--seal")) {
      seal(root);
      return;
    }
    Path java8 = canonical(root);
    for (Step step : selected)
      if (!done(root, step))
        run(root, java8, step);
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

  private static void run(Path root, Path java8, Step step) throws Exception {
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
    require(exit == 0, step.id() + " failed (exit " + exit + ", " + seconds + "s); see " + root.relativize(log));
    Files.writeString(marker(root, step), "seconds=" + seconds + "\n", StandardCharsets.UTF_8);
    System.out.println("reseal-jdk: " + step.id() + " done in " + seconds + "s");
  }

  /** Seals every entry all of whose steps are done; the PIN takes the canonical JDK from the freeze receipts. */
  private static void seal(Path root) throws Exception {
    GameJdk jdk = GameJdk.load(root);
    Set<String> entries = new LinkedHashSet<>(), waiting = new LinkedHashSet<>();
    for (Step step : STEPS)
      for (String entry : step.entries())
        (done(root, step) ? entries : waiting).add(entry);
    entries.removeAll(waiting);
    entries.removeAll(jdk.secondaryEntries());
    for (String entry : entries) {
      System.out.println("reseal-jdk: seal " + entry);
      EvidencePin.seal(root, entry);
    }
    System.out.println("reseal-jdk: sealed " + entries.size() + " entries; waiting for steps: " + waiting);
    GameJdk.main(new String[] {"status"});
  }

  private static boolean done(Path root, Step step) {
    return Files.isRegularFile(marker(root, step));
  }

  private static Path marker(Path root, Step step) {
    return root.resolve(".worldline/reseal-jdk/" + step.id() + ".done");
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new IllegalStateException(message);
  }
}
