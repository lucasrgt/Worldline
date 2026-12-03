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
 * Writes per-mod TSV reports strictly under gitignored {@code local/reports/mods-<game>/} and syncs
 * dumped game classes into {@code coverage/classes} so {@link ClientstepCoverage} sees them.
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
    List<ClientstepVariant.Archive> mods = new ArrayList<ClientstepVariant.Archive>();
    for (int i = 0; i < variant.archives.size(); i++) {
      if (variant.archives.get(i).kind.equals("mod"))
        mods.add(variant.archives.get(i));
    }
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
      Path classes = modClasses(w, dir, tag + "-classes", dump, mod.file);
      Path xml = dir.resolve(tag + ".xml");
      w.run(List.of(ClientstepWorkspace.java("java"), "-Xmx1g", "-jar", w.jacoco("cli").toString(),
          "report", merged.toString(), "--classfiles", classes.toString(),
          "--xml", xml.toString()), 300);
      Element doc = parse(xml);
      Path tsv = reportDir.resolve(variant.id + "-" + mod.id + "-coverage.tsv");
      writeTsv(tsv, variant.id, mod.id, cases.size(), doc);
      int[] meth = sum(doc, "METHOD"), line = sum(doc, "LINE");
      int[] br = sum(doc, "BRANCH"), ins = sum(doc, "INSTRUCTION");
      System.out.println("  mod coverage aggregate [" + mod.id + "] (" + cases.size()
          + " runs): methods " + meth[1] + "/" + (meth[0] + meth[1])
          + ", lines " + line[1] + "/" + (line[0] + line[1])
          + ", branches " + br[1] + "/" + (br[0] + br[1])
          + ", instructions " + ins[1] + "/" + (ins[0] + ins[1])
          + "; " + w.root.relativize(tsv));
    }
  }

  private static Path modClasses(ClientstepWorkspace w, Path dir, String target, Path dump,
      Path archive) throws IOException {
    Path classes = dir.resolve(target);
    if (Files.exists(classes))
      w.delete(classes);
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
      int[] m = counter(type, "METHOD"), l = counter(type, "LINE");
      int[] b = counter(type, "BRANCH"), ins = counter(type, "INSTRUCTION");
      rows.add(new String[] {type.getAttribute("name"),
          m[1] + "/" + (m[0] + m[1]), l[1] + "/" + (l[0] + l[1]),
          b[1] + "/" + (b[0] + b[1]), ins[1] + "/" + (ins[0] + ins[1])});
    }
    rows.sort((a, b) -> a[0].compareTo(b[0]));
    StringBuilder out = new StringBuilder("# Aggregate JaCoCo 0.8.12 coverage for ")
        .append(variantId).append(" mod ").append(modId).append(" over ").append(count)
        .append(" runs\nclass\tmethods\tlines\tbranches\tinstructions\n");
    for (int i = 0; i < rows.size(); i++)
      out.append(String.join("\t", rows.get(i))).append('\n');
    Files.writeString(tsv, out.toString(), StandardCharsets.UTF_8);
  }

  private static Element parse(Path xml) throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    return factory.newDocumentBuilder().parse(xml.toFile()).getDocumentElement();
  }

  private static int[] sum(Element root, String type) {
    int[] out = new int[2];
    NodeList list = root.getChildNodes();
    for (int i = 0; i < list.getLength(); i++) {
      if (list.item(i) instanceof Element el && el.getTagName().equals("counter")
          && type.equals(el.getAttribute("type"))) {
        out[0] += Integer.parseInt(el.getAttribute("missed"));
        out[1] += Integer.parseInt(el.getAttribute("covered"));
      }
    }
    return out;
  }

  private static int[] counter(Element cls, String type) {
    return sum(cls, type);
  }
}
