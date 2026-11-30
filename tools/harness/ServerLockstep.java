import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Server lockstep oracle: runs a lockstep script through the mapped twin (recompiled RetroMCP
 * server) and the official twin (untouched server JAR), each twice, and requires four
 * byte-identical per-tick traces. See docs/SERVER_LOCKSTEP.md.
 *
 * <pre>
 * java tools/harness/Gate.java --server-lockstep verify          # every frozen evidence script
 * java tools/harness/Gate.java --server-lockstep freeze          # rewrite the frozen evidence
 * java tools/harness/Gate.java --server-lockstep NAME            # one evidence script, unfrozen
 * java tools/harness/Gate.java --server-lockstep generate-SEED[-TICKS] # generated (200 ticks)
 * java tools/harness/Gate.java --server-lockstep world-SEED[-TICKS]    # version-2 generator (400)
 * java tools/harness/Gate.java --server-lockstep suite-SEED-N-TICKS    # write N generated evidence scripts
 * WORLDLINE_LOCKSTEP_SCRIPT=PATH java tools/harness/Gate.java --server-lockstep run
 * java tools/harness/Gate.java --server-lockstep verify-VARIANT  # a mod variant (freeze-VARIANT)
 * WORLDLINE_LOCKSTEP_COVERAGE=1 ...                               # plus JaCoCo of the official JAR
 * </pre>
 */
public final class ServerLockstep {
  static final String EVIDENCE = "tools/harness/lockstep/evidence";
  private static final String[] TWINS = {"mapped", "official"};
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private final Path root = Path.of("").toAbsolutePath().normalize();
  private final ServerLockstepGame game;
  private final Path out;

  ServerLockstep() {
    this("b1.7.3");
  }

  ServerLockstep(String gameId) {
    game = ServerLockstepGame.of(gameId);
    out = game.out(root);
  }

