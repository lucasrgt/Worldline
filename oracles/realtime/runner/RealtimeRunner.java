import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Runs real-time sessions and freezes or checks the tolerance bands.
 *
 * <pre>
 * RealtimeRunner ROOT OUT LAUNCHER_CLASSES CLIENT_CLASSES SERVER_JAR CLIENT_JAR MODE [OPTIONS]
 *   check                          static check of the frozen bands (no game)
 *   measure [--runs N] [--ablation ID] [--server EXE]
 *   freeze [--runs N]              N official runs (default 10) and one run per ablation
 *   verify [--runs N] [--server EXE]
 * </pre>
 */
public final class RealtimeRunner {
  static final String ENTRY = "vanilla/realtime";
  static final String EVIDENCE = "evidence/b1.7.3/vanilla/realtime/bands.txt";
  private final Path root;
  private final Path out;
  private final Path launcher;
  private final Path clientClasses;
  private final Path serverJar;
  private final Path clientJar;
  private final TwinJava twin;
  private final List<RealtimeBands.Run> runs = new ArrayList<>();

  private RealtimeRunner(String[] arguments) throws Exception {
    root = Path.of(arguments[0]);
    out = Path.of(arguments[1]);
    launcher = Path.of(arguments[2]);
    clientClasses = Path.of(arguments[3]);
    serverJar = Path.of(arguments[4]);
    clientJar = Path.of(arguments[5]);
    twin = TwinJava.resolve();
  }

  public static void main(String[] arguments) throws Exception {
    RealtimeRunner runner = new RealtimeRunner(arguments);
    List<String> options = List.of(arguments).subList(7, arguments.length);
    String server = option(options, "--server", null);
    if (!arguments[6].equals("check")) {
      runner.official(runner.serverJar, "server");
      runner.official(runner.clientJar, "client");
    }
    int count = Integer.parseInt(option(options, "--runs", "0"));
    switch (arguments[6]) {
      case "check" -> runner.check();
      case "measure" -> runner.measure(Math.max(1, count), option(options, "--ablation", null), server);
      case "freeze" -> runner.freeze(count == 0 ? 10 : count);
      case "verify" -> System.exit(runner.verify(count == 0 ? (VerifyMode.fast() ? 1 : 3) : count, server));
      default -> throw new IllegalArgumentException("unknown mode " + arguments[6]);
    }
  }

  /** Fails unless {@code jar} has the SHA-256 of {@code games/b1.7.3/artifacts/minecraft-b1.7.3-ROLE.properties}. */
  private void official(Path jar, String role) throws Exception {
    java.util.Properties descriptor = new java.util.Properties();
    try (var in = Files.newInputStream(root.resolve("games/b1.7.3/artifacts/minecraft-b1.7.3-" + role
        + ".properties"))) {
      descriptor.load(in);
    }
    String actual = HexDigest.sha256Hex(Files.readAllBytes(jar));
    if (!actual.equals(descriptor.getProperty("expected.sha256", "").trim()))
      throw new IllegalStateException(jar + " is not the official " + role + " JAR (" + actual + ")");
  }

  private static String option(List<String> options, String name, String fallback) {
    int index = options.indexOf(name);
    return index < 0 ? fallback : options.get(index + 1);
  }

  private void check() throws IOException {
    RealtimeBands bands = RealtimeBands.read(root.resolve(EVIDENCE));
    List<String> problems = bands.problems();
    if (!problems.isEmpty())
      throw new IllegalStateException("real-time bands: " + String.join("; ", problems));
    System.out.println("  real-time bands: " + bands.bands.size() + " properties, "
        + bands.runs.stream().filter(run -> run.tag().startsWith("official-")).count()
        + " official runs, every ablation at or above " + RealtimeBands.SIGNAL + " tolerances");
  }

  private void measure(int count, String ablation, String server) throws Exception {
    RealtimeCatalog.Property property = ablation == null ? null : byAblation(ablation);
    for (int i = 1; i <= count; i++) {
      String kind = server != null ? "candidate-" : property != null ? "ablation-" : "official-";
      Map<String, Double> values = run(kind + i, server, property);
      values.forEach((id, value) -> System.out.println(id + " " + RealtimeBands.number(value)));
    }
  }

