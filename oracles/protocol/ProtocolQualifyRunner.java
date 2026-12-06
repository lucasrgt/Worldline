import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

/** Replays the non-DataDrivenCycle protocol suite runners for ExternalConformance --qualify. */
final class ProtocolQualifyRunner {
  private static final List<String> ADAPTER_RUNNERS = List.of(
      "FurnaceFuelSetCycle", "FurnaceRestSmeltsCycle",
      "RemainingFurnaceSmeltsCycle", "NetherExitCreateSetCycle");
  private static final List<String> DIRECT_RUNNERS = List.of(
      "CompositeCycle", "PistonPushLimitCycle", "AtlasCycle", "ServerBootstrapCycle");
  private final ExternalConformance host;
  private final ProtocolTwinQualify twinQualify;
  private TwinJava twin;
  private Path mappedBin;

  ProtocolQualifyRunner(ExternalConformance host) {
    this.host = host;
    this.twinQualify = new ProtocolTwinQualify(host.root);
  }

  static boolean supports(String runner) {
    return runner.equals("DataDrivenCycle") || ADAPTER_RUNNERS.contains(runner)
        || DIRECT_RUNNERS.contains(runner) || ProtocolTwinQualify.supports(runner);
  }

  static boolean usesAdapterPlan(String runner) {
    return ADAPTER_RUNNERS.contains(runner);
  }

  int collectQualifyIds(Path suite, String only, List<String> ids) throws Exception {
    int rows = 0;
    for (String line : Files.readAllLines(suite, StandardCharsets.UTF_8)) {
      String[] cells = line.split("\t", 4);
      if (line.startsWith("#") || cells[0].equals("smoke")) continue;
      rows++;
      if (supports(cells[1]) && cells[0].matches(only)) ids.add(cells[0]);
      Properties smoke = new Properties();
      DataDrivenSupport.load(host.root.resolve("evidence/b1.7.3/vanilla/protocol/smokes").resolve(cells[0])
              .resolve("smoke.properties"), smoke);
      if (!cells[2].equals(DataDrivenSupport.value(smoke, "expected.signature"))
          || !cells[3].equals(DataDrivenSupport.value(smoke, "expected.signal")))
        throw new IllegalStateException("suite row drifted from its smoke: " + cells[0]);
    }
    return rows;
  }

  void prepare(List<String> ids, boolean compileOnly, TwinJava twin, Path out) throws Exception {
    this.twin = twin;
    if (System.getenv("WORLDLINE_PRODUCT_ROOT") == null
        && (!Files.isDirectory(DataDrivenSupport.product(host.root, "cli"))
            || !Files.isDirectory(DataDrivenSupport.product(host.root, "testkit")))) {
      RepositoryConfiguration config = new RepositoryConfiguration(host.root);
      config.load();
      new ModuleBuild(host.root, host.root.resolve(".worldline/build"), config.values(),
          config.modules()).compileAll();
    }
    Properties firstRun = null;
    for (String id : ids) {
      Properties p = new Properties();
      DataDrivenSupport.load(host.root.resolve("evidence/b1.7.3/vanilla/protocol/smokes").resolve(id)
              .resolve("smoke.properties"), p);
      if ("oracles/protocol/runners/Run.java".equals(p.getProperty("runner.source"))) {
        firstRun = p;
        break;
      }
    }
    mappedBin = twinQualify.prepare(ids, twin, out, compileOnly, firstRun);
  }

  String check(String id, String runner, Properties config, Path build, boolean compileOnly)
      throws Exception {
    if (runner.equals("CompositeCycle")) return runComposite(id, config, build, compileOnly);
    if (runner.equals("PistonPushLimitCycle")) return runPistonLimit(id, config, build, compileOnly);
    if (runner.equals("AtlasCycle")) return runAtlas(id, config, build, compileOnly);
    if (runner.equals("ServerBootstrapCycle")) return runBootstrap(id, config, build, compileOnly);
    if (ProtocolTwinQualify.supports(runner))
      return twinQualify.check(host, id, runner, config, build, twin, mappedBin, compileOnly);
    throw new IllegalStateException("unsupported protocol runner: " + runner);
  }

