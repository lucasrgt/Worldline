import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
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
 * Per-mod JaCoCo 0.8.12 line, branch and method coverage for client mod-variant runs. Writes
 * per-mod TSV reports strictly under gitignored {@code local/reports/mods-<game>/}.
 */
final class ClientstepModCoverage {
  private ClientstepModCoverage() {
  }

  static void aggregate(ClientstepWorkspace w, ClientstepVariant variant, List<String> runs)
      throws Exception {
    List<ClientstepVariant.Archive> mods = modArchives(variant);
    if (mods.isEmpty() || runs.isEmpty())
      return;
    Path dir = w.out.resolve("coverage");
    Path merged = dir.resolve(variant.id + "-aggregate.exec");
    List<String> merge = new ArrayList<String>();
    merge.add(ClientstepWorkspace.java("java"));
    merge.add("-Xmx1g");
    merge.add("-jar");
    merge.add(w.jacoco("cli").toString());
    merge.add("merge");
    for (int i = 0; i < runs.size(); i++)
      merge.add(dir.resolve(runs.get(i) + ".exec").toString());
    merge.add("--destfile");
    merge.add(merged.toString());
    w.run(merge, 300);
    Path reportDir = w.root.resolve("local/reports/mods-" + w.game.id);
    Files.createDirectories(reportDir);
    for (int i = 0; i < mods.size(); i++) {
      ClientstepVariant.Archive mod = mods.get(i);
      String tag = variant.id + "-" + mod.id + "-aggregate";
      Path classes = modClasses(dir, tag + "-classes", runs, mod.file);
      Path xml = dir.resolve(tag + ".xml");
      w.run(List.of(ClientstepWorkspace.java("java"), "-Xmx1g", "-jar",
          w.jacoco("cli").toString(), "report", merged.toString(), "--classfiles",
          classes.toString(), "--xml", xml.toString(), "--html",
          dir.resolve(tag + "-html").toString()), 300);
      Element doc = parse(xml);
      Path tsv = reportDir.resolve(variant.id + "-" + mod.id + "-coverage.tsv");
      writeTsv(tsv, variant.id, mod.id, runs, doc);
      int[] lines = counter(doc, "LINE"), branches = counter(doc, "BRANCH");
      int[] methods = counter(doc, "METHOD"), instr = counter(doc, "INSTRUCTION");
      System.out.println("  mod coverage aggregate [" + mod.id + "] (" + runs.size()
          + " runs): methods " + ratio(methods) + ", lines " + ratio(lines)
          + " (" + pct(lines) + "), branches " + ratio(branches) + " (" + pct(branches)
          + "), instructions " + ratio(instr) + " (" + pct(instr) + "); "
          + w.root.relativize(tsv));
    }
  }

  private static Path modClasses(Path dir, String target, List<String> runs, Path archive)
      throws IOException {
    Path classes = dir.resolve(target);
    if (Files.exists(classes))
      SafeTreeDelete.delete(classes);
    Files.createDirectories(classes);
    Set<String> members = new TreeSet<String>();
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
      for (ZipEntry e = zip.getNextEntry(); e != null; e = zip.getNextEntry())
        if (!e.isDirectory() && e.getName().endsWith(".class") && !e.getName().contains(".."))
          members.add(e.getName());
    }
    for (int i = 0; i < runs.size(); i++) {
      Path dump = dir.resolve(runs.get(i) + "-classes");
      for (String member : members) {
        Path dumped = dump.resolve(member);
        if (Files.isRegularFile(dumped)) {
          Path dest = classes.resolve(member);
          Files.createDirectories(dest.getParent());
          Files.copy(dumped, dest, StandardCopyOption.REPLACE_EXISTING);
        }
      }
    }
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
      for (ZipEntry e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
        if (!members.contains(e.getName()))
          continue;
        Path dest = classes.resolve(e.getName());
        if (!Files.exists(dest)) {
          Files.createDirectories(dest.getParent());
          Files.write(dest, zip.readAllBytes());
        }
      }
    }
    return classes;
  }

  private static void writeTsv(Path tsv, String variantId, String modId, List<String> runs,
      Element doc) throws IOException {
    List<String[]> rows = new ArrayList<String[]>();
    NodeList types = doc.getElementsByTagName("class");
    for (int i = 0; i < types.getLength(); i++) {
      Element type = (Element) types.item(i);
      rows.add(new String[] {type.getAttribute("name"), ratio(counter(type, "METHOD")),
          ratio(counter(type, "LINE")), ratio(counter(type, "BRANCH")),
          ratio(counter(type, "INSTRUCTION"))});
    }
    rows.sort((a, b) -> a[0].compareTo(b[0]));
    StringBuilder out = new StringBuilder("# Aggregate JaCoCo 0.8.12 coverage for ")
        .append(variantId).append(" client mod ").append(modId).append(" over ")
        .append(runs.size()).append(" runs\nclass\tmethods\tlines\tbranches\tinstructions\n");
    for (int i = 0; i < rows.size(); i++)
      out.append(String.join("\t", rows.get(i))).append('\n');
    Files.writeString(tsv, out.toString(), StandardCharsets.UTF_8);
  }

  private static Element parse(Path xml) throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    return factory.newDocumentBuilder().parse(xml.toFile()).getDocumentElement();
  }

  private static int[] counter(Element node, String type) {
    NodeList list = node.getChildNodes();
    for (int i = 0; i < list.getLength(); i++) {
      if (list.item(i) instanceof Element child && child.getTagName().equals("counter")
          && child.getAttribute("type").equals(type))
        return new int[] {Integer.parseInt(child.getAttribute("missed")),
            Integer.parseInt(child.getAttribute("covered"))};
    }
    return new int[] {0, 0};
  }

  private static String ratio(int[] c) { return c[1] + "/" + (c[0] + c[1]); }

  private static String pct(int[] c) {
    int total = c[0] + c[1];
    return total == 0 ? "0.0%" : String.format(java.util.Locale.ROOT, "%.1f%%", 100.0 * c[1] / total);
  }

  private static List<ClientstepVariant.Archive> modArchives(ClientstepVariant variant) {
    List<ClientstepVariant.Archive> mods = new ArrayList<ClientstepVariant.Archive>();
    for (int i = 0; i < variant.archives.size(); i++)
      if (variant.archives.get(i).kind.equals("mod"))
        mods.add(variant.archives.get(i));
    return mods;
  }
}