  private void freeze(int count) throws Exception {
    VerifyMode.require(false, "real-time freeze");
    if (!twin.recordsEvidence())
      throw new IllegalStateException("a freeze needs JDK 21 or the canonical game JDK, not " + twin.version());
    Map<String, Map<String, Double>> official = new LinkedHashMap<>();
    for (int i = 1; i <= count; i++) {
      String tag = "official-" + i;
      run(tag, null, null).forEach((id, value) -> official.computeIfAbsent(id, key -> new LinkedHashMap<>())
          .put(tag, value));
    }
    Map<String, Double> ablated = new LinkedHashMap<>();
    for (RealtimeCatalog.Property property : RealtimeCatalog.PROPERTIES)
      ablated.put(property.id(), run("ablation-" + property.ablation(), null, property).get(property.id()));
    RealtimeBands bands = RealtimeBands.compute(RealtimeHost.machine(twin.version()), runs, official, ablated);
    Path scratch = out.resolve("freeze/bands.txt");
    bands.write(scratch);
    List<String> problems = bands.problems();
    report(bands, null);
    if (!problems.isEmpty())
      throw new IllegalStateException("not frozen (" + scratch + "): " + String.join("; ", problems));
    bands.write(root.resolve(EVIDENCE));
    VerifyReceipt.write(root, ENTRY, "freeze", count + " official runs, " + bands.bands.size()
        + " ablations caught", Map.of("bands.txt", HexDigest.sha256Hex(Files.readAllBytes(root.resolve(EVIDENCE)))));
  }

  private int verify(int count, String server) throws Exception {
    RealtimeBands bands = RealtimeBands.read(root.resolve(EVIDENCE));
    Map<String, List<Double>> measured = new LinkedHashMap<>();
    for (int i = 1; i <= count; i++)
      run((server == null ? "verify-" : "candidate-") + i, server, null)
          .forEach((id, value) -> measured.computeIfAbsent(id, key -> new ArrayList<>()).add(value));
    Map<String, Double> medians = new LinkedHashMap<>();
    measured.forEach((id, values) -> medians.put(id, RealtimeBands.median(new ArrayList<>(values))));
    int failed = report(bands, medians);
    long checked = bands.bands.keySet().stream().filter(medians::containsKey).count();
    String result = (checked - failed) + "/" + checked + " measured properties within band";
    System.out.println("real-time verify: " + result
        + (server == null ? " (official)" : " (candidate " + server + ")"));
    if (server == null && failed == 0 && twin.recordsEvidence())
      VerifyReceipt.write(root, ENTRY, "verify", result, Map.of());
    return failed == 0 ? 0 : 1;
  }

  /** Prints and saves one line per property; returns how many applicable properties left their band. */
  private int report(RealtimeBands bands, Map<String, Double> measured) throws IOException {
    List<String> lines = new ArrayList<>();
    int failed = 0;
    for (RealtimeBands.Band band : bands.bands.values()) {
      String line = String.format(java.util.Locale.ROOT, "%-28s %-6s band %s +- %s spread %s ablation %s signal %s",
          band.id(), band.side(), RealtimeBands.number(band.center()), RealtimeBands.number(band.tolerance()),
          RealtimeBands.number(band.spread()), band.ablation(), RealtimeBands.number(band.signal()));
      Double value = measured == null ? null : measured.get(band.id());
      if (value != null) {
        boolean pass = band.passes(value);
        failed += pass ? 0 : 1;
        line += " | measured " + RealtimeBands.number(value) + " gap " + RealtimeBands.number(band.gap(value))
            + (pass ? " PASS" : " FAIL");
      } else if (measured != null) {
        line += " | not measured (client side)";
      }
      lines.add(line);
      System.out.println(line);
    }
    Files.createDirectories(out);
    Files.writeString(out.resolve("report.txt"), lines.isEmpty() ? "" : String.join("\n", lines) + "\n",
        StandardCharsets.UTF_8);
    return failed;
  }

  private static RealtimeCatalog.Property byAblation(String ablation) {
    for (RealtimeCatalog.Property property : RealtimeCatalog.PROPERTIES)
      if (property.ablation().equals(ablation))
        return property;
    throw new IllegalArgumentException("unknown ablation " + ablation);
  }

