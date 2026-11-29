import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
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
 * WORLDLINE_LOCKSTEP_SCRIPT=PATH java tools/harness/Gate.java --server-lockstep run
 * WORLDLINE_LOCKSTEP_COVERAGE=1 ...                               # plus JaCoCo of the official JAR
 * </pre>
 */
public final class ServerLockstep {
  static final String EVIDENCE = "tools/harness/lockstep/evidence";
  private static final String[] TWINS = {"mapped", "official"};
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private final Path root = Path.of("").toAbsolutePath().normalize();
  private final Path out = root.resolve(".worldline/lockstep");

  public static void main(String[] arguments) {
    try {
      if (arguments.length != 1)
        throw new IllegalArgumentException("usage: ServerLockstep verify|freeze|run|NAME|generate-SEED");
      new ServerLockstep().execute(arguments[0]);
    } catch (Exception error) {
      System.err.println("server lockstep failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(String selector) throws Exception {
    require(Runtime.version().feature() == 21, "the lockstep oracle is pinned to JDK 21 (HashSet order)");
    Files.createDirectories(out);
    Path classes = build();
    if (selector.equals("verify") || selector.equals("freeze")) {
      for (Path script : evidenceScripts())
        evidence(classes, script, selector.equals("freeze"));
      return;
    }
    Path script;
    if (selector.startsWith("generate-")) {
      String[] parts = selector.split("-");
      require(parts.length == 2 || parts.length == 3, "use generate-SEED or generate-SEED-TICKS");
      long seed = Long.parseLong(parts[1]);
      int ticks = parts.length == 3 ? Integer.parseInt(parts[2]) : 200;
      script = out.resolve("generated-" + seed + "-" + ticks + ".script");
      Files.writeString(script, ServerLockstepScripts.generate(seed, ticks), StandardCharsets.UTF_8);
      System.out.println("  generated script: " + root.relativize(script));
    } else if (selector.equals("run")) {
      String path = System.getenv("WORLDLINE_LOCKSTEP_SCRIPT");
      require(path != null && !path.isBlank(), "run needs WORLDLINE_LOCKSTEP_SCRIPT=PATH");
      script = root.resolve(path).normalize();
    } else {
      script = root.resolve(EVIDENCE).resolve(selector + ".script");
    }
    require(Files.isRegularFile(script), "script not found: " + script);
    String sha = agree(classes, script);
    System.out.println("server lockstep: twins MATCH, trace sha256 " + sha);
  }

  /**
   * Checks (or with freeze, rewrites) NAME.sha256 next to an evidence script. A script containing
   * the line "# lockstep: publish-trace" also publishes its full trace as NAME.trace. The agreed
   * trace is always left at .worldline/lockstep/NAME.trace for local consumers.
   */
  private void evidence(Path classes, Path script, boolean freeze) throws Exception {
    String name = stem(script);
    String sha = agree(classes, script);
    Path trace = script.resolveSibling(name + ".trace"), frozen = script.resolveSibling(name + ".sha256");
    Path produced = out.resolve(name + "-mapped-1.trace");
    Files.copy(produced, out.resolve(name + ".trace"), StandardCopyOption.REPLACE_EXISTING);
    boolean publish = Files.readAllLines(script).contains("# lockstep: publish-trace");
    if (freeze) {
      if (publish)
        Files.copy(produced, trace, StandardCopyOption.REPLACE_EXISTING);
      Files.writeString(frozen, sha + "\n", StandardCharsets.UTF_8);
      System.out.println("  froze " + name + ": " + sha);
      return;
    }
    require(Files.isRegularFile(frozen), "frozen hash is missing: " + root.relativize(frozen));
    String expected = Files.readString(frozen, StandardCharsets.UTF_8).trim();
    require(expected.equals(sha), name + " diverged from its frozen sha256 " + expected + ": " + sha);
    require(!publish || Files.isRegularFile(trace) && Files.mismatch(trace, produced) == -1,
        "published " + root.relativize(trace) + " differs from the run");
    System.out.println("  " + name + ": 4 processes, twins MATCH, frozen sha256 " + sha);
  }

  /** Runs both twins twice in parallel and returns the single agreed trace hash. */
  private String agree(Path classes, Path script) throws Exception {
    String name = stem(script);
    List<Process> processes = new ArrayList<>();
    List<Path> traces = new ArrayList<>();
    for (String twin : TWINS)
      for (int run = 1; run <= 2; run++) {
        Path world = out.resolve("runs/" + name + "-" + twin + "-" + run), trace;
        if (Files.exists(world))
          SafeTreeDelete.delete(world);
        Files.createDirectories(world);
        trace = out.resolve(name + "-" + twin + "-" + run + ".trace");
        traces.add(trace);
        boolean coverage = ServerLockstepCoverage.enabled() && twin.equals("official") && run == 1;
        processes.add(launch(classes, twin, script, trace, world,
            coverage ? ServerLockstepCoverage.agentOptions(root, out, name) : List.of()));
      }
    for (int index = 0; index < processes.size(); index++) {
      Process process = processes.get(index);
      if (!process.waitFor(900, TimeUnit.SECONDS)) {
        processes.forEach(Process::destroyForcibly);
        throw new IllegalStateException("lockstep twin timed out: " + traces.get(index));
      }
      require(process.exitValue() == 0, "lockstep twin failed (see " + traces.get(index) + ".log)");
    }
    for (Path trace : traces)
      require(Files.mismatch(traces.get(0), trace) == -1, "lockstep traces differ: " + traces.get(0)
          + " vs " + trace + " (first line " + firstDifference(traces.get(0), trace) + ")");
    if (ServerLockstepCoverage.enabled())
      ServerLockstepCoverage.report(root, out, name, officialJar());
    return HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(traces.get(0))));
  }

