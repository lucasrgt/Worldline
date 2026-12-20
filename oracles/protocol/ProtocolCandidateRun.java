import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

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
    return plan(id, false);
  }

  DataDrivenCyclePlan plan(String id, boolean forceAdapter) throws Exception {
    Path adapter = adapter(id);
    if ((!external && !forceAdapter) || !Files.isRegularFile(adapter)) return DataDrivenCyclePlan.load(root, id);
    Properties original = new Properties(), extra = new Properties();
    DataDrivenSupport.load(root.resolve("evidence/b1.7.3/vanilla/protocol/smokes").resolve(id)
            .resolve("smoke.properties"), original);
    DataDrivenSupport.load(adapter, extra);
    Object launches = extra.remove("candidate.launches");
    if (launches != null && !launches.toString().matches("[1-9][0-9]*"))
      throw new IllegalArgumentException("invalid candidate launch count for " + id);
    if (!id.equals(original.getProperty("id")) || !original.getProperty("runner.source").equals(
        extra.remove("runner.source")) || extra.stringPropertyNames().stream().anyMatch(k -> !k.startsWith("cycle.")))
      throw new IllegalArgumentException("invalid external adapter for " + id);
    boolean composite = "oracles/protocol/runners/CompositeCycle.java".equals(original.getProperty("runner.source"));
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

  Path adapterPath(String id) {
    return adapter(id);
  }

  private Path adapter(String id) {
    return root.resolve("oracles/protocol/adapters").resolve(id + ".properties");
  }

  void checkOutput(DataDrivenCyclePlan plan, String output) {
    checkOutput(plan, output, false);
  }

  void checkOutput(DataDrivenCyclePlan plan, String output, boolean forceAdapter) {
    if ((!external && !forceAdapter) || !Files.isRegularFile(adapter(plan.id))) return;
    for (String marker : plan.outputContains)
      if (!output.contains(marker)) throw new IllegalStateException("missing scenario output: " + marker);
  }

  boolean bootstrap(String id, Properties config) {
    return external && id.equals("m20-server-bootstrap") && Files.isRegularFile(adapter(id))
        && "oracles/protocol/runners/ServerBootstrapCycle.java".equals(config.getProperty("runner.source"));
  }

  List<String> bootstrapCommand(String id, Path workspace) {
    if ("1".equals(System.getenv("WORLDLINE_QUALIFY_COMPILE_ONLY")))
      throw new IllegalStateException("server bootstrap comparison requires execution");
    return List.of("java", "-Xmx1g", "-Djava.awt.headless=true", "oracles/protocol/runners/ServerBootstrapCycle.java",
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

  /** Where the log of a smoke child that failed outside a capture is kept: one file per smoke, its last failure. */
  Path failedLog(Path build) {
    return root.resolve(".worldline/failures/protocol").resolve(build.getFileName() + ".log");
  }

  /** What a failure's detail says about the child log: where it is kept, or nothing inside a capture. */
  String kept(Path build) {
    return enabled ? "" : " (child log: " + root.relativize(failedLog(build)).toString().replace('\\', '/') + ")";
  }

  /** Moves a failed child's log to {@link #failedLog}; a log that cannot be kept is dropped and the run goes on. */
  void keepFailed(Path log, Path build) {
    try {
      Path kept = failedLog(build);
      Files.createDirectories(kept.getParent());
      Files.move(log, kept, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException error) {
      log.toFile().delete();
    }
  }

  void timing(Path build, long queueNanos, long runNanos, int timeout, boolean expired) throws IOException {
    Files.writeString(build.resolve("timing.properties"), String.join("\n",
        "queueWaitMs=" + TimeUnit.NANOSECONDS.toMillis(queueNanos),
        "childRunMs=" + TimeUnit.NANOSECONDS.toMillis(Math.max(0, runNanos)),
        "timeoutSeconds=" + timeout, "timeoutExpired=" + expired) + "\n");
  }

  ProcessBuilder child(List<String> command, Path build, Path log) {
    ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile())
        .redirectErrorStream(true).redirectOutput(log.toFile());
    JvmThroughput.environment(builder.environment());
    if (enabled) builder.environment().put("WORLDLINE_PROTOCOL_CASE_DIR", build.toString());
    return builder;
  }

  /** Where the adapter thread of a timed-out child was blocked, innermost worldline frames first. */
  static String stuckAt(long pid) {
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

  /** Every declarative official-server smoke. */
  List<String> serverSmokes() throws Exception {
    List<String> ids = new ArrayList<>();
    try (Stream<Path> dirs = Files.list(root.resolve("evidence/b1.7.3/vanilla/protocol/smokes"))) {
      for (Path dir : dirs.sorted().toList()) {
        Path file = dir.resolve("smoke.properties");
        if (!Files.isRegularFile(file)) continue;
        Properties p = new Properties();
        DataDrivenSupport.load(file, p);
        if ("oracles/protocol/runners/DataDrivenCycle.java".equals(p.getProperty("runner.source"))
            && "server".equals(p.getProperty("atlas.artifact")))
          ids.add(dir.getFileName().toString());
      }
    }
    return ids;
  }

  /** The exception and cause lines of a failed smoke, then its last lines. */
  static String tail(String output) {
    String[] lines = output.strip().split("\n");
    List<String> picked = new ArrayList<>();
    for (String line : lines)
      if ((line.contains("Exception") || line.startsWith("Caused by")) && picked.size() < 4)
        picked.add(line.trim());
    for (String line : Arrays.asList(lines).subList(Math.max(0, lines.length - 3), lines.length))
      picked.add(line.trim());
    return String.join(" | ", picked);
  }
}
