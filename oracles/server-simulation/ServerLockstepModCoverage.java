import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Per-mod JaCoCo 0.8.12 line, branch and method coverage for mod-variant lockstep runs. Filters
 * classfiles strictly to each {@code mod} archive's own classes (dumped rewritten bytes when
 * loaded, raw archive bytes when unloaded) and writes per-mod TSV reports strictly under
 * gitignored {@code local/reports/mods-<game>/}.
 */
final class ServerLockstepModCoverage {
  private static final String CLI = "org.jacoco.cli-0.8.12-nodeps.jar";

  private ServerLockstepModCoverage() {
  }

  /** The report of one case: a mod variant has its own. One case at a time. */
  static synchronized void either(Path root, Path out, String name, ServerLockstepGame game,
      ServerLockstepVariant variant) throws Exception {
    if (variant == null)
      ServerLockstepCoverage.report(root, out, name, game);
    else
      report(root, out, name, game, variant);
  }

  static void report(Path root, Path out, String name, ServerLockstepGame game,
      ServerLockstepVariant variant) throws Exception {
    List<ServerLockstepVariant.Archive> mods = modArchives(variant);
    if (mods.isEmpty())
      return;
    Path directory = out.resolve("coverage");
    for (ServerLockstepVariant.Archive mod : mods) {
      String tag = name + "-" + mod.id();
      Path classes = modClasses(directory, tag + "-classes", List.of(name), mod.file());
      Path xml = directory.resolve(tag + ".xml");
      runReport(root, directory.resolve(name + ".exec"), classes, xml, directory.resolve(tag + "-html"));
      Element doc = parse(xml);
      int[] lines = ServerLockstepCoverage.counter(doc, "LINE");
      int[] branches = ServerLockstepCoverage.counter(doc, "BRANCH");
      int[] methods = ServerLockstepCoverage.counter(doc, "METHOD");
      System.out.println("  mod coverage " + name + " [" + mod.id() + "]: methods " + methods[1] + "/"
          + (methods[0] + methods[1]) + ", lines " + lines[1] + "/" + (lines[0] + lines[1]) + " ("
          + ServerLockstepCoverage.percent(lines[0], lines[1]) + "), branches " + branches[1] + "/"
          + (branches[0] + branches[1]) + " (" + ServerLockstepCoverage.percent(branches[0], branches[1])
          + ")");
    }
  }

  static void aggregate(Path root, Path out, List<String> runs, ServerLockstepGame game,
      ServerLockstepVariant variant) throws Exception {
    List<ServerLockstepVariant.Archive> mods = modArchives(variant);
    if (mods.isEmpty() || runs.isEmpty())
      return;
    Path directory = out.resolve("coverage");
    Path merged = directory.resolve(variant.id + "-aggregate.exec");
    List<String> merge = new ArrayList<>(List.of(javaBin(), "-Xmx1g", "-jar",
        ServerLockstepCoverage.jar(root, CLI).toString(), "merge"));
    runs.forEach(run -> merge.add(directory.resolve(run + ".exec").toString()));
    merge.addAll(List.of("--destfile", merged.toString()));
    ProcessCapture.require(root, merge, 300);
    Path reportDir = root.resolve("local/reports/mods-" + game.id);
    Files.createDirectories(reportDir);
    for (ServerLockstepVariant.Archive mod : mods) {
      String tag = variant.id + "-" + mod.id() + "-aggregate";
      Path classes = modClasses(directory, tag + "-classes", runs, mod.file());
      Path xml = directory.resolve(tag + ".xml");
      runReport(root, merged, classes, xml, directory.resolve(tag + "-html"));
      Element doc = parse(xml);
      Path tsv = reportDir.resolve(variant.id + "-" + mod.id() + "-coverage.tsv");
      writeTsv(tsv, variant.id, mod.id(), runs, doc);
      int[] lines = ServerLockstepCoverage.counter(doc, "LINE");
      int[] branches = ServerLockstepCoverage.counter(doc, "BRANCH");
      int[] methods = ServerLockstepCoverage.counter(doc, "METHOD");
      int[] instr = ServerLockstepCoverage.counter(doc, "INSTRUCTION");
      System.out.println("  mod coverage aggregate [" + mod.id() + "] (" + runs.size() + " runs): methods "
          + methods[1] + "/" + (methods[0] + methods[1]) + ", lines " + lines[1] + "/"
          + (lines[0] + lines[1]) + " (" + ServerLockstepCoverage.percent(lines[0], lines[1])
          + "), branches " + branches[1] + "/" + (branches[0] + branches[1]) + " ("
          + ServerLockstepCoverage.percent(branches[0], branches[1]) + "), instructions " + instr[1] + "/"
          + (instr[0] + instr[1]) + " (" + ServerLockstepCoverage.percent(instr[0], instr[1]) + "); "
          + root.relativize(tsv));
    }
  }