  private Process launch(Path classes, String twin, Path script, Path trace, Path world, List<String> agent)
      throws IOException {
    Path workspace = root.resolve("local/workspaces/b1.7.3/minecraft_server/bin");
    String game = twin.equals("mapped") ? workspace + java.io.File.pathSeparator + classes.resolve("resources")
        : officialJar().toString();
    String main = twin.equals("mapped") ? "MappedLockstepMain" : "OfficialLockstepMain";
    List<String> command = new ArrayList<>(List.of(java("java"), "--add-exports", ASM + "=ALL-UNNAMED",
        "--add-exports", ASM + ".tree=ALL-UNNAMED", "--add-opens", "java.base/java.util=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED", "-Djava.awt.headless=true"));
    command.addAll(agent);
    command.addAll(List.of("-cp", classes.resolve("launcher").toString(), "LockstepLauncher",
        classes.resolve(twin) + java.io.File.pathSeparator + game, main, script.toString(),
        trace.toString(), world.toString()));
    Path log = trace.resolveSibling(trace.getFileName() + ".log");
    return new ProcessBuilder(command).directory(world.toFile()).redirectErrorStream(true)
        .redirectOutput(log.toFile()).start();
  }

  private Path build() throws Exception {
    Path classes = out.resolve("classes");
    if (Files.exists(classes))
      SafeTreeDelete.delete(classes);
    Path lockstep = root.resolve("tools/harness/lockstep");
    Path mapped = root.resolve("local/workspaces/b1.7.3/minecraft_server/bin");
    require(Files.isRegularFile(mapped.resolve("net/minecraft/src/World.class")),
        "mapped server classes are missing; run a server smoke once so RetroMCP recompiles them");
    Path official = officialJar();
    List<Path> common = sources(lockstep.resolve("common"));
    common.add(root.resolve("tools/harness/HexDigest.java"));
    javac(classes.resolve("launcher"), null, sources(lockstep.resolve("launcher")), true);
    List<Path> mappedSources = new ArrayList<>(common);
    mappedSources.addAll(sources(lockstep.resolve("mapped")));
    javac(classes.resolve("mapped"), mapped, mappedSources, false);
    List<Path> officialSources = new ArrayList<>(common);
    officialSources.addAll(sources(lockstep.resolve("official")));
    javac(classes.resolve("official"), official, officialSources, false);
    extractResources(official, classes.resolve("resources"));
    return classes;
  }

  private void javac(Path output, Path classpath, List<Path> sources, boolean internalAsm) throws Exception {
    Files.createDirectories(output);
    List<String> command = new ArrayList<>(List.of(java("javac"), "-encoding", "UTF-8", "-Xlint:all",
        "-Werror", "-d", output.toString()));
    if (internalAsm)
      command.addAll(List.of("--add-exports", ASM + "=ALL-UNNAMED", "--add-exports", ASM + ".tree=ALL-UNNAMED"));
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

  private Path officialJar() throws IOException {
    Properties descriptor = new Properties();
    try (InputStream in = Files.newInputStream(root.resolve("artifacts/minecraft-b1.7.3-server.properties"))) {
      descriptor.load(in);
    }
    Path jar = root.resolve(descriptor.getProperty("local.path"));
    require(Files.isRegularFile(jar), "official server JAR is missing: " + jar);
    String sha = HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(jar)));
    require(sha.equals(descriptor.getProperty("expected.sha256")),
        "official server JAR does not match its descriptor sha256");
    return jar;
  }

  private List<Path> evidenceScripts() throws IOException {
    try (Stream<Path> files = Files.list(root.resolve(EVIDENCE))) {
      List<Path> scripts = new ArrayList<>(
          files.filter(path -> path.toString().endsWith(".script")).sorted().toList());
      require(!scripts.isEmpty(), "no evidence scripts under " + EVIDENCE);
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
