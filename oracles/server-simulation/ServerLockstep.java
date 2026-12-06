import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Server lockstep oracle: runs a lockstep script through the mapped twin (recompiled RetroMCP
 * server) and the official twin (untouched server JAR), each twice, and requires four
 * byte-identical per-tick traces. See docs/reference/server-simulation.md.
 *
 * <pre>
 * java gate/Gate.java --server-lockstep verify          # every frozen evidence script
 * java gate/Gate.java --server-lockstep freeze          # rewrite the frozen evidence
 * java gate/Gate.java --server-lockstep NAME            # one evidence script, unfrozen
 * java gate/Gate.java --server-lockstep generate-SEED[-TICKS] # generated (200 ticks)
 * java gate/Gate.java --server-lockstep world-SEED[-TICKS]    # version-2 generator (400)
 * java gate/Gate.java --server-lockstep suite-SEED-N-TICKS    # write N generated evidence scripts
 * WORLDLINE_LOCKSTEP_SCRIPT=PATH java gate/Gate.java --server-lockstep run
 * java gate/Gate.java --server-lockstep verify-VARIANT  # a mod variant (freeze-VARIANT)
 * WORLDLINE_LOCKSTEP_COVERAGE=1 ...                               # plus JaCoCo of the official JAR
 * </pre>
 */
public final class ServerLockstep {
  static final String EVIDENCE = "evidence/b1.7.3/vanilla/server-simulation";
  private static final String[] TWINS = {"mapped", "official"};
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private final Path root = Path.of("").toAbsolutePath().normalize();
  private final ServerLockstepGame game;
  private final Path out;
  final Map<String, String> checked = new java.util.concurrent.ConcurrentHashMap<>(); // for the receipt
  private TwinJava twin;
  private Path mappedR8, agentJar;
  final Map<String, String> confirmed = new java.util.concurrent.ConcurrentHashMap<>(); // case -> 4/4 commit
  final Map<String, String> differ = new java.util.concurrent.ConcurrentHashMap<>(); // case -> frozen hash
  FreezeProof proof = FreezeProof.NONE;

  TwinJava twin() { return twin; }
  void useTrial(TwinJava trialTwin, Path agent) { twin = trialTwin; agentJar = agent; } // Pack Doctor trials

  ServerLockstep(String gameId) {
    game = ServerLockstepGame.of(gameId);
    out = game.out(root);
  }

