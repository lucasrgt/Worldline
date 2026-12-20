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
import java.util.function.Consumer;

/**
 * Runs frozen black-box server smokes against a reimplementation instead of the official JAR.
 *
 * <p>{@code WORLDLINE_EXTERNAL_SERVER} names the server executable; B173ServerProcess launches it
 * in each smoke workspace. Every scenario runs once and its signal and signature are compared with
 * the frozen official values. This is a consumer-side conformance report: it never verifies or
 * records qualification proofs, never touches the smoke cache, and never writes into
 * evidence/b1.7.3/vanilla/protocol/smokes/.
 */
public final class ExternalConformance {
  final Path root = Path.of("").toAbsolutePath().normalize();
  final ProtocolCandidateRun capture = new ProtocolCandidateRun(root);
  final Path out = capture.out;
  final ProtocolQualifyRunner qualifyRunner = new ProtocolQualifyRunner(this);
  private boolean qualifying;
  private Path twinServerWrapper;
  private final Map<String, Path> sharedInputs = new ConcurrentHashMap<>();

  static boolean isQualifiableRunner(String runner) {
    return ProtocolQualifyRunner.supports(runner);
  }

  public static void main(String[] arguments) {
    try {
      if (arguments.length == 1 && arguments[0].startsWith("--qualify=")) {
        VerifyMode.require(false, "--qualify");
        if (System.getenv("WORLDLINE_EXTERNAL_SERVER") != null)
          throw new IllegalStateException("--qualify runs the official JAR; unset WORLDLINE_EXTERNAL_SERVER");
        if (!arguments[0].equals("--qualify=vanilla/protocol"))
          throw new IllegalArgumentException("only the vanilla protocol domain is qualifiable here");
        System.exit(ProtocolQualify.qualify(new ExternalConformance()));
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
        : selector.equals("server") ? capture.serverSmokes() : List.of(selector.split(","));
    long passed = execute(ids, line -> { }).stream()
        .filter(line -> line.split("\t", 3)[1].equals("PASS")).count();
    System.out.println("external conformance: " + passed + "/" + ids.size() + " passed; report "
        + root.relativize(out.resolve("report.tsv")));
    return passed == ids.size() ? 0 : 1;
  }

  /**
   * Runs each scenario once, hands each report line to {@code finished} on the worker thread as soon as
   * the scenario ends, and writes report.tsv. Returns the lines in {@code ids} order.
   */
  List<String> execute(List<String> ids, Consumer<String> finished) throws Exception {
    Files.createDirectories(out);
    capture.prepare();
    StringBuilder report = new StringBuilder("smoke\tresult\tdetail\n");
    List<String> results = new ArrayList<>();
    ExecutorService pool = Executors.newFixedThreadPool(envInt(
        "WORLDLINE_EXTERNAL_JOBS", 1, 1, 16));
    try {
      List<Future<String>> lines = new ArrayList<>();
      for (String id : ids) lines.add(pool.submit(() -> {
        String line = result(id);
        finished.accept(line);
        return line;
      }));
      for (Future<String> future : lines) {
        String line = future.get();
        results.add(line);
        report.append(line).append('\n');
        System.out.println("WORLDLINE_EXTERNAL_CONFORMANCE=" + line);
      }
    } finally {
      pool.shutdownNow();
    }
    Files.writeString(out.resolve("report.tsv"), report.toString(), StandardCharsets.UTF_8);
    return results;
  }

  /** Switches this run to qualify mode for {@code ids}: the official JAR, its twin JVM, full budgets. */
  void beginQualify(TwinJava twin, boolean compileOnly, List<String> ids) throws Exception {
    if (twin.isCustom())
      twinServerWrapper = twin.writeServerLauncher(out.resolve("twin-server.sh"),
          root.resolve("local/artifacts/minecraft-b1.7.3-server.jar"), JvmThroughput.flags());
    qualifying = true;
    qualifyRunner.prepare(ids, compileOnly, twin, out);
  }

  private Properties descriptor(String id) throws Exception {
    Properties config = new Properties();
    DataDrivenSupport.load(root.resolve("evidence/b1.7.3/vanilla/protocol/smokes").resolve(id)
            .resolve("smoke.properties"), config);
    return config;
  }

  /** One report line: id, PASS or FAIL, and what differed. */
  String result(String id) {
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

  /** Empty string on a match, otherwise what differed. */
  private String check(String id) throws Exception {
    Properties config = descriptor(id);
    boolean bootstrap = capture.bootstrap(id, config);
    boolean compileOnly = "1".equals(System.getenv("WORLDLINE_QUALIFY_COMPILE_ONLY"));
    Path build = out.resolve(id);
    DataDrivenSupport.recreate(root, build);
    if (qualifying) {
      String runner = runnerName(config);
      if (!runner.equals("DataDrivenCycle") && !ProtocolQualifyRunner.usesAdapterPlan(runner))
        return qualifyRunner.check(id, runner, config, build, compileOnly);
    }
    DataDrivenCyclePlan plan = bootstrap ? null : capture.plan(id, qualifying);
    if (bootstrap) {
      Path workspace = Files.createDirectory(build.resolve("run"));
      String output = run(capture.bootstrapCommand(id, workspace), timeout(config), build);
      return capture.compare(config, output, "WORLDLINE_M20_OBSERVED=", "WORLDLINE_M20_SIGNATURE=");
    }
    Path classes = compile(plan, id, build);
    if (compileOnly) return linkRuntime(plan, id, build, classes);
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
    capture.checkOutput(plan, output, qualifying);
    return capture.compare(config, output, plan.signalPrefix, plan.signaturePrefix);
  }

  private static String runnerName(Properties config) {
    String source = DataDrivenSupport.value(config, "runner.source");
    return Path.of(source).getFileName().toString().replaceFirst("\\.java$", "");
  }

  String run(List<String> command, int timeout, Path build) throws Exception {
    return run(command, timeout, build, 2);
  }

  /**
   * Runs one smoke child. On timeout the detail names where the adapter's main thread was blocked
   * (its worldline frames, read with jstack) before the process tree is killed.
   */
  String run(List<String> command, int timeout, Path build, int weight) throws Exception {
    Path log = capture.log(build);
    ProcessBuilder builder = capture.child(command, build, log);
    if (twinServerWrapper != null)
      builder.environment().put("WORLDLINE_EXTERNAL_SERVER", twinServerWrapper.toString());
    // the smoke JVM and any official server JVM it launches
    String label = capture.enabled ? "protocol smoke " + build.getFileName() : "protocol smoke";
    long queued = System.nanoTime(), started = 0, finished = 0;
    GameSlots.Reservation slots = GameSlots.reserve(weight, label);
    long reserved = System.nanoTime();
    boolean expired = false, passed = false;
    try {
      Process process = GameSlots.start(builder, label);
      started = System.nanoTime();
      expired = !process.waitFor(timeout, TimeUnit.SECONDS);
      finished = System.nanoTime();
      if (expired) {
        String stuck = ProtocolCandidateRun.stuckAt(process.pid());
        List<ProcessHandle> tree = process.descendants().toList();
        tree.forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
        process.waitFor(10, TimeUnit.SECONDS);
        throw new IllegalStateException("timed out after " + timeout + "s at " + stuck + capture.kept(build));
      }
      String output = Files.readString(log, StandardCharsets.UTF_8);
      if (process.exitValue() != 0)
        throw new IllegalStateException("smoke failed: " + ProtocolCandidateRun.tail(output)
            + capture.kept(build));
      passed = true;
      return output;
    } finally {
      slots.close();
      if (capture.enabled) capture.timing(build, reserved - queued, finished - started, timeout, expired);
      else if (passed) Files.deleteIfExists(log);
      else capture.keepFailed(log, build);
    }
  }


  /** Compiles the smoke's own sources against its shared inputs, which {@link #inputs} compiles once. */
  private Path compile(DataDrivenCyclePlan plan, String id, Path build) throws Exception {
    Path output = build.resolve("classes");
    Files.createDirectories(output);
    javac(classpath(products(plan, plan.compileProducts), null, inputs(plan)), output,
        DataDrivenSupport.javaFiles(root.resolve("oracles/protocol/scenarios").resolve(id)
                .resolve("src")));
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

  void javac(String classpath, Path output, List<String> files) throws Exception {
    List<String> command = new ArrayList<>(Arrays.asList(
        "javac", "-encoding", "UTF-8", "--release", "8", "-Xlint:all,-options", "-Werror"));
    if (!classpath.isEmpty()) command.addAll(List.of("-classpath", classpath));
    command.addAll(List.of("-d", output.toString()));
    command.addAll(files);
    DataDrivenSupport.capture(root, command);
  }

  /** Recompiles the smoke sources against the runtime classpath alone: a missing product fails here. */
  private String linkRuntime(DataDrivenCyclePlan plan, String id, Path build, Path classes) throws Exception {
    return linkSources(classpath(products(plan, plan.runtimeProducts), classes, inputs(plan)), build,
        DataDrivenSupport.javaFiles(root.resolve("oracles/protocol/scenarios").resolve(id)
                .resolve("src")));
  }

  String linkSources(String runtimeClasspath, Path build, List<String> files) throws Exception {
    Path output = build.resolve("runtime-link");
    Files.createDirectories(output);
    List<String> command = new ArrayList<>(Arrays.asList("javac", "-encoding", "UTF-8", "--release", "8",
        "-nowarn", "-classpath", runtimeClasspath, "-d", output.toString()));
    command.addAll(files);
    try { DataDrivenSupport.capture(root, command); return ""; }
    catch (Exception error) { return "runtime classpath: " + oneLine(error.getMessage()); }
  }

  String classpath(List<String> products, Path classes, Path inputs) {
    List<String> values = new ArrayList<>();
    if (classes != null) values.add(classes.toString());
    if (inputs != null) values.add(inputs.toString());
    for (String product : products) values.add(DataDrivenSupport.product(root, product).toString());
    return String.join(System.getProperty("path.separator"), values);
  }

  private static List<String> products(DataDrivenCyclePlan plan, List<String> declared) {
    return products(plan.inputs, declared);
  }

  static List<String> products(List<String> inputs, List<String> declared) {
    LinkedHashSet<String> values = new LinkedHashSet<>(declared);
    if (inputs.contains("playtest/await/src/main/java")) values.add("testapi");
    return List.copyOf(values);
  }

  /**
   * The smoke's own budget, capped by WORLDLINE_EXTERNAL_TIMEOUT_SECONDS (default 120): an external
   * server that never sends an expected packet would otherwise hold each smoke for its full budget.
   */
  int timeout(Properties config) {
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