  public static void main(String[] arguments) {
    try {
      String selector = null, gameId = System.getenv().getOrDefault("WORLDLINE_LOCKSTEP_GAME", "b1.7.3");
      for (int index = 0; index < arguments.length; index++) {
        if (arguments[index].equals("--game") && index + 1 < arguments.length) {
          gameId = arguments[++index];
        } else if (selector == null) {
          selector = arguments[index];
        } else {
          throw new IllegalArgumentException(
              "usage: ServerLockstep SELECTOR [--game b1.7.3|1.2.5]");
        }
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
    Files.createDirectories(out);
    Path classes = build();
    if (selector.startsWith("verify-") || selector.startsWith("freeze-")) {
      ServerLockstepVariants.run(this, root, classes, selector.substring(7), selector.startsWith("freeze-"));
      return;
    }
    if (selector.equals("verify") || selector.equals("freeze")) {
      List<Path> scripts = evidenceScripts();
      int parallel = Integer.parseInt(System.getenv().getOrDefault("WORLDLINE_LOCKSTEP_PARALLEL", "1"));
      require(parallel >= 1 && parallel <= 4, "WORLDLINE_LOCKSTEP_PARALLEL must be 1..4");
      require(parallel == 1 || !ServerLockstepCoverage.enabled(), "coverage runs one script at a time");
      var pool = java.util.concurrent.Executors.newFixedThreadPool(parallel);
      List<java.util.concurrent.Future<String>> results = new ArrayList<>();
      for (Path script : scripts)
        results.add(pool.submit(() -> evidence(classes, script, selector.equals("freeze"))));
      pool.shutdown();
      List<String> failures = new ArrayList<>();
      for (var result : results)
        try {
          System.out.print(result.get());
        } catch (java.util.concurrent.ExecutionException error) {
          failures.add(error.getCause().getMessage());
        }
      require(failures.isEmpty(), String.join("; ", failures));
      if (ServerLockstepCoverage.enabled())
        ServerLockstepCoverage.aggregate(root, out, scripts.stream().map(ServerLockstep::stem).toList(),
            game, game.evidence(root).resolve("coverage.tsv"));
      return;
    }
    if (selector.startsWith("suite-")) {
      String[] parts = selector.split("-");
      require(parts.length == 4, "use suite-SEED-N-TICKS");
      long seed = Long.parseLong(parts[1]);
      int count = Integer.parseInt(parts[2]), ticks = Integer.parseInt(parts[3]);
      Files.createDirectories(game.evidence(root));
      for (int index = 0; index < count; index++) {
        Path target = game.evidence(root).resolve("generated-" + (seed + index) + ".script");
        Files.writeString(target, ServerLockstepScripts.world(classes, seed + index, ticks, game.id),
            StandardCharsets.UTF_8);
        System.out.println("  wrote " + root.relativize(target));
      }
      return;
    }
    Path script = ServerLockstepScripts.selected(root, out, classes, selector, game.id);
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
  private String evidence(Path classes, Path script, boolean freeze) throws Exception {
    String name = stem(script);
    String sha = agree(classes, script, null);
    Path trace = script.resolveSibling(name + ".trace"), frozen = script.resolveSibling(name + ".sha256");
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
    require(expected.equals(sha), name + " diverged from its frozen sha256 " + expected + ": " + sha);
    require(!publish || Files.isRegularFile(trace) && Files.mismatch(trace, produced) == -1,
        "published " + root.relativize(trace) + " differs from the run");
    return "  " + name + ": 4 processes, twins MATCH, frozen sha256 " + sha + "\n";
  }

  /**
   * Runs both twins twice and returns the single agreed trace hash. At most
   * WORLDLINE_LOCKSTEP_PROCESSES (default 2) twin JVMs run at once, each with -Xmx1g. A mod variant
   * runs the official twin twice: its loader overlays carry official names only.
   */
  String agree(Path classes, Path script, ServerLockstepVariant variant) throws Exception {
    String name = (variant == null ? "" : variant.id + "-") + stem(script);
    String[] twins = variant == null ? TWINS : new String[] {variant.twin()};
    if (variant != null && variant.launch.equals("knot"))
      ServerLockstepKnot.prepare(root, classes, variant, game.officialJar(root));
    require(variant == null || !ServerLockstepCoverage.enabled(), "coverage measures vanilla runs only");
    int batch = Integer.parseInt(System.getenv().getOrDefault("WORLDLINE_LOCKSTEP_PROCESSES", "2"));
    require(batch >= 1 && batch <= 4, "WORLDLINE_LOCKSTEP_PROCESSES must be 1..4");
    List<Process> processes = new ArrayList<>();
    List<Path> traces = new ArrayList<>();
    for (String twin : twins)
      for (int run = 1; run <= 2; run++) {
        if (processes.size() % batch == 0)
          for (int index = 0; index < processes.size(); index++)
            finish(processes, traces, index);
        Path world = out.resolve("runs/" + name + "-" + twin + "-" + run), trace;
        if (Files.exists(world))
          SafeTreeDelete.delete(world);
        Files.createDirectories(world);
        trace = out.resolve(name + "-" + twin + "-" + run + ".trace");
        traces.add(trace);
        boolean coverage = ServerLockstepCoverage.enabled()
            && twin.equals(ServerLockstepCoverage.targetTwin()) && run == 1;
        processes.add(launch(classes, twin, script, trace, world,
            coverage ? ServerLockstepCoverage.agentOptions(root, out, name) : List.of(),
            coverage ? ServerLockstepCoverage.policyLines(root) : List.of(), variant));
      }
    for (int index = 0; index < processes.size(); index++)
      finish(processes, traces, index);
    for (Path trace : traces)
      require(Files.mismatch(traces.get(0), trace) == -1, "lockstep traces differ: " + traces.get(0)
          + " vs " + trace + " (first line " + firstDifference(traces.get(0), trace) + ")");
    if (ServerLockstepCoverage.enabled())
      synchronized (ServerLockstep.class) {
        ServerLockstepCoverage.report(root, out, name, game);
      }
    String sha = HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(traces.get(0))));
    // keep one agreed copy for local consumers; drop the other runs and their worlds
    Files.move(traces.get(0), out.resolve(name + ".trace"), StandardCopyOption.REPLACE_EXISTING);
    for (int index = 1; index < traces.size(); index++)
      Files.deleteIfExists(traces.get(index));
    for (String twin : twins)
      for (int run = 1; run <= 2; run++) {
        Path world = out.resolve("runs/" + name + "-" + twin + "-" + run);
        if (Files.exists(world))
          SafeTreeDelete.delete(world);
      }
    return sha;
  }

  private static void finish(List<Process> processes, List<Path> traces, int index) throws Exception {
    Process process = processes.get(index);
    if (!process.waitFor(3600, TimeUnit.SECONDS)) { // a Knot twin rebuilds flattened chunks: slower
      processes.forEach(Process::destroyForcibly);
      throw new IllegalStateException("lockstep twin timed out: " + traces.get(index));
    }
    require(process.exitValue() == 0, "lockstep twin failed (see " + traces.get(index) + ".log)");
  }

  private Process launch(Path classes, String twin, Path script, Path trace, Path world, List<String> agent,
      List<String> extraPolicy, ServerLockstepVariant variant) throws IOException {
    Path workspace = game.mappedBin(root), official = game.officialJar(root);
    String gameCp = twin.equals("mapped") ? workspace + java.io.File.pathSeparator + classes.resolve("resources")
        : official.toString();
    List<String> policy = new ArrayList<>(game.policyLines(twin));
    policy.addAll(extraPolicy);
    if (variant != null)
      policy.addAll(variant.prepare(world));
    if (variant != null && variant.launch.equals("knot")) {
      List<String> options = ServerLockstepAgent.options(classes, classes.resolve(twin), List.of(), policy, world);
      return start(ServerLockstepKnot.command(classes, variant, official, options, script, trace, world), world,
          trace);
    }
    if (variant != null) // jar-mod install order: the overlays shadow the official classes they replace
      for (Path overlay : variant.overlays(world).reversed())
        gameCp = overlay + java.io.File.pathSeparator + gameCp;
    String main = twin.equals("mapped") ? "MappedLockstepMain" : "OfficialLockstepMain";
    List<String> command = new ArrayList<>(List.of(java("java"), "-Xmx1g", "--add-exports", ASM + "=ALL-UNNAMED",
        "--add-exports", ASM + ".tree=ALL-UNNAMED", "--add-opens", "java.base/java.util=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED", "-Djava.awt.headless=true"));
    List<Path> gamePaths = twin.equals("mapped") ? List.of(workspace) : List.of(official);
    if (variant != null) // ModLoader adds mod archives through URLClassLoader.addURL
      command.addAll(List.of("--add-opens", "java.base/java.net=ALL-UNNAMED"));
    command.addAll(ServerLockstepAgent.options(classes, classes.resolve(twin), gamePaths, policy, world));
    command.addAll(agent); // after LockstepAgent, so JaCoCo instruments the rewritten classes
    command.addAll(List.of("-cp", classes.resolve("launcher").toString(), "LockstepLauncher",
        classes.resolve(twin) + java.io.File.pathSeparator + gameCp, main, script.toString(),
        trace.toString(), world.toString()));
    return start(command, world, trace);
  }

  private static Process start(List<String> command, Path world, Path trace) throws IOException {
    Path log = trace.resolveSibling(trace.getFileName() + ".log");
    ProcessBuilder builder = new ProcessBuilder(command).directory(world.toFile()).redirectErrorStream(true)
        .redirectOutput(log.toFile());
    for (String name : List.of("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY"))
      builder.environment().remove(name);
    return builder.start();
  }

  private Path build() throws Exception {
    Path classes = out.resolve("classes");
    if (Files.exists(classes))
      SafeTreeDelete.delete(classes);
    Path lockstep = root.resolve("tools/harness/lockstep");
    Path mapped = game.mappedBin(root);
    require(Files.isRegularFile(mapped.resolve("net/minecraft/src/World.class")),
        "mapped server classes are missing for " + game.id + ": " + mapped);
    Path official = game.officialJar(root);
    List<Path> common = sources(lockstep.resolve("common"));
    common.add(root.resolve("tools/harness/HexDigest.java"));
    javac(classes.resolve("launcher"), null, sources(lockstep.resolve("launcher")), false);
    List<Path> agent = sources(lockstep.resolve("agent"));
    agent.add(root.resolve("tools/harness/HexDigest.java"));
    javac(classes.resolve("agent"), null, agent, true);
    ServerLockstepAgent.jar(classes);
    javac(classes.resolve("generator"), null, sources(lockstep.resolve("generator")), false);
    List<Path> mappedSources = new ArrayList<>(common);
    mappedSources.addAll(sources(lockstep.resolve(game.mappedSources)));
    javac(classes.resolve("mapped"), mapped, mappedSources, false);
    List<Path> officialSources = new ArrayList<>(common);
    officialSources.addAll(sources(lockstep.resolve(game.officialSources)));
    javac(classes.resolve("official"), official, officialSources, false);
    extractResources(official, classes.resolve("resources"));
    return classes;
  }

  private void javac(Path output, Path classpath, List<Path> sources, boolean internalAsm) throws Exception {
    Files.createDirectories(output);
    List<String> command = new ArrayList<>(List.of(java("javac"), "-J-Xmx1g", "-encoding", "UTF-8", "-Xlint:all",
        "-Werror", "-d", output.toString()));
    if (internalAsm)
      command.addAll(List.of("--add-exports", ASM + "=ALL-UNNAMED", "--add-exports", ASM + ".tree=ALL-UNNAMED"));
    else if (classpath == null)
      command.addAll(List.of("--release", "21"));
    else
      command.addAll(List.of("--release", "21", "-cp", classpath.toString()));
    sources.forEach(source -> command.add(source.toString()));
    ProcessCapture.require(root, command, 180);
  }

  /** Copies the official JAR's non-class resources (lang, achievements) for the mapped twin. */
  private static void extractResources(Path jar, Path output) throws IOException {
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        String name = entry.getName();
        if (entry.isDirectory() || name.endsWith(".class") || name.startsWith("META-INF/") || name.contains(".."))
          continue;
        Path target = output.resolve(name);
        Files.createDirectories(target.getParent());
        Files.write(target, zip.readAllBytes());
      }
    }
  }

  private List<Path> evidenceScripts() throws IOException {
    Path evidence = game.evidence(root);
    try (Stream<Path> files = Files.list(evidence)) {
      List<Path> scripts = new ArrayList<>(
          files.filter(path -> path.toString().endsWith(".script")).sorted().toList());
      require(!scripts.isEmpty(), "no evidence scripts under " + root.relativize(evidence));
      return scripts;
    }
  }

  private static List<Path> sources(Path directory) throws IOException {
    try (Stream<Path> files = Files.list(directory)) {
      return new ArrayList<>(files.filter(path -> path.toString().endsWith(".java")).sorted().toList());
    }
  }

  private static String firstDifference(Path left, Path right) throws IOException {
    List<String> a = Files.readAllLines(left), b = Files.readAllLines(right);
    for (int index = 0; index < Math.min(a.size(), b.size()); index++)
      if (!a.get(index).equals(b.get(index)))
        return (index + 1) + ": " + a.get(index) + " | " + b.get(index);
    return Math.min(a.size(), b.size()) + 1 + ": length";
  }

  private static String stem(Path script) {
    String name = script.getFileName().toString();
    return name.endsWith(".script") ? name.substring(0, name.length() - ".script".length()) : name;
  }

  private static String java(String tool) {
    Path home = Path.of(System.getProperty("java.home"));
    return home.resolve("bin").resolve(tool).toString();
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
