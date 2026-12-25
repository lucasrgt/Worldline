import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * JaCoCo 0.8.12 report over the official client JAR. Dumps rewritten classes alongside unloaded
 * JAR entries so totals cover the entire JAR, grouped by category and (for 1.2.5) by mod-used
 * census classes from {@code census/mod-surface/mod-surface-1.2.5.tsv}.
 */
final class ClientstepCoverage {
  private final ClientstepWorkspace w;

  ClientstepCoverage(ClientstepWorkspace workspace) {
    w = workspace;
  }

  void report() throws Exception {
    Path dir = w.out.resolve("coverage");
    if (!execFiles(dir, "headless").isEmpty()) {
      reportMode(dir, "classes", "analysed", "report.xml", "classes.tsv", "headless", true);
    }
    if (!execFiles(dir, "window").isEmpty()) {
      reportWindow();
      if (!execFiles(dir, "headless").isEmpty()) {
        reportMode(dir, "classes", "analysed-merged", "merged-report.xml", "merged-classes.tsv", "all", false);
      }
    }
  }

  void reportWindow() throws Exception {
    Path dir = w.out.resolve("coverage");
    if (!execFiles(dir, "window").isEmpty()) {
      reportMode(dir, "window-classes", "analysed-window", "window-report.xml", "window-classes.tsv",
          "window", false);
    }
  }

  /** The game classes of a JAR rewritten before the run, as the launcher dumps them when it rewrites in the run. */
  static void unpackGame(Path rewritten, Path dump) throws IOException {
    try (java.util.zip.ZipFile jar = new java.util.zip.ZipFile(rewritten.toFile())) {
      for (java.util.zip.ZipEntry entry : java.util.Collections.list(jar.entries())) {
        String name = entry.getName();
        if (!name.endsWith(".class") || name.indexOf('/') >= 0 && !name.startsWith("net/minecraft/"))
          continue;
        Path target = dump.resolve(name).normalize();
        ClientstepWorkspace.require(target.startsWith(dump), "a class outside the dump: " + name);
        Files.createDirectories(target.getParent());
        try (java.io.InputStream in = jar.getInputStream(entry)) {
          Files.write(target, in.readAllBytes());
        }
      }
    }
  }

