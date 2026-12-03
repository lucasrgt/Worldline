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
 * census classes from {@code tools/harness/subsystems/mod-surface-1.2.5.tsv}.
 */
final class ClientstepCoverage {
  private final ClientstepWorkspace w;

  ClientstepCoverage(ClientstepWorkspace workspace) {
    w = workspace;
  }

  void report() throws Exception {
    Path dir = w.out.resolve("coverage");
    Path all = dir.resolve("analysed");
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
    Path dumped = dir.resolve("classes");
    if (Files.isDirectory(dumped)) {
      for (Path file : SafeTreeDelete.paths(dumped)) {
        if (Files.isRegularFile(file)) {
          Files.copy(file, all.resolve(dumped.relativize(file).toString()),
              StandardCopyOption.REPLACE_EXISTING);
        }
      }
    }
    List<String> command = new ArrayList<String>(Arrays.asList(
        ClientstepWorkspace.java("java"), "-Xmx1g", "-jar",
        w.jacoco("cli").toString(), "report"));
    try (Stream<Path> execs = Files.list(dir)) {
      execs.filter(path -> path.toString().endsWith(".exec")).sorted()
          .forEach(path -> command.add(path.toString()));
    }
    command.addAll(Arrays.asList("--classfiles", all.toString(),
        "--xml", dir.resolve("report.xml").toString(),
        "--html", dir.resolve("html").toString(),
        "--name", w.game.id + " client lockstep"));
    w.run(command, 600);
    summarize(dir);
  }

  private void summarize(Path dir) throws IOException {
    Map<String, String> names = officialToNamed();
    Set<String> modUsed = loadModUsedClasses();
    Map<String, long[]> totals = new TreeMap<String, long[]>();
    long[] modTotals = new long[7];
    StringBuilder table = new StringBuilder(
        "category\tnamed\tofficial\tinstr_covered\tinstr_total"
            + "\tbranch_covered\tbranch_total\tmethods_covered\tmethods_total\n");
    String xml = ClientstepWorkspace.readUtf8(dir.resolve("report.xml"));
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
    ClientstepWorkspace.writeUtf8(dir.resolve("classes.tsv"), table.toString());
    printReport(dir, totals, modTotals);
  }

  private void printReport(Path dir, Map<String, long[]> totals, long[] modTotals)
      throws IOException {
    List<String> merged = new ArrayList<String>();
    try (Stream<Path> execs = Files.list(dir)) {
      execs.filter(path -> path.toString().endsWith(".exec")).sorted()
          .forEach(path -> merged.add(ClientstepWorkspace.stem(path).replace(".exec", "")));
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
    System.out.println("  per-class table: " + w.root.relativize(dir.resolve("classes.tsv")));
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
    Path census = w.root.resolve("tools/harness/subsystems/" + file);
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