  public static void main(String[] arguments) {
    try {
      String selector = null, gameId = System.getenv().getOrDefault("WORLDLINE_LOCKSTEP_GAME", "b1.7.3");
      for (int index = 0; index < arguments.length; index++) {
        if (arguments[index].equals("--game") && index + 1 < arguments.length) gameId = arguments[++index];
        else if (selector == null) selector = arguments[index];
        else throw new IllegalArgumentException("usage: ServerLockstep SELECTOR [--game b1.7.3|1.2.5]");
      }
      require(selector != null, "usage: ServerLockstep SELECTOR [--game b1.7.3|1.2.5]");
      new ServerLockstep(gameId).execute(selector);
    } catch (Exception error) {
      System.err.println("server lockstep failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(String selector) throws Exception {
    require(Runtime.version().feature() == 21, "the lockstep oracle is pinned to JDK 21 (HashSet order)");
    VerifyMode.require((selector.equals("verify") || selector.startsWith("verify-"))
        && !ServerLockstepCoverage.enabled(), "--server-lockstep " + selector);
    Files.createDirectories(out);
    twin = TwinJava.resolve();
    require(twin.recordsEvidence() || !(selector.equals("freeze") || selector.startsWith("freeze-")),
        GameJdk.FREEZE);
    Path classes = new ServerLockstepBuild(root, out, game).build();
    Path[] r8 = twin.isModular() ? null : ServerLockstepBuild.prepareNonModular(root, classes, game, twin);
    mappedR8 = r8 == null ? null : r8[0];
    agentJar = r8 == null ? classes.resolve("lockstep-agent.jar") : r8[1];
    if (selector.startsWith("sensitivity-")) {
      ServerLockstepSensitivity.run(this, root, game, classes, selector);
      return;
    }
    if (!game.is125() && (selector.equals("verify-lighting") || selector.equals("freeze-lighting"))) {
      ServerLockstepSensitivity.runLighting(this, root, out, game, classes, selector);
      return;
    }
    ServerLockstepSpawn.Launcher spawn = (script, trace, world) -> launch(classes, "official", script, trace, world,
        List.of(), List.of(), null, Map.of());
    if (selector.startsWith("verify-") || selector.startsWith("freeze-")) {
      ServerLockstepVariants.run(this, root, classes, game, selector.substring(7), selector.startsWith("freeze-"));
      return;
    }
    if (selector.startsWith("baseline-")) {
      ServerLockstepBaseline.run(this, root, classes, game, selector.substring(9));
      return;
    }
    if (selector.startsWith("modgen-")) {
      ServerLockstepSpawn.add(ServerLockstepScripts.modGenerated(root, out, classes, game, selector), out, spawn);
      return;
    }
    if (selector.equals("verify") || selector.equals("freeze")) {
      List<Path> scripts = evidenceScripts();
      if (System.getenv("WORLDLINE_CASE_ONLY") != null && !ServerLockstepLedger.applies()) { // a fast subset
        require(selector.equals("verify"), "a freeze refuses WORLDLINE_CASE_ONLY");
        List<String> keep = CaseSuiteRun.selected(scripts.stream().map(ServerLockstep::stem).toList());
        scripts = scripts.stream().filter(script -> keep.contains(stem(script))).toList();
      }
      String entry = (game.id.equals("b1.7.3") ? "" : game.id + "/") + "vanilla/server-simulation";
      if (selector.equals("freeze")) loadProof(entry);
      int parallel = Integer.parseInt(System.getenv().getOrDefault("WORLDLINE_LOCKSTEP_PARALLEL", "1"));
      require(parallel >= 1 && parallel <= 4, "WORLDLINE_LOCKSTEP_PARALLEL must be 1..4");
      require(parallel == 1 || !ServerLockstepCoverage.enabled(), "coverage runs one script at a time");
      if (selector.equals("verify") && ServerLockstepLedger.applies()) {
        Map<String, Path> byName = new java.util.LinkedHashMap<>();
        scripts.forEach(script -> byName.put(stem(script), script));
        ServerLockstepLedger.Outcome outcome = ServerLockstepLedger.verify(root, entry, byName, Map.of(), false,
            twin, parallel, (name, script) -> {
              System.out.print(evidence(classes, script, false));
              return null;
            });
        outcome.matched().forEach(differ::remove); // a retry that matched clears the first attempt's difference
        ObservedHashes.write(root, entry, selector, twin.version(), checked, differ);
        require(outcome.failure() == null, outcome.failure());
        if (twin.recordsEvidence() && outcome.sealed())
          VerifyReceipt.write(root, entry, selector, "4/4 MATCH", outcome.withFrozen(checked));
        return;
      }
      var pool = java.util.concurrent.Executors.newFixedThreadPool(parallel);
      Map<Path, java.util.concurrent.Future<String>> results = new java.util.HashMap<>();
      CaseDurations durations = new CaseDurations(root, "server-lockstep-" + game.id
          + (VerifyMode.fast() ? "-fast" : ""));
      for (Path script : durations.longestFirst(scripts, ServerLockstep::stem, ServerLockstepProcesses::estimate))
        results.put(script, pool.submit(() -> { // longest first; the output stays in name order
          long started = System.nanoTime();
          String line = evidence(classes, script, selector.equals("freeze"));
          durations.record(stem(script), (System.nanoTime() - started) / 1_000_000);
          return line;
        }));
      pool.shutdown();
      List<String> failures = new ArrayList<>();
      for (Path script : scripts)
        try {
          System.out.print(results.get(script).get());
        } catch (java.util.concurrent.ExecutionException error) {
          failures.add(error.getCause().getMessage());
        }
      ObservedHashes.write(root, entry, selector, twin.version(), checked, differ); // even when a case differs
      require(failures.isEmpty(), String.join("; ", failures));
      String proofs = confirmed.isEmpty() ? "" : " (" + (checked.size() - confirmed.size()) + " run 4/4, "
          + confirmed.size() + " confirmed against their 4/4 run)";
      if (twin.recordsEvidence())
        VerifyReceipt.write(root, entry, selector, "4/4 MATCH" + proofs, checked, confirmed);
      if (ServerLockstepCoverage.enabled())
        ServerLockstepCoverage.aggregate(root, out, scripts.stream().map(ServerLockstep::stem).toList(),
            game, game.evidence(root).resolve("coverage.tsv"));
      return;
    }
    if (selector.startsWith("suite-")) {
      ServerLockstepScripts.suite(root, out, classes, game, selector, spawn);
      return;
    }
    Path script = ServerLockstepScripts.selected(root, out, classes, selector, game.id);
    if (script != null)
      ServerLockstepSpawn.add(script, out, spawn);
    if (script != null) {
      System.out.println("  generated script: " + root.relativize(script));
    } else if (selector.equals("run")) {
      String path = System.getenv("WORLDLINE_LOCKSTEP_SCRIPT");
      require(path != null && !path.isBlank(), "run needs WORLDLINE_LOCKSTEP_SCRIPT=PATH");
      script = root.resolve(path).normalize();
    } else {
      script = game.evidence(root).resolve(selector + ".script");
    }
    require(Files.isRegularFile(script), "script not found: " + script);
    String sha = agree(classes, script, null);
    System.out.println("server lockstep: twins MATCH, trace sha256 " + sha);
  }

  /**
   * Checks (or with freeze, rewrites) NAME.sha256 next to an evidence script. A script containing
   * the line "# lockstep: publish-trace" also publishes its full trace as NAME.trace. The agreed
   * trace is always left at .worldline/lockstep/NAME.trace for local consumers.
   */
  void loadProof(String entry) throws Exception {
    if (!ServerLockstepCoverage.enabled() && twin.recordsEvidence())
      proof = FreezeProof.load(root, VerifyReceipt.receipts(root, entry), List.of("artifacts",
          "oracles/server-simulation/" + game.mappedSources), twin.version());
  }
  String evidence(Path classes, Path script, boolean freeze) throws Exception {
    String name = stem(script);
    Path trace = script.resolveSibling(name + ".trace"), frozen = script.resolveSibling(name + ".sha256");
    String before = Files.isRegularFile(frozen) ? Files.readString(frozen, StandardCharsets.UTF_8).trim() : null;
    String base = freeze ? proof.base(name, before, script) : null;
    String sha = agree(classes, script, null, freeze && base == null ? null : before, base != null);
    checked.put(name, sha);
    if (base != null) {
      if (!sha.equals(before)) differ.put(name, before);
      require(sha.equals(before), name + " diverged from its frozen sha256 " + before + ": " + sha);
      confirmed.put(name, base);
      return "  confirmed " + name + ": 1 official process, MATCH, 4/4 at " + base.substring(0, 9) + "\n";
    }
    Path produced = out.resolve(name + ".trace");
    boolean publish = Files.readAllLines(script).contains("# lockstep: publish-trace");
    if (freeze) {
      if (publish)
        Files.copy(produced, trace, StandardCopyOption.REPLACE_EXISTING);
      Files.writeString(frozen, sha + "\n", StandardCharsets.UTF_8);
      return "  froze " + name + ": " + sha + "\n";
    }
    require(Files.isRegularFile(frozen), "frozen hash is missing: " + root.relativize(frozen));
    String expected = Files.readString(frozen, StandardCharsets.UTF_8).trim();
    if (!expected.equals(sha)) {
      differ.put(name, expected);
      if (twin.isCustom())
        System.out.println("  [DIFF jdk" + twin.major() + "] " + name + ": 4 processes, twins MATCH, jdk"
            + twin.major() + " sha256 " + sha + ", frozen jdk21 " + expected);
      require(false, name + " diverged from its frozen sha256 " + expected + ": " + sha);
    }
    require(!publish || Files.isRegularFile(trace) && Files.mismatch(trace, produced) == -1,
        "published " + root.relativize(trace) + " differs from the run");
    return "  " + name + ": " + VerifyMode.agreement("4 processes, twins MATCH") + ", frozen sha256 " + sha + "\n";
  }

  String agree(Path classes, Path script, ServerLockstepVariant variant) throws Exception {
    return agree(classes, script, variant, null);
  }

  /**
   * Runs both twins twice (fast mode: the official twin once) and returns the single agreed trace
   * hash. At most WORLDLINE_LOCKSTEP_PROCESSES (default 2) twin JVMs run at once, each with -Xmx1g. A
   * mod variant runs its own twin: its loader overlays carry official names only. Every twin hashes
   * its trace as it streams it; only the first run writes the file, kept as NAME.trace. A run whose
   * hash differs is repeated once with its file written, to name the first differing line. In fast
   * mode a kept NAME.trace whose hash equals {@code frozen} is the reference: the run writes nothing
   * and stops at its first differing line.
   */
  String agree(Path classes, Path script, ServerLockstepVariant variant, String frozen) throws Exception {
    return agree(classes, script, variant, frozen, false);
  }

  /** As above; {@code confirm} runs the official twin once against {@code frozen} (FreezeProof). */
  String agree(Path classes, Path script, ServerLockstepVariant variant, String frozen, boolean confirm)
      throws Exception {
    String name = (variant == null ? "" : variant.id + "-") + stem(script);
    String[] twins = variant != null ? new String[] {variant.twin()}
        : confirm ? new String[] {"official"} : VerifyMode.twins(TWINS);
    int runs = confirm ? 1 : VerifyMode.runs();
    if (variant != null && variant.launch.equals("knot"))
      ServerLockstepKnot.prepare(root, classes, variant, game.officialJar(root));
    String covTwin = variant == null ? ServerLockstepCoverage.targetTwin() : variant.twin();
    int batch = Integer.parseInt(System.getenv().getOrDefault("WORLDLINE_LOCKSTEP_PROCESSES", "2"));
    require(batch >= 1 && batch <= 4, "WORLDLINE_LOCKSTEP_PROCESSES must be 1..4");
    List<Process> processes = new ArrayList<>();
    List<Path> traces = new ArrayList<>();
    List<String> labels = new ArrayList<>();
    Path kept = out.resolve(name + ".trace");
    boolean reference = (VerifyMode.fast() || confirm) && frozen != null && Files.isRegularFile(kept)
        && frozen.equals(HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(kept))));
    for (String twin : twins)
      for (int run = 1; run <= runs; run++) {
        if (processes.size() % batch == 0)
          for (int index = 0; index < processes.size(); index++)
            ServerLockstepProcesses.finish(processes, traces, index);
        Path world = out.resolve("runs/" + name + "-" + twin + "-" + run), trace;
        if (Files.exists(world)) SafeTreeDelete.delete(world);
        Files.createDirectories(world);
        trace = out.resolve(name + "-" + twin + "-" + run + ".trace");
        Map<String, String> mode = reference ? ServerLockstepProcesses.reference(kept)
            : traces.isEmpty() ? Map.of() : ServerLockstepProcesses.HASH_ONLY;
        traces.add(trace);
        labels.add(twin + "-" + run);
        boolean coverage = ServerLockstepCoverage.enabled() && twin.equals(covTwin) && run == 1;
        processes.add(launch(classes, twin, script, trace, world,
            coverage ? ServerLockstepCoverage.agentOptions(root, out, name) : List.of(),
            coverage ? ServerLockstepCoverage.policyLines(root) : List.of(), variant, mode));
      }
    for (int index = 0; index < processes.size(); index++)
      ServerLockstepProcesses.finish(processes, traces, index);
    String sha = ServerLockstepProcesses.sha(traces.get(0));
    require(reference || sha.equals(HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(traces.get(0))))),
        "the written trace " + traces.get(0) + " does not carry the hash its twin printed");
    for (int index = 1; index < traces.size(); index++)
      if (!ServerLockstepProcesses.sha(traces.get(index)).equals(sha)) { // run it again, written, to show where
        String[] label = labels.get(index).split("-(?=[0-9]+$)");
        Path world = out.resolve("runs/" + name + "-" + labels.get(index));
        SafeTreeDelete.delete(world);
        Files.createDirectories(world);
        ServerLockstepProcesses.finish(List.of(launch(classes, label[0], script, traces.get(index), world, List.of(),
            List.of(), variant, Map.of())), List.of(traces.get(index)), 0);
        throw new IllegalStateException("lockstep traces differ: " + traces.get(0) + " vs " + traces.get(index)
            + " (first line " + ServerLockstepProcesses.firstDifference(traces.get(0), traces.get(index)) + ")");
      }
    if (ServerLockstepCoverage.enabled())
      synchronized (ServerLockstep.class) {
        if (variant == null) ServerLockstepCoverage.report(root, out, name, game);
        else ServerLockstepModCoverage.report(root, out, name, game, variant);
      }
    // keep one agreed copy for local consumers (a fast reference already is one); drop the other runs
    if (!reference)
      Files.move(traces.get(0), kept, StandardCopyOption.REPLACE_EXISTING);
    for (int index = 1; index < traces.size(); index++)
      Files.deleteIfExists(traces.get(index));
    for (String twin : twins)
      for (int run = 1; run <= 2; run++) {
        Path world = out.resolve("runs/" + name + "-" + twin + "-" + run);
        if (Files.exists(world)) SafeTreeDelete.delete(world);
      }
    return sha;
  }

  Process launch(Path classes, String side, Path script, Path trace, Path world, List<String> agent,
      List<String> extraPolicy, ServerLockstepVariant variant, Map<String, String> mode) throws IOException {
    Path workspace = twin.isModular() ? game.mappedBin(root) : mappedR8, official = game.officialJar(root);
    String gameCp = side.equals("mapped") ? workspace + java.io.File.pathSeparator + classes.resolve("resources")
        : official.toString();
    List<String> policy = new ArrayList<>(ServerLockstepKnot.policy(game, side, variant));
    policy.addAll(extraPolicy);
    if (variant != null) policy.addAll(variant.prepare(world));
    if (variant != null && variant.launch.equals("knot")) {
      Path twinDir = ServerLockstepKnot.preparedTwin(variant);
      List<String> options = ServerLockstepAgent.options(agentJar, twinDir, List.of(), policy, world);
      List<String> knot = ServerLockstepKnot.command(classes, variant, official, game.jvmOptions(), options, agent,
          script, trace, world, twin);
      return ServerLockstepProcesses.start(knot, world, trace, mode);
    }
    if (variant != null) // jar-mod install order: the overlays shadow the official classes they replace
      for (Path overlay : variant.overlays(world).reversed())
        gameCp = overlay + java.io.File.pathSeparator + gameCp;
    String main = side.equals("mapped") ? "MappedLockstepMain" : "OfficialLockstepMain";
    List<String> command = new ArrayList<>(List.of(twin.executable(), "-Xmx1g"));
    if (twin.isModular()) {
      command.addAll(List.of("--add-exports", ASM + "=ALL-UNNAMED", "--add-exports", ASM + ".tree=ALL-UNNAMED",
          "--add-opens", "java.base/java.util=ALL-UNNAMED", "--add-opens", "java.base/java.lang=ALL-UNNAMED"));
      if (variant != null) // ModLoader adds mod archives through URLClassLoader.addURL
        command.addAll(List.of("--add-opens", "java.base/java.net=ALL-UNNAMED"));
    }
    command.add("-Djava.awt.headless=true");
    command.addAll(game.jvmOptions());
    if (ServerLockstepSensitivity.observesLight(script)) command.add("-Dlockstep.observeLight=true");
    List<Path> gamePaths = side.equals("mapped") ? List.of(workspace) : List.of(official);
    command.addAll(ServerLockstepAgent.options(agentJar, classes.resolve(side), gamePaths, policy, world));
    command.addAll(agent); // after LockstepAgent, so JaCoCo instruments the rewritten classes
    command.addAll(List.of("-cp", classes.resolve("launcher").toString(), "LockstepLauncher",
        classes.resolve(side) + java.io.File.pathSeparator + gameCp, main, script.toString(),
        trace.toString(), world.toString()));
    return ServerLockstepProcesses.start(command, world, trace, mode);
  }

  private List<Path> evidenceScripts() throws IOException {
    Path evidence = VerifyMode.evidence(game.evidence(root));
    try (Stream<Path> files = Files.list(evidence)) {
      List<Path> scripts = new ArrayList<>(
          files.filter(path -> path.toString().endsWith(".script")).sorted().toList());
      require(!scripts.isEmpty(), "no evidence scripts under " + root.relativize(evidence));
      return scripts;
    }
  }

  static String stem(Path script) {
    String name = script.getFileName().toString();
    return name.endsWith(".script") ? name.substring(0, name.length() - ".script".length()) : name;
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new IllegalStateException(message);
  }
}
