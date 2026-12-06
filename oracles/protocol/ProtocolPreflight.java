import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/**
 * The static check {@code --qualify protocol} runs before it starts any JVM, and {@code --qualify protocol
 * --preflight} and the default gate run alone: it builds the plan of each replayable suite row without
 * compiling or launching anything.
 *
 * <p>Per row it loads {@code smoke.properties}, resolves {@code runner.source}, validates the runner's plan
 * ({@code cycle.inputs}, the composite nested sources, the native source closure), checks that every
 * repository path the descriptor names exists and that no value still spells a pre-restructure root, and
 * checks the declared products against the configured modules. It then computes every row key. Each bad
 * row is listed, so one run shows the whole damage of a layout change.
 */
final class ProtocolPreflight {
  /** Repository roots a descriptor value may name; each such value must exist. */
  private static final String ROOTS =
      "(?:games|playtest|platform|loaders|oracles|evidence|census|toolchains|gate|contracts|tools)/[A-Za-z0-9_./+-]*";
  /** Top-level roots that the restructure moved under games/, platform/, playtest/ and evidence/. */
  private static final String OLD_ROOTS = "(?:adapters|modules|smokes|artifacts|testkit)/[A-Za-z0-9_./+-]*";
  /** Descriptor keys that record a historical value and are never resolved. */
  private static final Set<String> HISTORICAL = Set.of("cycle.legacy.source", "cycle.migration");

  private ProtocolPreflight() {
  }

  public static void main(String[] arguments) {
    try {
      if (arguments.length != 0) throw new IllegalArgumentException("usage: ProtocolPreflight");
      ExternalConformance host = new ExternalConformance();
      List<String> ids = new ArrayList<>();
      host.qualifyRunner.collectQualifyIds(host.root.resolve(ProtocolRowKeys.SUITE), ".*", ids);
      require(host, ids);
    } catch (Exception error) {
      System.err.println("protocol preflight failed: " + error.getMessage());
      System.exit(1);
    }
  }

  /** Throws, listing every bad row, unless the plan of each of {@code ids} builds. */
  static void require(ExternalConformance host, List<String> ids) throws Exception {
    long start = System.nanoTime();
    List<String> problems = check(host.root, host.capture, ids);
    long millis = (System.nanoTime() - start) / 1_000_000;
    if (!problems.isEmpty()) {
      problems.forEach(problem -> System.err.println("protocol preflight: " + problem));
      throw new IllegalStateException(problems.size() + " problems in " + ids.size() + " rows");
    }
    System.out.println("protocol preflight: " + ids.size() + " rows build their plans (" + millis + " ms)");
  }

  /** One line per problem, each prefixed with its row; empty when every row's plan builds. */
  static List<String> check(Path root, ProtocolCandidateRun capture, List<String> ids) throws Exception {
    RepositoryConfiguration configuration = new RepositoryConfiguration(root);
    configuration.load();
    Set<String> modules = new TreeSet<>(configuration.modules());
    List<String> problems = new ArrayList<>();
    for (String id : ids) {
      try {
        for (String problem : row(root, capture, id, modules)) problems.add(id + ": " + problem);
      } catch (Exception error) {
        problems.add(id + ": " + error.getMessage());
      }
    }
    try {
      new ProtocolRowKeys(root, null).keys(ids, "preflight");
    } catch (Exception error) {
      problems.add("row keys: " + error.getMessage());
    }
    return problems;
  }

  /** The problems of one row. A plan that cannot be built throws its validator's message. */
  static List<String> row(Path root, ProtocolCandidateRun capture, String id, Set<String> modules)
      throws Exception {
    Path smoke = root.resolve(ProtocolRowKeys.SMOKES).resolve(id);
    Properties config = new Properties();
    DataDrivenSupport.load(smoke.resolve("smoke.properties"), config);
    List<String> problems = new ArrayList<>();
    if (!id.equals(config.getProperty("id", "").trim())) problems.add("id differs: " + config.getProperty("id"));
    for (String key : new TreeSet<>(config.stringPropertyNames())) {
      if (HISTORICAL.contains(key)) continue;
      for (String value : config.getProperty(key).split(",")) {
        String path = value.trim();
        if (path.matches(OLD_ROOTS)) problems.add(key + " names a pre-restructure path: " + path);
        else if (path.matches(ROOTS) && !Files.exists(root.resolve(path))
            && !Files.exists(root.resolve(SmokeDiscovery.normalizeRunner(path))))
          problems.add(key + " names a missing path: " + path);
      }
    }
    String source = SmokeDiscovery.normalizeRunner(DataDrivenSupport.value(config, "runner.source"));
    String runner = Path.of(source).getFileName().toString().replaceFirst("\\.java$", "");
    List<String> inputs = List.of(), products = new ArrayList<>(), files = new ArrayList<>();
    List<String> dirs = new ArrayList<>();
    String artifact = null;
    if (runner.equals("DataDrivenCycle") || ProtocolQualifyRunner.usesAdapterPlan(runner)) {
      DataDrivenCyclePlan plan = capture.plan(id, true);
      inputs = plan.inputs;
      artifact = plan.artifact;
      products.addAll(ExternalConformance.products(plan.inputs, plan.compileProducts));
      products.addAll(ExternalConformance.products(plan.inputs, plan.runtimeProducts));
      dirs.add(ProtocolRowKeys.SCENARIOS + id + "/src");
    } else if (runner.equals("CompositeCycle")) {
      CompositeCyclePlan plan = CompositeCyclePlan.load(root, id);
      inputs = plan.inputs;
      artifact = plan.artifact;
      files.addAll(plan.nestedSources);
      products.addAll(ExternalConformance.products(plan.inputs, plan.compileProducts));
      products.addAll(ExternalConformance.products(plan.inputs, plan.runtimeProducts));
      dirs.add(ProtocolRowKeys.SCENARIOS + id + "/src");
    } else if (runner.equals("NativeInventoryRenderCycle")) {
      NativeDifferentialCapture.sources(root, id, config);
    }
    dirs.addAll(inputs);
    if (artifact != null) files.add(artifact);
    for (String dir : dirs)
      if (!Files.isDirectory(root.resolve(dir)) || DataDrivenSupport.javaFiles(root.resolve(dir)).isEmpty())
        problems.add("no Java sources under " + dir);
    for (String file : files)
      if (!Files.isRegularFile(root.resolve(file))) problems.add("missing file " + file);
    for (String product : new TreeSet<>(products))
      if (!modules.contains(product)) problems.add("unknown product module " + product);
    return problems;
  }
}