  private String runComposite(String id, Properties config, Path build, boolean compileOnly)
      throws Exception {
    CompositeCyclePlan plan = CompositeCyclePlan.load(host.root, id);
    Path inputs = Files.createDirectories(build.resolve("inputs"));
    List<String> inputFiles = new ArrayList<>();
    for (String path : plan.inputs) inputFiles.addAll(DataDrivenSupport.javaFiles(host.root.resolve(path)));
    for (String path : plan.nestedSources)
      inputFiles.addAll(DataDrivenSupport.javaFiles(host.root.resolve(path)));
    List<String> compileProds = ExternalConformance.products(plan.inputs, plan.compileProducts);
    host.javac(host.classpath(compileProds, null, null), inputs, inputFiles);
    Path classes = Files.createDirectories(build.resolve("classes"));
    List<String> smokeFiles = DataDrivenSupport.javaFiles(host.root.resolve("evidence/b1.7.3/vanilla/protocol/smokes")
            .resolve(id).resolve("src"));
    host.javac(host.classpath(compileProds, null, inputs), classes, smokeFiles);
    List<String> runtimeProds = ExternalConformance.products(plan.inputs, plan.runtimeProducts);
    if (compileOnly)
      return host.linkSources(host.classpath(runtimeProds, null, inputs), build, smokeFiles);
    Path jar = officialJar(plan.artifact, config);
    Path workspace = Files.createDirectories(build.resolve("run"));
    List<String> cmd = new ArrayList<>(List.of("java", "-classpath",
        host.classpath(runtimeProds, classes, inputs), plan.mainClass, jar.toString(),
        workspace.toString(), Integer.toString(DataDrivenSupport.freePort())));
    for (String key : plan.arguments) cmd.add(DataDrivenSupport.value(config, key));
    String output = host.run(cmd, host.timeout(config), build);
    for (String marker : plan.outputContains)
      if (!output.contains(marker)) throw new IllegalStateException("missing scenario output: " + marker);
    List<String> signals = new ArrayList<>();
    for (String prefix : plan.signalPrefixes) signals.add(DataDrivenSupport.line(output, prefix));
    String joined = String.join(";", signals);
    String trace = DataDrivenSupport.line(output, plan.tracePrefix);
    String sig = DataDrivenSupport.line(output, plan.signaturePrefix);
    assertContainsExcludes(joined, plan.signalContains, plan.signalExcludes, "signal");
    assertContainsExcludes(trace, plan.traceContains, plan.traceExcludes, "trace");
    return compareComposite(id, config, output, joined, sig, plan.requireExpectedSignal);
  }

  private String compareComposite(String id, Properties config, String output, String joined,
      String sig, boolean requireExpectedSignal) throws Exception {
    List<String> diffs = new ArrayList<>();
    String expectedSignal = DataDrivenSupport.value(config, "expected.signal");
    if (requireExpectedSignal && !joined.equals(expectedSignal)) diffs.add("signal=" + joined);
    Path adapter = host.capture.adapterPath(id);
    if (Files.isRegularFile(adapter)) {
      Properties extra = new Properties();
      DataDrivenSupport.load(adapter, extra);
      String pfx = extra.getProperty("cycle.signal.prefix", "").trim();
      if (!pfx.isEmpty()) {
        String obs = DataDrivenSupport.line(output, pfx);
        if (!obs.equals(expectedSignal)) diffs.add("signal=" + obs);
      }
    }
    if (!sig.equals(DataDrivenSupport.value(config, "expected.signature")))
      diffs.add("signature=" + sig);
    return String.join(" ", diffs);
  }

  private String runPistonLimit(String id, Properties config, Path build, boolean compileOnly)
      throws Exception {
    List<String> prods = List.of("api", "testapi");
    Path inputs = Files.createDirectories(build.resolve("inputs"));
    List<String> inputFiles = new ArrayList<>(DataDrivenSupport.javaFiles(
        host.root.resolve("modules/smoketest/src/main/java")));
    inputFiles.addAll(DataDrivenSupport.javaFiles(host.root.resolve("games/b1.7.3/adapters/server/src/main/java")));
    host.javac(host.classpath(prods, null, null), inputs, inputFiles);
    Path classes = Files.createDirectories(build.resolve("classes"));
    List<String> smokeFiles = DataDrivenSupport.javaFiles(host.root.resolve("evidence/b1.7.3/vanilla/protocol/smokes")
            .resolve(id).resolve("src"));
    host.javac(host.classpath(prods, null, inputs), classes, smokeFiles);
    if (compileOnly) return host.linkSources(host.classpath(prods, null, inputs), build, smokeFiles);
    Path jar = officialJar("games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties", config);
    int timeout = host.timeout(config);
    String cp = host.classpath(prods, classes, inputs);
    String cap = pistonRun(config, build.resolve("run-12"), jar, cp, timeout,
        DataDrivenSupport.value(config, "capacity.blocks"));
    String rej = pistonRun(config, build.resolve("run-13"), jar, cp, timeout,
        DataDrivenSupport.value(config, "rejected.blocks"));
    String signal = "capacity{" + cap + "},overlimit{" + rej + "}";
    String trace = "v1|server=official-b1.7.3|seed=" + DataDrivenSupport.value(config, "seed")
        + "|fixture=up-piston33+alternating-stone1-cobble4+lever69|settle="
        + DataDrivenSupport.value(config, "fixture.settle.ticks") + "+"
        + DataDrivenSupport.value(config, "signal.settle.ticks")
        + "ticks|cause=packet15-lever-activate|effect=official-piston-limit-12-accept-13-reject"
        + "|observation=fresh-login-packet51|" + signal + "|disconnect=clean";
    String sig = HexDigest.sha256Hex(trace.getBytes(StandardCharsets.UTF_8));
    List<String> diffs = new ArrayList<>();
    if (!signal.equals(DataDrivenSupport.value(config, "expected.signal"))) diffs.add("signal=" + signal);
    if (!sig.equals(DataDrivenSupport.value(config, "expected.signature"))) diffs.add("signature=" + sig);
    return String.join(" ", diffs);
  }