  private void reportMode(Path dir, String dumpName, String analysedName, String xmlName, String tsvName,
      String mode, boolean html) throws Exception {
    Path all = dir.resolve(analysedName);
    if (Files.exists(all)) {
      w.delete(all);
    }
    Files.createDirectories(all);
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(w.officialJar()))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        if (entry.getName().endsWith(".class") && !entry.getName().startsWith("META-INF/")) {
          Path target = all.resolve(entry.getName());
          Files.createDirectories(target.getParent());
          Files.write(target, ClientstepWorkspace.readAll(zip));
        }
      }
    }
    if (mode.equals("all")) {
      copyDumpedClasses(dir.resolve("window-classes"), all);
    }
    copyDumpedClasses(dir.resolve(dumpName), all);
    List<Path> execs = execFiles(dir, mode);
    List<String> command = new ArrayList<String>(Arrays.asList(
        ClientstepWorkspace.java("java"), "-Xmx1g", "-jar",
        w.jacoco("cli").toString(), "report"));
    for (Path exec : execs) {
      command.add(exec.toString());
    }
    command.addAll(Arrays.asList("--classfiles", all.toString(),
        "--xml", dir.resolve(xmlName).toString(),
        "--name", w.game.id + " client lockstep (" + mode + ")"));
    if (html) {
      command.addAll(Arrays.asList("--html", dir.resolve("html").toString()));
    }
    w.run(command, 600);
    if (mode.equals("all")) {
      ClientstepCoverageMerge.mergeXml(dir, xmlName,
          ClientstepCoverageMerge.differingClasses(dir.resolve("classes"), dir.resolve("window-classes")));
    }
    summarize(dir, xmlName, tsvName, execs);
  }

  private static void copyDumpedClasses(Path dumped, Path all) throws IOException {
    if (Files.isDirectory(dumped)) {
      for (Path file : SafeTreeDelete.paths(dumped)) {
        if (Files.isRegularFile(file)) {
          Path dest = all.resolve(dumped.relativize(file).toString());
          Files.createDirectories(dest.getParent());
          Files.copy(file, dest, StandardCopyOption.REPLACE_EXISTING);
        }
      }
    }
  }

  private static List<Path> execFiles(Path dir, String mode) throws IOException {
    List<Path> out = new ArrayList<Path>();
    if (!Files.isDirectory(dir)) {
      return out;
    }
    try (Stream<Path> execs = Files.list(dir)) {
      for (Path path : execs.filter(p -> p.toString().endsWith(".exec")).sorted().toList()) {
        boolean win = path.getFileName().toString().startsWith("window-");
        if (mode.equals("all") || mode.equals("window") == win) {
          out.add(path);
        }
      }
    }
    return out;
  }

  private void summarize(Path dir, String xmlName, String tsvName, List<Path> execs) throws IOException {
    Map<String, String> names = officialToNamed();
    Set<String> modUsed = loadModUsedClasses();
    Map<String, long[]> totals = new TreeMap<String, long[]>();
    long[] modTotals = new long[7];
    StringBuilder table = new StringBuilder(
        "category\tnamed\tofficial\tinstr_covered\tinstr_total"
            + "\tbranch_covered\tbranch_total\tmethods_covered\tmethods_total\n");
    String xml = ClientstepWorkspace.readUtf8(dir.resolve(xmlName));
    int at = 0;
    while ((at = xml.indexOf("<class name=\"", at)) >= 0) {
      int openEnd = xml.indexOf('>', at);
      if (openEnd < 0) {
        break;
      }
      if (xml.charAt(openEnd - 1) == '/') {
        at = openEnd + 1;
        continue;
      }
      int end = xml.indexOf("</class>", openEnd);
      if (end < 0) {
        break;
      }
      String body = xml.substring(at, end);
      String official = body.substring(13, body.indexOf('"', 13));
      String fullNamed = names.containsKey(official) ? names.get(official) : official;
      String simple = fullNamed.substring(fullNamed.lastIndexOf('/') + 1);
      long[] instr = counter(body, "INSTRUCTION");
      long[] branch = counter(body, "BRANCH");
      long[] method = counter(body, "METHOD");
      String category = ClientstepCategory.of(fullNamed);
      table.append(category).append('\t').append(simple).append('\t').append(official);
      for (long[] value : new long[][] {instr, branch, method}) {
        table.append('\t').append(value[1]).append('\t').append(value[0] + value[1]);
      }
      table.append('\n');
      long[] total = totals.get(category);
      if (total == null) {
        total = new long[7];
        totals.put(category, total);
      }
      accumulate(total, instr, branch, method);
      if (modUsed.contains(fullNamed)) {
        accumulate(modTotals, instr, branch, method);
      }
      at = end;
    }
    ClientstepWorkspace.writeUtf8(dir.resolve(tsvName), table.toString());
    printReport(dir, tsvName, execs, totals, modTotals);
  }

  private void printReport(Path dir, String tsvName, List<Path> execs,
      Map<String, long[]> totals, long[] modTotals) {
    List<String> merged = new ArrayList<String>();
    for (Path path : execs) {
      merged.add(ClientstepWorkspace.stem(path).replace(".exec", ""));
    }
    System.out.println("  coverage of the official " + w.game.id
        + " client JAR, merged over " + merged.size() + " runs ("
        + String.join(", ", merged) + "):");
    for (Map.Entry<String, long[]> entry : totals.entrySet()) {
      printLine(entry.getKey(), entry.getValue());
    }
    if (modTotals[6] > 0) {
      printLine("mod-used", modTotals);
    }
    System.out.println("  per-class table: " + w.root.relativize(dir.resolve(tsvName)));
  }

  private static void printLine(String label, long[] t) {
    System.out.printf("    %-10s %4d classes  instructions %6d/%6d (%4.1f%%)"
        + "  branches %5d/%5d (%4.1f%%)  methods %4d/%4d%n",
        label, Long.valueOf(t[6]), Long.valueOf(t[0]), Long.valueOf(t[1]),
        Double.valueOf(100.0 * t[0] / Math.max(1L, t[1])),
        Long.valueOf(t[2]), Long.valueOf(t[3]),
        Double.valueOf(100.0 * t[2] / Math.max(1L, t[3])),
        Long.valueOf(t[4]), Long.valueOf(t[5]));
  }

  private static void accumulate(long[] t, long[] instr, long[] branch, long[] method) {
    t[0] += instr[1];
    t[1] += instr[0] + instr[1];
    t[2] += branch[1];
    t[3] += branch[0] + branch[1];
    t[4] += method[1];
    t[5] += method[0] + method[1];
    t[6]++;
  }

  private Set<String> loadModUsedClasses() throws IOException {
    Set<String> set = new HashSet<String>();
    String file = w.game.is125() ? "mod-surface-1.2.5.tsv" : "mod-surface-b1.7.3.tsv";
    Path census = w.root.resolve("census/mod-surface/" + file);
    if (!Files.isRegularFile(census)) {
      return set;
    }
    for (String line : Files.readAllLines(census)) {
      String[] parts = line.split("\t", -1);
      if (parts.length >= 2 && "class".equals(parts[1])) {
        set.add(parts[0]);
      }
    }
    return set;
  }

  /** [missed, covered] of the class-level counter (the last one of that type inside the class). */
  private static long[] counter(String body, String type) {
    int at = body.lastIndexOf("<counter type=\"" + type + "\"");
    if (at < 0) {
      return new long[2];
    }
    String tag = body.substring(at, body.indexOf("/>", at));
    return new long[] {attribute(tag, "missed"), attribute(tag, "covered")};
  }

  private static long attribute(String tag, String name) {
    int at = tag.indexOf(name + "=\"") + name.length() + 2;
    return Long.parseLong(tag.substring(at, tag.indexOf('"', at)));
  }

  private Map<String, String> officialToNamed() throws IOException {
    Map<String, String> names = new TreeMap<String, String>();
    for (String line : Files.readAllLines(w.workspace.resolve("conf/mappings.tiny"))) {
      if (line.startsWith("c\t")) {
        String[] column = line.split("\t", -1);
        if (column.length > 2 && !column[2].isEmpty()) {
          names.put(column[2], column[1]);
        }
      }
    }
    return names;
  }
}
