import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Per-mod JaCoCo coverage extraction for server-simulation variants
 * ({@code WORLDLINE_LOCKSTEP_COVERAGE=1}). Filters strictly to top-level classes owned by each
 * pinned {@code mod.N} archive, pairing LockstepAgent-dumped rewritten bytes for loaded classes
 * with archive bytes for unloaded classes so totals reflect the complete mod archive.
 */
final class ServerLockstepModCoverage {
  private static final String CLI = "org.jacoco.cli-0.8.12-nodeps.jar";

  private ServerLockstepModCoverage() {
  }

  static void report(Path root, Path out, ServerLockstepVariant variant, List<String> runs)
      throws Exception {
    if (!ServerLockstepCoverage.enabled() || runs.isEmpty() || variant.mods().isEmpty())
      return;
    Path directory = out.resolve("coverage");
    Files.createDirectories(directory);
    Path cli = ServerLockstepCoverage.jar(root, CLI);
    Path exec = mergeExecs(root, cli, directory, variant.id, runs);
    String copyDir = System.getenv("WORLDLINE_LOCKSTEP_COVERAGE_DIR");
    for (ServerLockstepVariant.Archive mod : variant.mods())
      reportMod(root, cli, directory, exec, variant.id, mod, runs, copyDir);
  }

  private static Path mergeExecs(Path root, Path cli, Path directory, String variantId,
      List<String> runs) throws Exception {
    if (runs.size() == 1)
      return directory.resolve(runs.get(0) + ".exec");
    Path merged = directory.resolve(variantId + "-aggregate.exec");
    Files.deleteIfExists(merged);
    List<String> cmd = new ArrayList<>(List.of(javaBin(), "-Xmx1g", "-jar", cli.toString(), "merge"));
    for (String run : runs)
      cmd.add(directory.resolve(run + ".exec").toString());
    cmd.addAll(List.of("--destfile", merged.toString()));
    ProcessCapture.require(root, cmd, 300);
    return merged;
  }

  private static void reportMod(Path root, Path cli, Path directory, Path exec, String variantId,
      ServerLockstepVariant.Archive mod, List<String> runs, String copyDir) throws Exception {
    String prefix = variantId + "-" + mod.id();
    Path classes = directory.resolve(prefix + "-classes");
    if (Files.exists(classes))
      SafeTreeDelete.delete(classes);
    Files.createDirectories(classes);
    int totalClasses = populateModClasses(mod.file(), directory, runs, classes);
    if (totalClasses == 0)
      return;
    Path xml = directory.resolve(prefix + ".xml");
    Path html = directory.resolve(prefix + "-html");
    if (Files.exists(html))
      SafeTreeDelete.delete(html);
    ProcessCapture.require(root, List.of(javaBin(), "-Xmx1g", "-jar", cli.toString(), "report",
        exec.toString(), "--classfiles", classes.toString(), "--xml", xml.toString(),
        "--html", html.toString()), 300);
    var factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    Element doc = factory.newDocumentBuilder().parse(xml.toFile()).getDocumentElement();
    StringBuilder tsv = new StringBuilder("# JaCoCo mod-archive coverage for variant " + variantId
        + " mod " + mod.id() + " (" + runs.size() + " case(s), " + totalClasses + " classes)\n"
        + "class\tmethods\tlines\tbranches\tinstructions\n");
    Map<String, String> rows = new TreeMap<>();
    NodeList types = doc.getElementsByTagName("class");
    for (int index = 0; index < types.getLength(); index++) {
      Element type = (Element) types.item(index);
      String name = type.getAttribute("name");
      int[] m = ServerLockstepCoverage.counter(type, "METHOD");
      int[] l = ServerLockstepCoverage.counter(type, "LINE");
      int[] b = ServerLockstepCoverage.counter(type, "BRANCH");
      int[] i = ServerLockstepCoverage.counter(type, "INSTRUCTION");
      rows.put(name, name + "\t" + ratio(m) + "\t" + ratio(l) + "\t" + ratio(b) + "\t" + ratio(i));
    }
    rows.values().forEach(row -> tsv.append(row).append('\n'));
    int[] m = ServerLockstepCoverage.counter(doc, "METHOD");
    int[] l = ServerLockstepCoverage.counter(doc, "LINE");
    int[] b = ServerLockstepCoverage.counter(doc, "BRANCH");
    int[] i = ServerLockstepCoverage.counter(doc, "INSTRUCTION");
    tsv.append("TOTAL\t").append(ratio(m)).append('\t').append(ratio(l)).append('\t')
        .append(ratio(b)).append('\t').append(ratio(i)).append('\n');
    Path outTsv = directory.resolve(prefix + "-coverage.tsv");
    Files.writeString(outTsv, tsv.toString(), StandardCharsets.UTF_8);
    Path reported = outTsv;
    if (copyDir != null && !copyDir.isBlank()) {
      Path targetDir = root.resolve(copyDir.trim()).normalize();
      Files.createDirectories(targetDir);
      reported = targetDir.resolve(prefix + "-coverage.tsv");
      Files.copy(outTsv, reported, StandardCopyOption.REPLACE_EXISTING);
    }
    System.out.println("  mod coverage " + variantId + " (" + mod.id() + "): methods " + ratio(m)
        + " (" + ServerLockstepCoverage.percent(m[0], m[1]) + "), lines " + ratio(l)
        + " (" + ServerLockstepCoverage.percent(l[0], l[1]) + "), branches " + ratio(b)
        + " (" + ServerLockstepCoverage.percent(b[0], b[1]) + "), instructions " + ratio(i)
        + " (" + ServerLockstepCoverage.percent(i[0], i[1]) + "); " + root.relativize(reported));
  }

  /** Copies dumped rewritten bytes when loaded, else raw archive bytes, for each top-level mod class. */
  private static int populateModClasses(Path archive, Path directory, List<String> runs, Path target)
      throws IOException {
    int count = 0;
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        String name = entry.getName();
        if (entry.isDirectory() || !name.endsWith(".class") || name.startsWith("META-INF/")
            || name.contains(".."))
          continue;
        byte[] raw = zip.readAllBytes();
        Path dest = target.resolve(name).normalize();
        if (!dest.startsWith(target))
          continue;
        Files.createDirectories(dest.getParent());
        Path dumped = findDumped(directory, runs, name);
        if (dumped != null)
          Files.copy(dumped, dest, StandardCopyOption.REPLACE_EXISTING);
        else
          Files.write(dest, raw);
        count++;
      }
    }
    return count;
  }

  private static Path findDumped(Path directory, List<String> runs, String entryName) {
    for (String run : runs) {
      Path candidate = directory.resolve(run + "-classes").resolve(entryName);
      if (Files.isRegularFile(candidate))
        return candidate;
    }
    return null;
  }

  private static String ratio(int[] counter) {
    return counter[1] + "/" + (counter[0] + counter[1]);
  }

  private static String javaBin() {
    return Path.of(System.getProperty("java.home"), "bin", "java").toString();
  }
}
