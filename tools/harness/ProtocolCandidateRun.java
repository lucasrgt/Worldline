import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/** Isolate a consumer's protocol replay and preserve its stdout and executable launch provenance. */
final class ProtocolCandidateRun {
  final boolean enabled;
  private final boolean external = System.getenv("WORLDLINE_EXTERNAL_SERVER") != null;
  final Path out;
  private final Path root;

  ProtocolCandidateRun(Path root) {
    this.root = root;
    Path base = root.resolve(".worldline/external-conformance");
    String run = System.getenv("WORLDLINE_PROTOCOL_CAPTURE");
    enabled = run != null;
    if (enabled && (System.getenv("WORLDLINE_EXTERNAL_SERVER") == null || !run.matches("replay-[a-z0-9_-]+")))
      throw new IllegalArgumentException("invalid external protocol capture");
    out = enabled ? base.resolve(run) : base;
  }

  void prepare() throws Exception {
    if (!enabled) return;
    if ("1".equals(System.getenv("WORLDLINE_QUALIFY_COMPILE_ONLY")))
      throw new IllegalStateException("protocol candidate capture requires execution");
    RepositoryConfiguration config = new RepositoryConfiguration(root);
    config.load();
    EvidencePin.verify(root);
    new ModuleBuild(root, out.resolve("products"), config.values(), config.modules()).compileAll();
  }

  List<String> selection() throws IOException {
    List<String> ids = Files.readAllLines(out.resolve("selection.txt"));
    if (ids.isEmpty() || ids.stream().distinct().count() != ids.size()
        || ids.stream().anyMatch(id -> !id.matches("[a-z0-9]+(?:-[a-z0-9]+)*")))
      throw new IllegalArgumentException("invalid protocol candidate selection");
    return ids;
  }

  DataDrivenCyclePlan plan(String id) throws Exception {
    Path adapter = adapter(id);
    if (!external || !Files.isRegularFile(adapter)) return DataDrivenCyclePlan.load(root, id);
    Properties original = new Properties(), extra = new Properties();
    DataDrivenSupport.load(root.resolve("smokes").resolve(id).resolve("smoke.properties"), original);
    DataDrivenSupport.load(adapter, extra);
    Object launches = extra.remove("candidate.launches");
    if (launches != null && !launches.toString().matches("[1-9][0-9]*"))
      throw new IllegalArgumentException("invalid candidate launch count for " + id);
    if (!id.equals(original.getProperty("id")) || !original.getProperty("runner.source").equals(
        extra.remove("runner.source")) || extra.stringPropertyNames().stream().anyMatch(k -> !k.startsWith("cycle.")))
      throw new IllegalArgumentException("invalid external adapter for " + id);
    boolean composite = "tools/smoke/CompositeCycle.java".equals(original.getProperty("runner.source"));
    if (composite) {
      CompositeCyclePlan plan = CompositeCyclePlan.load(root, id);
      if (!plan.nestedSources.isEmpty() || !plan.traceContains.isEmpty() || !plan.traceExcludes.isEmpty())
        throw new IllegalArgumentException("composite requires a specialized candidate adapter: " + id);
      if (extra.isEmpty() && plan.requireExpectedSignal && plan.compareSignal && plan.signalPrefixes.size() == 1)
        extra.setProperty("cycle.signal.prefix", plan.signalPrefixes.get(0));
      if (extra.size() != 1 || !extra.containsKey("cycle.signal.prefix"))
        throw new IllegalArgumentException("missing composite candidate signal for " + id);
      extra.setProperty("cycle.schema", "1");
    }
    original.putAll(extra);
    return new DataDrivenCyclePlan(original, composite);
  }

  private Path adapter(String id) {
    return root.resolve("tools/harness/protocol-adapters").resolve(id + ".properties");
  }

  void checkOutput(DataDrivenCyclePlan plan, String output) {
    if (!external || !Files.isRegularFile(adapter(plan.id))) return;
    for (String marker : plan.outputContains)
      if (!output.contains(marker)) throw new IllegalStateException("missing scenario output: " + marker);
  }

  boolean bootstrap(String id, Properties config) {
    return external && id.equals("m20-server-bootstrap") && Files.isRegularFile(adapter(id))
        && "tools/smoke/ServerBootstrapCycle.java".equals(config.getProperty("runner.source"));
  }

  List<String> bootstrapCommand(String id, Path workspace) {
    if ("1".equals(System.getenv("WORLDLINE_QUALIFY_COMPILE_ONLY")))
      throw new IllegalStateException("server bootstrap comparison requires execution");
    return List.of("java", "-Xmx1g", "-Djava.awt.headless=true", "tools/smoke/ServerBootstrapCycle.java",
        id, "--candidate", workspace.toString());
  }

  String compare(Properties config, String output, String signalPrefix, String signaturePrefix) {
    String signal = DataDrivenSupport.line(output, signalPrefix);
    String signature = DataDrivenSupport.line(output, signaturePrefix);
    List<String> diffs = new ArrayList<>();
    if (!signal.equals(DataDrivenSupport.value(config, "expected.signal")))
      diffs.add("signal=" + signal);
    if (!signature.equals(DataDrivenSupport.value(config, "expected.signature")))
      diffs.add("signature=" + signature);
    return String.join(" ", diffs);
  }

  Path log(Path build) throws IOException {
    return enabled ? build.resolve("child.log") : Files.createTempFile("worldline-external-", ".log");
  }

  void timing(Path build, long queueNanos, long runNanos, int timeout, boolean expired) throws IOException {
    Files.write(build.resolve("timing.properties"), List.of(
        "queueWaitMs=" + TimeUnit.NANOSECONDS.toMillis(queueNanos),
        "childRunMs=" + TimeUnit.NANOSECONDS.toMillis(Math.max(0, runNanos)),
        "timeoutSeconds=" + timeout, "timeoutExpired=" + expired));
  }

  ProcessBuilder child(List<String> command, Path build, Path log) {
    ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile())
        .redirectErrorStream(true).redirectOutput(log.toFile());
    JvmThroughput.environment(builder.environment());
    if (enabled) builder.environment().put("WORLDLINE_PROTOCOL_CASE_DIR", build.toString());
    return builder;
  }
}
