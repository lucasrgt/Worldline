import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Optional JaCoCo coverage of the official server JAR during a lockstep run
 * ({@code WORLDLINE_LOCKSTEP_COVERAGE=1}). The first official process runs with the JaCoCo agent
 * from {@code local/jacoco/} (never committed) and dumps every game class exactly as the lockstep
 * class loader defined it, so execution data matches the rewritten bytes; classes the run never
 * loaded are added from the JAR so totals cover all of it. The report lists each official method
 * that ran, translated to mapped names through RetroMCP conf/mappings.tiny.
 */
final class ServerLockstepCoverage {
  private static final String VERSION = "0.8.12";
  private static final Pattern DESCRIPTOR_CLASS = Pattern.compile("L([^;]+);");

  private ServerLockstepCoverage() {
  }

  static boolean enabled() {
    return "1".equals(System.getenv("WORLDLINE_LOCKSTEP_COVERAGE"));
  }

  static List<String> agentOptions(Path root, Path out, String name) {
    Path agent = jar(root, "org.jacoco.agent-" + VERSION + "-runtime.jar");
    Path directory = out.resolve("coverage");
    String options = "=destfile=" + directory.resolve(name + ".exec")
        + ",inclnolocationclasses=true,excludes=Lockstep*:Official*:Mapped*:HexDigest*";
    return List.of("-javaagent:" + agent + options, "-Dlockstep.dump=" + directory.resolve(name + "-classes"));
  }

  static void report(Path root, Path out, String name, Path officialJar) throws Exception {
    Path directory = out.resolve("coverage");
    addUnloaded(officialJar, directory.resolve(name + "-classes"));
    Path xml = directory.resolve(name + ".xml");
    ProcessCapture.require(root, List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
        "-jar", jar(root, "org.jacoco.cli-" + VERSION + "-nodeps.jar").toString(), "report",
        directory.resolve(name + ".exec").toString(), "--classfiles", directory.resolve(name + "-classes").toString(),
        "--xml", xml.toString(), "--html", directory.resolve(name + "-html").toString()), 300);
    Map<String, String[]> names = mappings(root.resolve("local/workspaces/b1.7.3/conf/mappings.tiny"));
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
            names.getOrDefault(owner, new String[] {owner})[0], method.getAttribute("name")});
        rows.append(mapped[0]).append('.').append(mapped[1]).append('\t').append(key).append('\t')
            .append(instructions[1]).append('/').append(instructions[0] + instructions[1]).append('\t')
            .append(branches[1]).append('/').append(branches[0] + branches[1]).append('\n');
      }
    }
    Path tsv = directory.resolve(name + "-methods.tsv");
    Files.writeString(tsv, rows.toString(), StandardCharsets.UTF_8);
    int[] instructions = counter(report, "INSTRUCTION"), branches = counter(report, "BRANCH");
    System.out.println("  coverage " + name + ": " + ran + "/" + total + " methods ran, instructions "
        + instructions[1] + "/" + (instructions[0] + instructions[1]) + ", branches " + branches[1] + "/"
        + (branches[0] + branches[1]) + "; " + root.relativize(tsv));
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
  private static int[] counter(Element element, String type) {
    NodeList children = element.getChildNodes();
    for (int index = 0; index < children.getLength(); index++)
      if (children.item(index) instanceof Element child && child.getTagName().equals("counter")
          && child.getAttribute("type").equals(type))
        return new int[] {Integer.parseInt(child.getAttribute("missed")),
            Integer.parseInt(child.getAttribute("covered"))};
    return new int[] {0, 0};
  }

  /**
   * Official {@code owner.name(desc)} to mapped {class, method}, and official class to mapped
   * {class}, from RetroMCP tiny v2 (namespaces named, client, server).
   */
  private static Map<String, String[]> mappings(Path tiny) throws IOException {
    Map<String, String> classes = new HashMap<>();
    List<String[]> methods = new ArrayList<>();
    String current = null;
    for (String line : Files.readAllLines(tiny, StandardCharsets.UTF_8)) {
      String[] column = line.split("\t", -1);
      if (column[0].equals("c") && column.length > 3) {
        current = column[1];
        if (!column[3].isEmpty())
          classes.put(current, column[3]);
      } else if (current != null && column.length > 5 && column[1].equals("m") && !column[5].isEmpty()) {
        methods.add(new String[] {current, column[2], column[3], column[5]});
      }
    }
    Map<String, String[]> result = new HashMap<>();
    classes.forEach((named, official) ->
        result.put(official, new String[] {named.substring(named.lastIndexOf('/') + 1)}));
    for (String[] method : methods) {
      String owner = classes.get(method[0]);
      if (owner == null)
        continue;
      Matcher matcher = DESCRIPTOR_CLASS.matcher(method[1]);
      StringBuilder descriptor = new StringBuilder();
      while (matcher.find())
        matcher.appendReplacement(descriptor,
            Matcher.quoteReplacement("L" + classes.getOrDefault(matcher.group(1), matcher.group(1)) + ";"));
      matcher.appendTail(descriptor);
      String simple = method[0].substring(method[0].lastIndexOf('/') + 1);
      result.put(owner + "." + method[3] + descriptor, new String[] {simple, method[2]});
    }
    return result;
  }

  private static Path jar(Path root, String name) {
    Path jar = root.resolve("local/jacoco").resolve(name);
    if (!Files.isRegularFile(jar))
      throw new IllegalStateException("coverage needs " + root.relativize(jar)
          + " (Maven Central org.jacoco " + VERSION + "; keep it under local/)");
    return jar;
  }
}
