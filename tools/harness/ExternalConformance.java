import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Runs frozen black-box server smokes against a reimplementation instead of the official JAR.
 *
 * <p>{@code WORLDLINE_EXTERNAL_SERVER} names the server executable; B173ServerProcess launches it
 * in each smoke workspace. Every scenario runs once and its signal and signature are compared with
 * the frozen official values. This is a consumer-side conformance report: it never verifies or
 * records qualification proofs, never touches the smoke cache, and never writes into smokes/.
 */
public final class ExternalConformance {
  private final Path root = Path.of("").toAbsolutePath().normalize();
  private final ProtocolCandidateRun capture = new ProtocolCandidateRun(root);
  private final Path out = capture.out;
  private boolean qualifying;
  private Path twinServerWrapper;
  private final Map<String, Path> sharedInputs = new ConcurrentHashMap<>();

  public static void main(String[] arguments) {
    try {
      if (arguments.length == 1 && arguments[0].startsWith("--qualify=")) {
        VerifyMode.require(false, "--qualify");
        if (System.getenv("WORLDLINE_EXTERNAL_SERVER") != null)
          throw new IllegalStateException("--qualify runs the official JAR; unset WORLDLINE_EXTERNAL_SERVER");
        if (!arguments[0].equals("--qualify=vanilla/protocol"))
          throw new IllegalArgumentException("only the vanilla protocol domain is qualifiable here");
        System.exit(new ExternalConformance().qualify());
      }
      if (arguments.length != 1)
        throw new IllegalArgumentException("usage: ExternalConformance <smoke-id|server|--qualify=vanilla/protocol>");
      String server = System.getenv("WORLDLINE_EXTERNAL_SERVER");
      if (server == null || server.isEmpty() || !Files.isExecutable(Path.of(server)))
        throw new IllegalStateException("WORLDLINE_EXTERNAL_SERVER must name an executable");
      System.exit(new ExternalConformance().execute(arguments[0]));
    } catch (Exception error) {
      System.err.println("external conformance failed: " + error.getMessage());
      System.exit(2);
    }
  }

  private int execute(String selector) throws Exception {
    List<String> ids = capture.enabled && selector.equals("selection") ? capture.selection()
        : selector.equals("server") ? serverSmokes() : List.of(selector.split(","));
    Files.createDirectories(out);
    capture.prepare();
    StringBuilder report = new StringBuilder("smoke\tresult\tdetail\n");
    int passed = 0;
    ExecutorService pool = Executors.newFixedThreadPool(envInt(
        "WORLDLINE_EXTERNAL_JOBS", 1, 1, 16));
    try {
      List<Future<String>> lines = new ArrayList<>();
      for (String id : ids) lines.add(pool.submit(() -> result(id)));
      for (Future<String> future : lines) {
        String line = future.get();
        if (line.split("\t", 3)[1].equals("PASS")) passed++;
        report.append(line).append('\n');
        System.out.println("WORLDLINE_EXTERNAL_CONFORMANCE=" + line);
      }
    } finally {
      pool.shutdownNow();
    }
    Files.writeString(out.resolve("report.tsv"), report.toString(), StandardCharsets.UTF_8);
    System.out.println("external conformance: " + passed + "/" + ids.size() + " passed; report "
        + root.relativize(out.resolve("report.tsv")));
    return passed == ids.size() ? 0 : 1;
  }