  private String pistonRun(Properties config, Path workspace, Path jar, String cp, int timeout,
      String count) throws Exception {
    Files.createDirectories(workspace);
    List<String> cmd = List.of("java", "-classpath", cp,
        "worldline.smoke.pistonlimitb173.PistonPushLimitSmoke", jar.toString(),
        workspace.toString(), Integer.toString(DataDrivenSupport.freePort()),
        DataDrivenSupport.value(config, "seed"), DataDrivenSupport.value(config, "username") + count,
        DataDrivenSupport.value(config, "target.chunk.x"), DataDrivenSupport.value(config, "target.chunk.z"),
        DataDrivenSupport.value(config, "fixture.settle.ticks"),
        DataDrivenSupport.value(config, "signal.settle.ticks"), count);
    return DataDrivenSupport.line(host.run(cmd, timeout, buildDir(workspace)), "WORLDLINE_M147_COMPONENT=");
  }

  private String runAtlas(String id, Properties config, Path build, boolean compileOnly) throws Exception {
    Path adapterOut = Files.createDirectories(build.resolve("server-adapter"));
    List<String> adapterSrc = new ArrayList<>(DataDrivenSupport.javaFiles(
        host.root.resolve("games/b1.7.3/adapters/server/src/main/java")));
    adapterSrc.addAll(DataDrivenSupport.javaFiles(host.root.resolve("games/b1.7.3/adapters/server/src/atlas/java")));
    host.javac(host.classpath(List.of("api", "analysis"), null, null), adapterOut, adapterSrc);
    String cliCp = cliClasspath(adapterOut);
    if (compileOnly) return "";
    officialJar("games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties", null);
    Path tmp = Files.createDirectories(build.resolve("tmp"));
    int timeout = host.timeout(config);
    List<String> base = List.of("java", "-Djava.awt.headless=true",
        "-Djava.io.tmpdir=" + tmp, "-classpath", cliCp, "worldline.cli.WorldlineCli");
    try {
      Path first = build.resolve("first.html"), second = build.resolve("second.html"),
          other = build.resolve("other.html");
      runAtlasRender(base, "12345", first, timeout, build);
      runAtlasRender(base, "12345", second, timeout, build);
      runAtlasRender(base, "54321", other, timeout, build);
      byte[] firstBytes = Files.readAllBytes(first);
      if (!Arrays.equals(firstBytes, Files.readAllBytes(second)))
        throw new IllegalStateException("atlas page is not byte-deterministic");
      if (Arrays.equals(firstBytes, Files.readAllBytes(other)))
        throw new IllegalStateException("different seed produced identical page");
      String page = new String(firstBytes, StandardCharsets.UTF_8);
      for (String marker : List.of("Worldline Seed Atlas", "seed=12345", "&#9632;", "<table>", "side=48"))
        if (!page.contains(marker)) throw new IllegalStateException("page missing marker: " + marker);
      if (page.contains("<script")) throw new IllegalStateException("atlas page must not embed scripts");
      verifyAtlasMetadata(base);
      String pageSha = HexDigest.sha256Hex(firstBytes);
      String report = "seed=12345\nradius=1\nservers=3\ndeterministic=true\nother-seed.differs=true\n"
          + "scripts=none\npage.sha256=" + pageSha + "\n";
      String sig = HexDigest.sha256Hex(report.getBytes(StandardCharsets.UTF_8));
      String signal = "seed=12345,radius=1,servers=3,deterministic=true,other-seed=differs,"
          + "scripts=none,page=" + pageSha;
      List<String> diffs = new ArrayList<>();
      if (!signal.equals(DataDrivenSupport.value(config, "expected.signal"))) diffs.add("signal=" + signal);
      if (!sig.equals(DataDrivenSupport.value(config, "expected.signature"))) diffs.add("signature=" + sig);
      return String.join(" ", diffs);
    } finally {
      SafeTreeDelete.delete(tmp);
    }
  }

