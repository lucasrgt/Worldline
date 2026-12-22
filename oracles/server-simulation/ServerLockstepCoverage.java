import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Optional JaCoCo coverage of a server lockstep twin ({@code WORLDLINE_LOCKSTEP_COVERAGE=1};
 * set {@code WORLDLINE_LOCKSTEP_COVERAGE_TWIN=mapped} for the mapped twin). Runs under the JaCoCo
 * agent from {@code local/jacoco/} (never committed) and dumps every game class as defined by the
 * lockstep class loader so execution data matches rewritten bytes; unloaded classes are added from
 * the JAR or mapped bin directory so totals cover every class.
 */
final class ServerLockstepCoverage {
  private static final String VERSION = "0.8.12";

  private ServerLockstepCoverage() {
  }

  static boolean enabled() {
    return "1".equals(System.getenv("WORLDLINE_LOCKSTEP_COVERAGE"));
  }

  /** Whether one official process gives this run all it measures: coverage is off, or measures the official twin. */
  static boolean officialOrOff() {
    return !enabled() || targetTwin().equals("official");
  }

  static String targetTwin() {
    String twin = System.getenv("WORLDLINE_LOCKSTEP_COVERAGE_TWIN");
    return "mapped".equals(twin) ? "mapped" : "official";
  }

  static List<String> policyLines(Path root) throws IOException {
    return java.util.Collections.singletonList("own " + agentJar(root).toRealPath());
  }

  static Path agentJar(Path root) {
    return jar(root, "org.jacoco.agent-" + VERSION + "-runtime.jar");
  }

  static List<String> agentOptions(Path root, Path out, String name) throws IOException {
    Path agent = agentJar(root);
    Path directory = out.resolve("coverage");
    if (Files.exists(directory.resolve(name + "-classes")))
      SafeTreeDelete.delete(directory.resolve(name + "-classes"));
    String options = "=destfile=" + directory.resolve(name + ".exec")
        + ",append=false,inclnolocationclasses=true,excludes=Lockstep*:Official*:Mapped*:Intermediary*:HexDigest*";
    return List.of("-javaagent:" + agent + options, "-Dlockstep.dump=" + directory.resolve(name + "-classes"));
  }