  /**
   * Replays the protocol suite against the official server JAR and writes one receipt for it. Rows come
   * from {@code evidence/b1.7.3/vanilla/protocol/suite.tsv}; {@code WORLDLINE_QUALIFY_ONLY} (a regex over
   * smoke IDs) runs a representative subset, which the receipt records as such.
   */
  private int qualify() throws Exception {
    Path suite = root.resolve("evidence/b1.7.3/vanilla/protocol/suite.tsv");
    String only = System.getenv().getOrDefault("WORLDLINE_QUALIFY_ONLY", ".*");
    List<String> ids = new ArrayList<>();
    int rows = 0;
    for (String line : Files.readAllLines(suite, StandardCharsets.UTF_8)) {
      String[] cells = line.split("\t", 4);
      if (line.startsWith("#") || cells[0].equals("smoke")) continue;
      rows++;
      if (cells[1].equals("DataDrivenCycle") && cells[0].matches(only)) ids.add(cells[0]);
      if (!cells[2].equals(DataDrivenSupport.value(descriptor(cells[0]), "expected.signature")))
        throw new IllegalStateException("suite row drifted from its smoke: " + cells[0]);
    }
    if (ids.isEmpty()) throw new IllegalStateException("WORLDLINE_QUALIFY_ONLY selects no rows");
    String commit = head();
    TwinJava twin = TwinJava.resolve();
    if (twin.isCustom())
      twinServerWrapper = twin.writeServerLauncher(out.resolve("twin-server.sh"),
          root.resolve("local/artifacts/minecraft-b1.7.3-server.jar"), JvmThroughput.flags());
    qualifying = true;
    int exit = execute(String.join(",", ids));
    String report = Files.readString(out.resolve("report.tsv"), StandardCharsets.UTF_8);
    long passed = report.lines().filter(line -> line.contains("\tPASS\t")).count();
    List<String> receipt = List.of("schema=1", "game=b1.7.3", "variant=vanilla", "domain=protocol",
        "suite.sha256=" + HexDigest.sha256Hex(Files.readAllBytes(suite)),
        "official.server.sha256=" + HexDigest.sha256Hex(Files.readAllBytes(root.resolve(
            "local/artifacts/minecraft-b1.7.3-server.jar"))),
        "jdk=" + System.getProperty("java.runtime.version"), "rows=" + rows,
        "replayed=" + ids.size(), "passed=" + passed, "failed=" + (ids.size() - passed),
        "subset=" + (only.equals(".*") ? "none" : only), "commit=" + commit);
    if (!"1".equals(System.getenv("WORLDLINE_QUALIFY_COMPILE_ONLY")) && !twin.isCustom())
      Files.write(root.resolve("evidence/b1.7.3/vanilla/protocol/receipt.properties"), receipt,
          StandardCharsets.UTF_8);
    System.out.println("protocol receipt: " + passed + "/" + ids.size() + " replayed rows match");
    return exit;
  }