  /**
   * One session. An official run measures the server and the client; a candidate run the server;
   * an ablation run only the side of its property, with that property's patch.
   */
  Map<String, Double> run(String tag, String candidate, RealtimeCatalog.Property ablation) throws Exception {
    Path directory = out.resolve("runs").resolve(tag);
    if (Files.exists(directory))
      SafeTreeDelete.delete(directory);
    Files.createDirectories(directory);
    String before = RealtimeHost.load();
    Instant started = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    boolean serverSide = ablation == null || !ablation.client();
    boolean clientSide = candidate == null && (ablation == null || ablation.client());
    Process client = clientSide ? GameSlots.start(new ProcessBuilder(clientCommand(ablation))
        .redirectErrorStream(true).redirectOutput(directory.resolve("client.log").toFile()), "realtime client")
        : null;
    Map<String, Double> values = new LinkedHashMap<>();
    if (serverSide)
      values.putAll(serverSession(directory, candidate, ablation));
    if (client != null) {
      if (!client.waitFor(120, TimeUnit.SECONDS))
        client.destroyForcibly();
      for (String line : Files.readAllLines(directory.resolve("client.log"), StandardCharsets.UTF_8))
        if (line.startsWith("client.") && line.contains("="))
          values.put(line.substring(0, line.indexOf('=')), Double.parseDouble(line.substring(line.indexOf('=') + 1)));
    }
    String load = before + " after1=" + RealtimeHost.load().split(" ")[0].substring("load1=".length())
        + " started=" + started;
    runs.add(new RealtimeBands.Run(tag, load));
    List<String> lines = new ArrayList<>(List.of("# " + tag + " " + load));
    values.forEach((id, value) -> lines.add(id + " " + RealtimeBands.number(value)));
    Files.writeString(directory.resolve("values.txt"), String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    System.out.println("realtime run " + tag + ": " + values.size() + " values, " + load);
    return values;
  }

  private Map<String, Double> serverSession(Path directory, String candidate, RealtimeCatalog.Property ablation)
      throws Exception {
    Path fixture = RealtimeHost.fixture(out, serverCommand(null), 300);
    List<String> command = candidate != null ? WireExternalCommand.server(candidate) : serverCommand(ablation);
    int startup = candidate != null ? RealtimeHost.candidateStartupSeconds(120) : 180;
    try (RealtimeServer server = RealtimeServer.start(directory.resolve("server"), fixture, command, startup)) {
      RealtimeSession session = new RealtimeSession();
      try {
        session.run(server);
      } finally {
        server.stop(directory.resolve("server.log"));
      }
      List<String> arrivals = new ArrayList<>();
      for (RealtimeProbe.Arrival arrival : session.observer.arrivals())
        arrivals.add((arrival.nanos() - session.start) + "\t" + arrival.id() + (arrival.id() != 0x33 ? ""
            : "\t" + java.util.HexFormat.of().formatHex(arrival.raw(), 1, Math.min(14, arrival.raw().length))));
      Files.writeString(directory.resolve("observer.tsv"),
          arrivals.isEmpty() ? "" : String.join("\n", arrivals) + "\n", StandardCharsets.UTF_8);
      return RealtimeMeasures.of(session);
    }
  }

  private List<String> serverCommand(RealtimeCatalog.Property ablation) throws Exception {
    return gameCommand("1g", serverJar.toString(), ablation, "net.minecraft.server.MinecraftServer", "nogui");
  }

  private List<String> clientCommand(RealtimeCatalog.Property ablation) throws Exception {
    return gameCommand("256m", clientClasses + java.io.File.pathSeparator + clientJar, ablation, "RealtimeClientNet");
  }

  /** A game JVM on the game JDK: the untouched classpath, behind the patched classes for an ablation. */
  private List<String> gameCommand(String heap, String classpath, RealtimeCatalog.Property ablation,
      String... main) throws Exception {
    String path = ablation == null ? classpath
        : patched(classpath, ablation) + java.io.File.pathSeparator + classpath;
    List<String> command = new ArrayList<>(List.of(twin.executable(), "-Xmx" + heap, "-Djava.awt.headless=true",
        "-cp", path));
    command.addAll(List.of(main));
    return command;
  }

  /** The classes {@code ablation} changes, patched on the harness JDK whatever JDK runs the game. */
  private Path patched(String classpath, RealtimeCatalog.Property ablation) throws Exception {
    Path directory = out.resolve("patched").resolve(ablation.ablation());
    if (Files.exists(directory))
      SafeTreeDelete.delete(directory);
    Files.createDirectories(directory);
    Process patcher = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
        "-Xmx256m", "--add-exports", "java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED", "-cp",
        launcher.toString(), "RealtimePatcher", classpath, ablation.patch(), directory.toString()).inheritIO()
        .start();
    if (!patcher.waitFor(60, TimeUnit.SECONDS) || patcher.exitValue() != 0) {
      patcher.destroyForcibly();
      throw new IllegalStateException("could not patch " + ablation.ablation());
    }
    return directory;
  }
}
