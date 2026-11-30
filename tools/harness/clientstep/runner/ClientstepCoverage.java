import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * JaCoCo report over the official client JAR. Classes are analysed exactly as the launcher
 * defined them (dumped after rewriting), plus every JAR class that never loaded, so totals cover
 * the whole JAR. The per-class table names each class by its RetroMCP name and its category
 * (logic or one of the excluded families listed in docs/CLIENT_LOCKSTEP.md).
 */
final class ClientstepCoverage {
  private final ClientstepWorkspace w;

  ClientstepCoverage(ClientstepWorkspace workspace) {
    w = workspace;
  }

  void report() throws Exception {
    Path dir = w.out.resolve("coverage"), all = dir.resolve("analysed");
    if (Files.exists(all))
      w.delete(all);
    Files.createDirectories(all);
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(w.workspace.resolve("jars/minecraft.jar")))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry())
        if (entry.getName().endsWith(".class") && !entry.getName().startsWith("META-INF/")) {
          Path target = all.resolve(entry.getName());
          Files.createDirectories(target.getParent());
          Files.write(target, zip.readAllBytes());
        }
    }
    for (Path file : SafeTreeDelete.paths(dir.resolve("classes")))
      if (Files.isRegularFile(file))
        Files.copy(file, all.resolve(dir.resolve("classes").relativize(file).toString()),
            StandardCopyOption.REPLACE_EXISTING);
    List<String> command = new ArrayList<>(List.of(ClientstepWorkspace.java("java"), "-Xmx1g", "-jar",
        w.jacoco("cli").toString(), "report"));
    try (Stream<Path> execs = Files.list(dir)) {
      execs.filter(path -> path.toString().endsWith(".exec")).sorted().forEach(path -> command.add(path.toString()));
    }
    command.addAll(List.of("--classfiles", all.toString(), "--xml", dir.resolve("report.xml").toString(),
        "--html", dir.resolve("html").toString(), "--name", "b1.7.3 client lockstep"));
    w.run(command, 600);
    Map<String, String> names = officialToNamed();
    Map<String, long[]> totals = new TreeMap<>();
    StringBuilder table = new StringBuilder("category\tnamed\tofficial\tinstr_covered\tinstr_total"
        + "\tbranch_covered\tbranch_total\tmethods_covered\tmethods_total\n");
    String xml = Files.readString(dir.resolve("report.xml"), StandardCharsets.UTF_8);
    int at = 0;
    while ((at = xml.indexOf("<class name=\"", at)) >= 0) {
      int end = xml.indexOf("</class>", at);
      String body = xml.substring(at, end);
      String official = body.substring(13, body.indexOf('"', 13));
      String named = names.getOrDefault(official, official);
      long[] instr = counter(body, "INSTRUCTION"), branch = counter(body, "BRANCH"), method = counter(body, "METHOD");
      String category = ClientstepCategory.of(named);
      table.append(category).append('\t').append(named).append('\t').append(official);
      for (long[] value : new long[][] {instr, branch, method})
        table.append('\t').append(value[1]).append('\t').append(value[0] + value[1]);
      table.append('\n');
      long[] total = totals.computeIfAbsent(category, key -> new long[7]);
      total[0] += instr[1];
      total[1] += instr[0] + instr[1];
      total[2] += branch[1];
      total[3] += branch[0] + branch[1];
      total[4] += method[1];
      total[5] += method[0] + method[1];
      total[6]++;
      at = end;
    }
    Files.writeString(dir.resolve("classes.tsv"), table.toString(), StandardCharsets.UTF_8);
    List<String> merged = new ArrayList<>();
    try (Stream<Path> execs = Files.list(dir)) {
      execs.filter(path -> path.toString().endsWith(".exec")).sorted()
          .forEach(path -> merged.add(ClientstepWorkspace.stem(path).replace(".exec", "")));
    }
    System.out.println("  coverage of the official client JAR, merged over " + merged.size() + " runs ("
        + String.join(", ", merged) + "):");
    for (Map.Entry<String, long[]> entry : totals.entrySet()) {
      long[] t = entry.getValue();
      System.out.printf("    %-10s %4d classes  instructions %6d/%6d (%4.1f%%)  branches %5d/%5d (%4.1f%%)"
          + "  methods %4d/%4d%n", entry.getKey(), t[6], t[0], t[1], 100.0 * t[0] / Math.max(1, t[1]), t[2], t[3],
          100.0 * t[2] / Math.max(1, t[3]), t[4], t[5]);
    }
    System.out.println("  per-class table: " + w.root.relativize(dir.resolve("classes.tsv")));
  }

  /** [missed, covered] of the class-level counter (the last one of that type inside the class). */
  private static long[] counter(String body, String type) {
    int at = body.lastIndexOf("<counter type=\"" + type + "\"");
    if (at < 0)
      return new long[2];
    String tag = body.substring(at, body.indexOf("/>", at));
    return new long[] {attribute(tag, "missed"), attribute(tag, "covered")};
  }

  private static long attribute(String tag, String name) {
    int at = tag.indexOf(name + "=\"") + name.length() + 2;
    return Long.parseLong(tag.substring(at, tag.indexOf('"', at)));
  }

  private Map<String, String> officialToNamed() throws IOException {
    Map<String, String> names = new TreeMap<>();
    for (String line : Files.readAllLines(w.workspace.resolve("conf/mappings.tiny")))
      if (line.startsWith("c\t")) {
        String[] column = line.split("\t", -1);
        if (!column[2].isEmpty())
          names.put(column[2], column[1].substring(column[1].lastIndexOf('/') + 1));
      }
    return names;
  }
}