  static void report(Path root, Path out, String name, ServerLockstepGame game) throws Exception {
    Path directory = out.resolve("coverage");
    boolean mappedTwin = targetTwin().equals("mapped");
    Path source = mappedTwin ? game.mappedBin(root) : game.officialJar(root);
    Path classfiles = reportClasses(directory, name + "-report-classes", List.of(name), source, mappedTwin);
    Path xml = directory.resolve(name + ".xml");
    ProcessCapture.require(root, List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx1g",
        "-jar", jar(root, "org.jacoco.cli-" + VERSION + "-nodeps.jar").toString(), "report",
        directory.resolve(name + ".exec").toString(), "--classfiles", classfiles.toString(),
        "--xml", xml.toString(), "--html", directory.resolve(name + "-html").toString()), 300);
    Map<String, String[]> names = mappedTwin ? Map.of() : ServerLockstepSubsystems.mappings(game.mappings(root));
    var factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    Element report = factory.newDocumentBuilder().parse(xml.toFile()).getDocumentElement();
    StringBuilder rows = new StringBuilder("method\tofficial\tinstructions\tbranches\n");
    int ran = 0, total = 0;
    NodeList classes = report.getElementsByTagName("class");
    for (int c = 0; c < classes.getLength(); c++) {
      Element type = (Element) classes.item(c);
      String owner = type.getAttribute("name");
      NodeList methods = type.getElementsByTagName("method");
      for (int m = 0; m < methods.getLength(); m++) {
        Element method = (Element) methods.item(m);
        total++;
        int[] instructions = counter(method, "INSTRUCTION"), branches = counter(method, "BRANCH");
        if (instructions[1] == 0)
          continue;
        ran++;
        String key = owner + "." + method.getAttribute("name") + method.getAttribute("desc");
        String[] mapped = names.getOrDefault(key, new String[] {
            ServerLockstepSubsystems.simpleName(owner, names), method.getAttribute("name")});
        rows.append(mapped[0]).append('.').append(mapped[1]).append('\t').append(key).append('\t')
            .append(instructions[1]).append('/').append(instructions[0] + instructions[1]).append('\t')
            .append(branches[1]).append('/').append(branches[0] + branches[1]).append('\n');
      }
    }
    Path tsv = directory.resolve(name + "-methods.tsv");
    Files.writeString(tsv, rows.toString(), StandardCharsets.UTF_8);
    int[] lines = counter(report, "LINE"), branches = counter(report, "BRANCH");
    int[] simulation = subsystemBranches(report, names).get("simulation");
    System.out.println("  coverage " + name + " (" + targetTwin() + "): " + ran + "/" + total
        + " methods, lines " + lines[1] + "/" + (lines[0] + lines[1]) + ", branches " + branches[1] + "/"
        + (branches[0] + branches[1]) + ", sim lines " + simulation[5] + "/" + (simulation[4] + simulation[5])
        + " (" + percent(simulation[4], simulation[5]) + "), sim branches " + simulation[1] + "/"
        + (simulation[0] + simulation[1]) + " (" + percent(simulation[0], simulation[1]) + "); "
        + root.relativize(tsv));
  }

  /**
   * Merges the execution data of every named run and reports it against the union of their
   * dumped classes: overall and per-subsystem method, line and branch coverage, the largest
   * uncovered simulation classes, and a per-class TSV written to {@code tsv}.
   */
  static void aggregate(Path root, Path out, List<String> runs, ServerLockstepGame game, Path tsv)
      throws Exception {
    Path directory = out.resolve("coverage");
    boolean mappedTwin = targetTwin().equals("mapped");
    Path source = mappedTwin ? game.mappedBin(root) : game.officialJar(root);
    Path classes = reportClasses(directory, "aggregate-classes", runs, source, mappedTwin);
    Path merged = directory.resolve("aggregate.exec");
    Files.deleteIfExists(merged);
    List<String> merge = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
        "-Xmx1g", "-jar", jar(root, "org.jacoco.cli-" + VERSION + "-nodeps.jar").toString(), "merge"));
    runs.forEach(run -> merge.add(directory.resolve(run + ".exec").toString()));
    merge.addAll(List.of("--destfile", merged.toString()));
    ProcessCapture.require(root, merge, 300);
    Path xml = directory.resolve("aggregate.xml");
    ProcessCapture.require(root, List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx1g",
        "-jar", jar(root, "org.jacoco.cli-" + VERSION + "-nodeps.jar").toString(), "report",
        merged.toString(), "--classfiles", classes.toString(),
        "--xml", xml.toString(), "--html", directory.resolve("aggregate-html").toString()), 300);
    Map<String, String[]> names = mappedTwin ? Map.of() : ServerLockstepSubsystems.mappings(game.mappings(root));
    var factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    Element report = factory.newDocumentBuilder().parse(xml.toFile()).getDocumentElement();
    List<String[]> rows = new ArrayList<>();
    NodeList types = report.getElementsByTagName("class");
    for (int c = 0; c < types.getLength(); c++) {
      Element type = (Element) types.item(c);
      String raw = type.getAttribute("name");
      String mapped = ServerLockstepSubsystems.simpleName(raw, names);
      int[] methods = counter(type, "METHOD"), branches = counter(type, "BRANCH"),
          instructions = counter(type, "INSTRUCTION"), lines = counter(type, "LINE");
      rows.add(new String[] {mapped, raw, ServerLockstepSubsystems.subsystem(mapped),
          methods[1] + "/" + (methods[0] + methods[1]),
          branches[1] + "/" + (branches[0] + branches[1]),
          (mappedTwin ? lines[1] + "/" + (lines[0] + lines[1])
              : instructions[1] + "/" + (instructions[0] + instructions[1])),
          Integer.toString(branches[0])});
    }
    rows.sort((left, right) -> left[0].compareTo(right[0]));
    String lastCol = mappedTwin ? "lines" : "instructions";
    StringBuilder text = new StringBuilder(
        "# Aggregate JaCoCo coverage (" + game.id + " " + targetTwin() + ") over every lockstep script.\n"
            + "# Regenerate: WORLDLINE_LOCKSTEP_COVERAGE=1 java gate/Gate.java"
            + " --server-lockstep verify" + (game.is125() ? " --game 1.2.5" : "") + "\n"
            + "class\tofficial\tsubsystem\tmethods\tbranches\t" + lastCol + "\n");
    for (String[] row : rows)
      text.append(String.join("\t", java.util.Arrays.copyOf(row, 6))).append('\n');
    Files.writeString(tsv, text.toString(), StandardCharsets.UTF_8);
    int[] methods = counter(report, "METHOD"), branches = counter(report, "BRANCH"),
        lines = counter(report, "LINE");
    System.out.println("  coverage aggregate (" + game.id + " " + targetTwin() + ") of " + runs.size()
        + " runs: methods " + methods[1] + "/" + (methods[0] + methods[1]) + ", lines " + lines[1] + "/"
        + (lines[0] + lines[1]) + " (" + percent(lines[0], lines[1]) + "), branches " + branches[1] + "/"
        + (branches[0] + branches[1]) + " (" + percent(branches[0], branches[1]) + "); "
        + root.relativize(tsv));
    Map<String, int[]> groups = subsystemBranches(report, names);
    for (Map.Entry<String, int[]> group : groups.entrySet()) {
      int[] v = group.getValue();
      System.out.println("    " + group.getKey() + ": lines " + v[5] + "/" + (v[4] + v[5]) + " ("
          + percent(v[4], v[5]) + "), branches " + v[1] + "/" + (v[0] + v[1]) + " (" + percent(v[0], v[1])
          + "), methods " + v[3] + "/" + (v[2] + v[3]));
    }
    rows.removeIf(row -> !ServerLockstepSubsystems.SIMULATION.contains(row[2]));
    rows.sort((left, right) -> Integer.compare(Integer.parseInt(right[6]), Integer.parseInt(left[6])));
    StringBuilder top = new StringBuilder("    largest uncovered simulation classes (missed branches):");
    for (String[] row : rows.subList(0, Math.min(15, rows.size())))
      top.append(' ').append(row[0]).append('=').append(row[6]);
    System.out.println(top);
  }

  /** {missed, covered} branches, methods and lines per subsystem, plus "simulation". */
  private static Map<String, int[]> subsystemBranches(Element report, Map<String, String[]> names) {
    Map<String, int[]> groups = new java.util.TreeMap<>();
    NodeList types = report.getElementsByTagName("class");
    for (int c = 0; c < types.getLength(); c++) {
      Element type = (Element) types.item(c);
      String group = ServerLockstepSubsystems.subsystem(
          ServerLockstepSubsystems.simpleName(type.getAttribute("name"), names));
      int[] branches = counter(type, "BRANCH"), methods = counter(type, "METHOD"),
          lines = counter(type, "LINE");
      List<String> keys = ServerLockstepSubsystems.SIMULATION.contains(group)
          ? List.of(group, "simulation") : List.of(group);
      for (String key : keys) {
        int[] sum = groups.computeIfAbsent(key, k -> new int[6]);
        sum[0] += branches[0];
        sum[1] += branches[1];
        sum[2] += methods[0];
        sum[3] += methods[1];
        sum[4] += lines[0];
        sum[5] += lines[1];
      }
    }
    groups.computeIfAbsent("simulation", k -> new int[6]);
    return groups;
  }

  static String percent(int missed, int covered) {
    int total = missed + covered;
    return total == 0 ? "-" : String.format(java.util.Locale.ROOT, "%.1f%%", 100.0 * covered / total);
  }

  /**
   * Builds a class directory for a report: the classes every run dumped exactly as the lockstep
   * loader defined them (rewritten bytes match their execution data), then every unloaded class.
   */
  private static Path reportClasses(Path directory, String target, List<String> runs, Path source,
      boolean mappedTwin) throws IOException {
    Path classes = directory.resolve(target);
    if (Files.exists(classes))
      SafeTreeDelete.delete(classes);
    Files.createDirectories(classes);
    for (String run : runs) {
      Path dump = directory.resolve(run + "-classes");
      try (var files = Files.walk(dump)) {
        for (Path file : files.filter(Files::isRegularFile).toList()) {
          Path copy = classes.resolve(dump.relativize(file).toString());
          Files.createDirectories(copy.getParent());
          Files.copy(file, copy, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
      }
    }
    if (mappedTwin)
      addUnloadedDir(source, source, classes);
    else
      addUnloaded(source, classes);
    return classes;
  }

  private static void addUnloadedDir(Path base, Path dir, Path classes) throws IOException {
    try (var stream = Files.list(dir)) {
      for (Path entry : stream.toList()) {
        if (Files.isDirectory(entry))
          addUnloadedDir(base, entry, classes);
        else if (entry.toString().endsWith(".class")) {
          Path target = classes.resolve(base.relativize(entry).toString());
          if (!Files.exists(target)) {
            Files.createDirectories(target.getParent());
            Files.copy(entry, target);
          }
        }
      }
    }
  }

  /** Adds every official class the run never loaded, so totals cover the whole JAR. */
  private static void addUnloaded(Path jar, Path classes) throws IOException {
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        Path target = classes.resolve(entry.getName()).normalize();
        if (entry.getName().endsWith(".class") && target.startsWith(classes) && !Files.exists(target)) {
          Files.createDirectories(target.getParent());
          Files.write(target, zip.readAllBytes());
        }
      }
    }
  }

  /** {missed, covered} of the direct counter child of {@code element}. */
  static int[] counter(Element element, String type) {
    NodeList children = element.getChildNodes();
    for (int index = 0; index < children.getLength(); index++)
      if (children.item(index) instanceof Element child && child.getTagName().equals("counter")
          && child.getAttribute("type").equals(type))
        return new int[] {Integer.parseInt(child.getAttribute("missed")),
            Integer.parseInt(child.getAttribute("covered"))};
    return new int[] {0, 0};
  }

  static Path jar(Path root, String name) {
    Path jar = root.resolve("local/jacoco").resolve(name);
    if (!Files.isRegularFile(jar))
      throw new IllegalStateException("coverage needs " + root.relativize(jar)
          + " (Maven Central org.jacoco " + VERSION + "; keep it under local/)");
    return jar;
  }
}