  private static void writeTsv(Path tsv, String variantId, String modId, List<String> runs, Element doc)
      throws IOException {
    List<String[]> rows = new ArrayList<>();
    NodeList types = doc.getElementsByTagName("class");
    for (int index = 0; index < types.getLength(); index++) {
      Element type = (Element) types.item(index);
      int[] methods = ServerLockstepCoverage.counter(type, "METHOD");
      int[] lines = ServerLockstepCoverage.counter(type, "LINE");
      int[] branches = ServerLockstepCoverage.counter(type, "BRANCH");
      int[] instr = ServerLockstepCoverage.counter(type, "INSTRUCTION");
      rows.add(new String[] {type.getAttribute("name"),
          methods[1] + "/" + (methods[0] + methods[1]),
          lines[1] + "/" + (lines[0] + lines[1]),
          branches[1] + "/" + (branches[0] + branches[1]),
          instr[1] + "/" + (instr[0] + instr[1])});
    }
    rows.sort((left, right) -> left[0].compareTo(right[0]));
    StringBuilder out = new StringBuilder("# Aggregate JaCoCo 0.8.12 coverage for ")
        .append(variantId).append(" mod ").append(modId).append(" over ").append(runs.size())
        .append(" runs\nclass\tmethods\tlines\tbranches\tinstructions\n");
    for (String[] row : rows)
      out.append(String.join("\t", row)).append('\n');
    Files.writeString(tsv, out.toString(), StandardCharsets.UTF_8);
  }

  private static Path modClasses(Path directory, String target, List<String> runs, Path archive)
      throws IOException {
    Path classes = directory.resolve(target);
    if (Files.exists(classes))
      SafeTreeDelete.delete(classes);
    Files.createDirectories(classes);
    Set<String> members = new TreeSet<>();
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry())
        if (!entry.isDirectory() && entry.getName().endsWith(".class") && !entry.getName().contains(".."))
          members.add(entry.getName());
    }
    for (String run : runs) {
      Path dump = directory.resolve(run + "-classes");
      for (String member : members) {
        Path dumped = dump.resolve(member);
        if (Files.isRegularFile(dumped)) {
          Path dest = classes.resolve(member);
          Files.createDirectories(dest.getParent());
          Files.copy(dumped, dest, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
      }
    }
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        if (!members.contains(entry.getName()))
          continue;
        Path dest = classes.resolve(entry.getName());
        if (!Files.exists(dest)) {
          Files.createDirectories(dest.getParent());
          Files.write(dest, zip.readAllBytes());
        }
      }
    }
    return classes;
  }

  private static void runReport(Path root, Path exec, Path classes, Path xml, Path html) throws Exception {
    ProcessCapture.require(root, List.of(javaBin(), "-Xmx1g", "-jar",
        ServerLockstepCoverage.jar(root, CLI).toString(), "report", exec.toString(),
        "--classfiles", classes.toString(), "--xml", xml.toString(), "--html", html.toString()), 300);
  }

  private static Element parse(Path xml) throws Exception {
    var factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    return factory.newDocumentBuilder().parse(xml.toFile()).getDocumentElement();
  }

  private static List<ServerLockstepVariant.Archive> modArchives(ServerLockstepVariant variant) {
    return variant.archives.stream().filter(archive -> archive.kind().equals("mod")).toList();
  }

  private static String javaBin() {
    return Path.of(System.getProperty("java.home"), "bin", "java").toString();
  }
}