  private void runAtlasRender(List<String> base, String seed, Path htmlOut, int timeout, Path build)
      throws Exception {
    List<String> cmd = new ArrayList<>(base);
    cmd.addAll(List.of("atlas", seed, "1", htmlOut.toString()));
    String outText = host.run(cmd, timeout, build);
    if (!outText.contains("WORLDLINE_SEED_ATLAS=PASS") || !outText.contains("seed=" + seed)
        || !outText.contains("radius=1"))
      throw new IllegalStateException("atlas render failed for seed=" + seed);
  }

  private void verifyAtlasMetadata(List<String> base) throws Exception {
    String tax = runCli(base, List.of("atlas", "taxonomy"));
    if (!tax.contains("WORLDLINE_ATLAS_TAXONOMY=PASS") || !tax.contains("subsystem=chunks"))
      throw new IllegalStateException("atlas taxonomy failed");
    String idx = runCli(base, List.of("atlas", "index", "domain-knowledge"));
    if (!idx.contains("WORLDLINE_ATLAS_INDEX=PASS")
        || !idx.lines().filter(r -> r.startsWith("score=")).allMatch(r -> r.contains("domain-knowledge")))
      throw new IllegalStateException("atlas index failed");
    String ctx = runCli(base, List.of("atlas", "context", "chunk", "--format=json", "--budget=5"));
    if (!ctx.contains("WORLDLINE_ATLAS_CONTEXT=PASS") || !ctx.contains("\"subsystems\":[\"chunks\"]"))
      throw new IllegalStateException("atlas context failed");
  }

  private String runCli(List<String> base, List<String> args) throws Exception {
    List<String> cmd = new ArrayList<>(base);
    cmd.addAll(args);
    return DataDrivenSupport.capture(host.root, cmd);
  }

  private String cliClasspath(Path adapterOut) throws Exception {
    Properties cfg = new Properties();
    DataDrivenSupport.load(host.root.resolve("docs/architecture/layers.properties"), cfg);
    Set<String> modules = new LinkedHashSet<>();
    addModule(cfg, "cli", modules, new LinkedHashSet<>());
    return host.classpath(List.copyOf(modules), adapterOut, null);
  }

  private static void addModule(Properties cfg, String mod, Set<String> out, Set<String> visiting) {
    if (out.contains(mod)) return;
    if (!visiting.add(mod)) throw new IllegalStateException("cyclic module: " + mod);
    String deps = cfg.getProperty("module." + mod + ".dependencies", "");
    for (String dep : deps.split(",", -1)) if (!dep.isBlank()) addModule(cfg, dep.trim(), out, visiting);
    visiting.remove(mod);
    out.add(mod);
  }

  private String runBootstrap(String id, Properties config, Path build, boolean compileOnly)
      throws Exception {
    Properties artifact = new Properties();
    DataDrivenSupport.load(host.root.resolve("games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties"), artifact);
    if (compileOnly) {
      if (!Files.isRegularFile(host.root.resolve("oracles/protocol/runners/ServerBootstrapCycle.java")))
        throw new IllegalStateException("missing ServerBootstrapCycle.java");
      return "";
    }
    Path workspace = Files.createDirectories(build.resolve("run"));
    String output = host.run(List.of("java", "-Xmx1g", "-Djava.awt.headless=true",
        "oracles/protocol/runners/ServerBootstrapCycle.java", id, "--qualify", workspace.toString()),
        host.timeout(config), build);
    return host.capture.compare(config, output, "WORLDLINE_M20_OBSERVED=", "WORLDLINE_M20_SIGNATURE=");
  }

  private Path officialJar(String artifactRel, Properties config) throws Exception {
    Properties artifact = new Properties();
    DataDrivenSupport.load(host.root.resolve(artifactRel), artifact);
    if (config != null && !DataDrivenSupport.value(config, "server.jar.sha256")
        .equals(DataDrivenSupport.value(artifact, "expected.sha256")))
      throw new IllegalStateException("official artifact descriptor drift");
    Path jar = host.root.resolve(DataDrivenSupport.value(artifact, "local.path")).normalize();
    DataDrivenSupport.verifyArtifact(jar, artifact);
    return jar;
  }

  private static void assertContainsExcludes(String val, List<String> inc, List<String> exc, String lbl) {
    for (String f : inc) if (!val.contains(f)) throw new IllegalStateException(lbl + " lacks " + f);
    for (String f : exc) if (val.contains(f)) throw new IllegalStateException(lbl + " has " + f);
  }

  private static Path buildDir(Path workspace) {
    return workspace.getParent();
  }
}