  private String head() throws Exception {
    Process git = new ProcessBuilder("git", "rev-parse", "HEAD").directory(root.toFile()).start();
    String sha = new String(git.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
    if (git.waitFor() != 0 || !sha.matches("[0-9a-f]{40}")) throw new IllegalStateException("no HEAD");
    return sha;
  }

  private Properties descriptor(String id) throws Exception {
    Properties config = new Properties();
    DataDrivenSupport.load(root.resolve("smokes").resolve(id).resolve("smoke.properties"), config);
    return config;
  }

  /** One report line: id, PASS or FAIL, and what differed. */
  private String result(String id) {
    String detail;
    boolean ok;
    try {
      detail = check(id);
      ok = detail.isEmpty();
    } catch (Exception error) {
      ok = false;
      detail = oneLine(error.getMessage());
    }
    return id + "\t" + (ok ? "PASS" : "FAIL") + "\t" + detail;
  }

  /** Every declarative official-server smoke. */
  private List<String> serverSmokes() throws Exception {
    List<String> ids = new ArrayList<>();
    try (Stream<Path> dirs = Files.list(root.resolve("smokes"))) {
      for (Path dir : dirs.sorted().toList()) {
        Path file = dir.resolve("smoke.properties");
        if (!Files.isRegularFile(file)) continue;
        Properties p = new Properties();
        DataDrivenSupport.load(file, p);
        if ("tools/smoke/DataDrivenCycle.java".equals(p.getProperty("runner.source"))
            && "server".equals(p.getProperty("atlas.artifact")))
          ids.add(dir.getFileName().toString());
      }
    }
    return ids;
  }

  /** Empty string on a match, otherwise what differed. */
  private String check(String id) throws Exception {
    Properties config = descriptor(id);
    boolean bootstrap = capture.bootstrap(id, config);
    DataDrivenCyclePlan plan = bootstrap ? null : capture.plan(id);
    Path build = out.resolve(id);
    DataDrivenSupport.recreate(root, build);
    if (bootstrap) {
      Path workspace = Files.createDirectory(build.resolve("run"));
      String output = run(capture.bootstrapCommand(id, workspace), timeout(config), build);
      return capture.compare(config, output, "WORLDLINE_M20_OBSERVED=", "WORLDLINE_M20_SIGNATURE=");
    }
    Path classes = compile(plan, id, build);
    if ("1".equals(System.getenv("WORLDLINE_QUALIFY_COMPILE_ONLY"))) return linkRuntime(plan, id, build, classes);
    Path workspace = build.resolve("run");
    DataDrivenSupport.recreate(root, workspace);
    Properties artifact = new Properties();
    DataDrivenSupport.load(root.resolve(plan.artifact), artifact);
    Path jar = root.resolve(DataDrivenSupport.value(artifact, "local.path")).normalize();
    List<String> command = new ArrayList<>(List.of("java", "-classpath",
        classpath(products(plan, plan.runtimeProducts), classes, inputs(plan)), plan.mainClass, jar.toString(),
        workspace.toString(), Integer.toString(DataDrivenSupport.freePort())));
    for (String key : plan.arguments) command.add(DataDrivenSupport.value(config, key));
    String output = run(command, timeout(config), build);
    capture.checkOutput(plan, output);
    return capture.compare(config, output, plan.signalPrefix, plan.signaturePrefix);
  }

  /**
   * Runs one smoke child. On timeout the detail names where the adapter's main thread was blocked
   * (its worldline frames, read with jstack) before the process tree is killed.
   */
  private String run(List<String> command, int timeout, Path build) throws Exception {
    Path log = capture.log(build);
    ProcessBuilder builder = capture.child(command, build, log);
    if (twinServerWrapper != null)
      builder.environment().put("WORLDLINE_EXTERNAL_SERVER", twinServerWrapper.toString());
    // the smoke JVM and the official server the adapter starts from it
    String label = capture.enabled ? "protocol smoke " + build.getFileName() : "protocol smoke";
    long queued = System.nanoTime(), started = 0, finished = 0;
    GameSlots.Reservation slots = GameSlots.reserve(2, label);
    long reserved = System.nanoTime();
    boolean expired = false;
    try {
      Process process = GameSlots.start(builder, label);
      started = System.nanoTime();
      expired = !process.waitFor(timeout, TimeUnit.SECONDS);
      finished = System.nanoTime();
      if (expired) {
        String stuck = stuckAt(process.pid());
        List<ProcessHandle> tree = process.descendants().toList();
        tree.forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
        process.waitFor(10, TimeUnit.SECONDS);
        throw new IllegalStateException("timed out after " + timeout + "s at " + stuck);
      }
      String output = Files.readString(log, StandardCharsets.UTF_8);
      if (process.exitValue() != 0) throw new IllegalStateException("smoke failed: " + tail(output));
      return output;
    } finally {
      slots.close();
      if (capture.enabled) capture.timing(build, reserved - queued, finished - started, timeout, expired);
      else Files.deleteIfExists(log);
    }
  }

  private static String stuckAt(long pid) {
    try {
      Path jstack = Path.of(System.getProperty("java.home"), "bin", "jstack");
      Process dump = new ProcessBuilder(jstack.toString(), Long.toString(pid))
          .redirectErrorStream(true).start();
      String text = new String(dump.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      dump.waitFor(20, TimeUnit.SECONDS);
      // The scenario may run on an attempt thread, not main: report the first thread blocked
      // inside an adapter (worldline.b173*), innermost frames first.
      for (String thread : text.split("\n\n")) {
        List<String> frames = new ArrayList<>();
        for (String line : thread.split("\n")) {
          String trimmed = line.trim();
          if (trimmed.startsWith("at worldline.") && frames.size() < 4)
            frames.add(trimmed.substring(3).replaceAll("\\(.*", ""));
        }
        if (!frames.isEmpty() && frames.get(0).startsWith("worldline.b173")
            && !frames.get(0).contains("ServerLog"))
          return String.join(" < ", frames);
      }
      return "unknown";
    } catch (Exception error) {
      return "unknown";
    }
  }

  /** The exception and cause lines of a failed smoke, then its last lines. */
  private static String tail(String output) {
    String[] lines = output.strip().split("\n");
    List<String> picked = new ArrayList<>();
    for (String line : lines)
      if ((line.contains("Exception") || line.startsWith("Caused by")) && picked.size() < 4)
        picked.add(line.trim());
    for (String line : Arrays.asList(lines).subList(Math.max(0, lines.length - 3), lines.length))
      picked.add(line.trim());
    return String.join(" | ", picked);
  }


  /** Compiles the smoke's own sources against its shared inputs, which {@link #inputs} compiles once. */
  private Path compile(DataDrivenCyclePlan plan, String id, Path build) throws Exception {
    Path output = build.resolve("classes");
    Files.createDirectories(output);
    javac(classpath(products(plan, plan.compileProducts), null, inputs(plan)), output,
        DataDrivenSupport.javaFiles(root.resolve("smokes").resolve(id).resolve("src")));
    return output;
  }

  /**
   * The plan's {@code cycle.inputs} (the adapter and TestKit trees), compiled once per run for each
   * distinct inputs and products pair and shared by every scenario that names the same pair. A
   * scenario's sources cannot shadow these classes: javac rejects a duplicate class, so the shared
   * build yields the same classes the per-scenario build did. The directory names this process, so
   * two qualify runs never rebuild each other's classes. Null when the plan has no inputs.
   */
  private Path inputs(DataDrivenCyclePlan plan) throws Exception {
    if (plan.inputs.isEmpty()) return null;
    String key = plan.inputs + "|" + products(plan, plan.compileProducts);
    synchronized (sharedInputs) {
      Path cached = sharedInputs.get(key);
      if (cached != null) return cached;
      Path output = out.resolve("shared-inputs")
          .resolve(ProcessHandle.current().pid() + "-" + sharedInputs.size());
      DataDrivenSupport.recreate(root, output);
      List<String> files = new ArrayList<>();
      for (String input : plan.inputs) files.addAll(DataDrivenSupport.javaFiles(root.resolve(input)));
      javac(classpath(products(plan, plan.compileProducts), null, null), output, files);
      sharedInputs.put(key, output);
      return output;
    }
  }

  private void javac(String classpath, Path output, List<String> files) throws Exception {
    List<String> command = new ArrayList<>(Arrays.asList(
        "javac", "-encoding", "UTF-8", "--release", "8", "-Xlint:all,-options", "-Werror"));
    if (!classpath.isEmpty()) command.addAll(List.of("-classpath", classpath));
    command.addAll(List.of("-d", output.toString()));
    command.addAll(files);
    DataDrivenSupport.capture(root, command);
  }

  /** Recompiles the smoke sources against the runtime classpath alone: a missing product fails here. */
  private String linkRuntime(DataDrivenCyclePlan plan, String id, Path build, Path classes) throws Exception {
    Path output = build.resolve("runtime-link");
    Files.createDirectories(output);
    List<String> command = new ArrayList<>(Arrays.asList("javac", "-encoding", "UTF-8", "--release", "8",
        "-nowarn", "-classpath", classpath(products(plan, plan.runtimeProducts), classes, inputs(plan)),
        "-d", output.toString()));
    command.addAll(DataDrivenSupport.javaFiles(root.resolve("smokes").resolve(id).resolve("src")));
    try { DataDrivenSupport.capture(root, command); return ""; }
    catch (Exception error) { return "runtime classpath: " + oneLine(error.getMessage()); }
  }

  private String classpath(List<String> products, Path classes, Path inputs) {
    List<String> values = new ArrayList<>();
    if (classes != null) values.add(classes.toString());
    if (inputs != null) values.add(inputs.toString());
    for (String product : products) values.add(DataDrivenSupport.product(root, product).toString());
    return String.join(System.getProperty("path.separator"), values);
  }

  private static List<String> products(DataDrivenCyclePlan plan, List<String> declared) {
    LinkedHashSet<String> values = new LinkedHashSet<>(declared);
    if (plan.inputs.contains("modules/smoketest/src/main/java")) values.add("testapi");
    return List.copyOf(values);
  }

  /**
   * The smoke's own budget, capped by WORLDLINE_EXTERNAL_TIMEOUT_SECONDS (default 120): an external
   * server that never sends an expected packet would otherwise hold each smoke for its full budget.
   */
  private int timeout(Properties config) {
    int declared = Integer.parseInt(config.getProperty("child.timeout.seconds", "300").trim());
    return qualifying ? declared : Math.min(declared, envInt(
        "WORLDLINE_EXTERNAL_TIMEOUT_SECONDS", 120, 1, 3600));
  }

  private static int envInt(String name, int fallback, int minimum, int maximum) {
    String raw = System.getenv(name);
    if (raw == null || raw.isBlank()) return fallback;
    int value = Integer.parseInt(raw.trim());
    if (value < minimum || value > maximum)
      throw new IllegalArgumentException(name + " must be between " + minimum + " and " + maximum);
    return value;
  }

  private static String oneLine(String value) {
    String text = value == null ? "error" : value.replace('\t', ' ').replace('\n', ' ');
    return text.length() <= 600 ? text
        : text.substring(0, 200) + " ... " + text.substring(text.length() - 400);
  }
}
