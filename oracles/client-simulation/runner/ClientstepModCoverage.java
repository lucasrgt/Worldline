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
 * Per-mod JaCoCo 0.8.12 method, line, branch, and instruction coverage for client mod variants.
 * Writes per-mod TSV reports strictly under gitignored {@code local/reports/mods-<game>/} and
 * syncs dumped game classes into {@code coverage/classes} so {@link ClientstepCoverage} sees them.
 */
final class ClientstepModCoverage {
  private ClientstepModCoverage() {
  }

  static void aggregate(ClientstepWorkspace w, ClientstepVariant variant, List<String> cases)
      throws Exception {
    Path dir = w.out.resolve("coverage");
    Path dump = dir.resolve("classes-" + variant.id);
    if (Files.isDirectory(dump)) {
      Path shared = dir.resolve("classes");
      Files.createDirectories(shared);
      for (Path file : SafeTreeDelete.paths(dump)) {
        if (Files.isRegularFile(file)) {
          Path dest = shared.resolve(dump.relativize(file).toString());
          Files.createDirectories(dest.getParent());
          Files.copy(file, dest, StandardCopyOption.REPLACE_EXISTING);
        }
      }
    }
    List<ClientstepVariant.Archive> mods = modArchives(variant);
    if (mods.isEmpty() || cases.isEmpty())
      return;
    Path merged = dir.resolve(variant.id + "-aggregate.exec");
    List<String> merge = new ArrayList<String>();
    merge.add(ClientstepWorkspace.java("java"));
    merge.add("-Xmx1g");
    merge.add("-jar");
    merge.add(w.jacoco("cli").toString());
    merge.add("merge");
    for (int i = 0; i < cases.size(); i++)
      merge.add(dir.resolve(variant.id + "-" + cases.get(i) + ".exec").toString());
    merge.add("--destfile");
    merge.add(merged.toString());
    w.run(merge, 300);
    Path reportDir = w.root.resolve("local/reports/mods-" + w.game.id);
    Files.createDirectories(reportDir);
    for (int i = 0; i < mods.size(); i++) {
      ClientstepVariant.Archive mod = mods.get(i);
      String tag = variant.id + "-" + mod.id + "-aggregate";
      Path classes = modClasses(dir, tag + "-classes", dump, mod.file);
      Path xml = dir.resolve(tag + ".xml");
      w.run(List.of(ClientstepWorkspace.java("java"), "-Xmx1g", "-jar",
          w.jacoco("cli").toString(), "report", merged.toString(), "--classfiles",
          classes.toString(), "--xml", xml.toString(), "--html",
          dir.resolve(tag + "-html").toString()), 300);
      Element doc = parse(xml);
      Path tsv = reportDir.resolve(variant.id + "-" + mod.id + "-coverage.tsv");
      writeTsv(tsv, variant.id, mod.id, cases.size(), doc);
      int[] lines = counter(doc, "LINE"), branches = counter(doc, "BRANCH");
      int[] methods = counter(doc, "METHOD"), instr = counter(doc, "INSTRUCTION");
      System.out.println("  mod coverage aggregate [" + mod.id + "] (" + cases.size()
          + " runs): methods " + ratio(methods) + ", lines " + ratio(lines)
          + " (" + pct(lines) + "), branches " + ratio(branches) + " (" + pct(branches)
          + "), instructions " + ratio(instr) + " (" + pct(instr) + "); "
          + w.root.relativize(tsv));
    }
  }

  private static Path modClasses(Path dir, String target, Path dump, Path archive)
      throws IOException {
    Path classes = dir.resolve(target);
    if (Files.exists(classes))
      SafeTreeDelete.delete(classes);
    Files.createDirectories(classes);
    Set<String> members = new TreeSet<String>();
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry())
        if (!entry.isDirectory() && entry.getName().endsWith(".class") && !entry.getName().contains(".."))
          members.add(entry.getName());
    }
    if (Files.isDirectory(dump)) {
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
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        if (!members.contains(entry.getName()))
          continue;
        Path dest = classes.resolve(entry.getName());
        if (!Files.exists(dest)) {
          Files.createDirectories(dest.getParent());
          Files.write(dest, ClientstepWorkspace.readAll(zip));
        }
      }
    }
    return classes;
  }

  private static void writeTsv(Path tsv, String variantId, String modId, int count, Element doc)
      throws IOException {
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
        .append(count).append(" runs\nclass\tmethods\tlines\tbranches\tinstructions\n");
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
