import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Runs Protocol 29 scenarios once each with the JaCoCo 0.8.12 runtime agent attached to the
 * untouched official 1.2.5 server JAR (plus optional Forge/probe archives), generates CSV/XML
 * reports, and summarizes protocol-class coverage mapped via local RetroMCP 1.2.5 tiny mappings.
 */
final class Protocol29Coverage {
  private static final String VERSION = "0.8.12";
  private static volatile String activeAgentArg;

  private Protocol29Coverage() {
  }

  static String agentArg() {
    return activeAgentArg;
  }

  static void run(Path root, Path workDir, Path serverJar, List<Protocol29Scenario.Spec> specs)
      throws Exception {
    run(root, workDir, serverJar, Collections.<Path>emptyList(), specs);
  }

  static void run(Path root, Path workDir, Path serverJar, List<Path> extraClassFiles,
      List<Protocol29Scenario.Spec> specs) throws Exception {
    Path agent = jacocoJar(root, "org.jacoco.agent-" + VERSION + "-runtime.jar");
    Path cli = jacocoJar(root, "org.jacoco.cli-" + VERSION + "-nodeps.jar");
    Path covDir = workDir.resolve("coverage");
    Protocol29Digest.deleteTree(covDir);
    Files.createDirectories(covDir);
    Path exec = covDir.resolve("protocol29.exec");
    Path csv = covDir.resolve("report.csv");
    Path xml = covDir.resolve("report.xml");

    System.out.println("Protocol 29 coverage (" + specs.size()
        + " scenarios, 1 official run each, JaCoCo " + VERSION + ")");
    activeAgentArg = "-javaagent:" + agent.toAbsolutePath() + "=destfile="
        + exec.toAbsolutePath() + ",append=true";
    try {
      for (Protocol29Scenario.Spec spec : specs) {
        long t0 = System.currentTimeMillis();
        spec.runner.run(workDir, serverJar);
        long ms = System.currentTimeMillis() - t0;
        System.out.println("  [COV] " + spec.id + " (" + spec.pillar + ", " + ms + "ms)");
      }
    } finally {
      activeAgentArg = null;
    }

    Path classTarget = extraClassFiles.isEmpty()
        ? serverJar : stageOverlayClassFiles(covDir, serverJar, extraClassFiles);
    try {
      runCliReport(root, cli, exec, classTarget, csv, xml);
    } finally {
      if (!classTarget.equals(serverJar)) {
        Protocol29Digest.deleteTree(classTarget);
      }
    }
    Map<String, String> obfToNamed = loadServerMappings(
        root.resolve("local/workspaces/1.2.5/conf/mappings.tiny"));
    summarize(csv, covDir.resolve("protocol-summary.tsv"), obfToNamed);
  }

  private static Path stageOverlayClassFiles(Path covDir, Path serverJar, List<Path> extras)
      throws IOException {
    Path dir = Files.createDirectories(covDir.resolve("classfiles"));
    unpackClasses(serverJar, dir);
    for (Path extra : extras) {
      if (extra != null) {
        unpackClasses(extra, dir);
      }
    }
    return dir;
  }

  private static void unpackClasses(Path archive, Path dir) throws IOException {
    try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(archive))) {
      for (ZipEntry entry; (entry = zis.getNextEntry()) != null;) {
        String name = entry.getName();
        if (entry.isDirectory() || !name.endsWith(".class")) {
          continue;
        }
        Path dest = dir.resolve(name).normalize();
        if (!dest.startsWith(dir)) {
          throw new IOException("unsafe archive entry: " + name);
        }
        Files.createDirectories(dest.getParent());
        Files.copy(zis, dest, StandardCopyOption.REPLACE_EXISTING);
      }
    }
  }

  private static void runCliReport(Path root, Path cli, Path exec, Path classTarget, Path csv,
      Path xml) throws Exception {
    String javaExe = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
    List<String> cmd = Arrays.asList(javaExe, "-Xmx1g", "-jar", cli.toString(), "report",
        exec.toString(), "--classfiles", classTarget.toString(),
        "--csv", csv.toString(), "--xml", xml.toString());
    ProcessBuilder pb = new ProcessBuilder(cmd).directory(root.toFile()).inheritIO();
    pb.environment().remove("DISPLAY");
    pb.environment().remove("WAYLAND_DISPLAY");
    pb.environment().remove("XAUTHORITY");
    Process p = pb.start();
    if (!p.waitFor(180, TimeUnit.SECONDS) || p.exitValue() != 0) {
      p.destroyForcibly();
      throw new IllegalStateException("jacococli report failed");
    }
  }

  private static void summarize(Path csv, Path outTsv, Map<String, String> obfToNamed)
      throws IOException {
    Map<String, Row> rows = new TreeMap<String, Row>();
    int allInstCov = 0, allInstTot = 0, allBrCov = 0, allBrTot = 0;
    int allLineCov = 0, allLineTot = 0, allMethCov = 0, allMethTot = 0;
    try (BufferedReader br = Files.newBufferedReader(csv, StandardCharsets.UTF_8)) {
      String line = br.readLine(); // header
      while ((line = br.readLine()) != null) {
        String[] c = line.split(",", -1);
        if (c.length < 13) {
          continue;
        }
        String pkg = c[1];
        String cls = c[2];
        String obf = (pkg.isEmpty() || "default".equals(pkg))
            ? cls : pkg.replace('.', '/') + "/" + cls;
        String named = obfToNamed.containsKey(obf) ? obfToNamed.get(obf) : obf;
        int im = Integer.parseInt(c[3]), ic = Integer.parseInt(c[4]);
        int bm = Integer.parseInt(c[5]), bc = Integer.parseInt(c[6]);
        int lm = Integer.parseInt(c[7]), lc = Integer.parseInt(c[8]);
        int mm = Integer.parseInt(c[11]), mc = Integer.parseInt(c[12]);
        allInstCov += ic;
        allInstTot += ic + im;
        allBrCov += bc;
        allBrTot += bc + bm;
        allLineCov += lc;
        allLineTot += lc + lm;
        allMethCov += mc;
        allMethTot += mc + mm;
        if (isProtocolClass(named)) {
          rows.put(named, new Row(obf, named, ic, ic + im, bc, bc + bm, lc, lc + lm, mc, mc + mm));
        }
      }
    }
    int pIc = 0, pIt = 0, pBc = 0, pBt = 0, pLc = 0, pLt = 0, pMc = 0, pMt = 0;
    int pktClasses = 0, pktCovered = 0;
    StringBuilder tsv = new StringBuilder();
    tsv.append("named\tobf\tinst_cov\tinst_tot\tbr_cov\tbr_tot\tline_cov\tline_tot\tmeth_cov\tmeth_tot\n");
    for (Row r : rows.values()) {
      pIc += r.ic;
      pIt += r.it;
      pBc += r.bc;
      pBt += r.bt;
      pLc += r.lc;
      pLt += r.lt;
      pMc += r.mc;
      pMt += r.mt;
      String simple = r.named.substring(r.named.lastIndexOf('/') + 1);
      if (simple.startsWith("Packet") && !simple.equals("Packet") && !simple.equals("PacketCount")) {
        pktClasses++;
        if (r.mc > 0) {
          pktCovered++;
        }
      }
      tsv.append(r.named).append('\t').append(r.obf).append('\t')
          .append(r.ic).append('\t').append(r.it).append('\t')
          .append(r.bc).append('\t').append(r.bt).append('\t')
          .append(r.lc).append('\t').append(r.lt).append('\t')
          .append(r.mc).append('\t').append(r.mt).append('\n');
    }
    Files.write(outTsv, tsv.toString().getBytes(StandardCharsets.UTF_8));
    System.out.println(String.format(Locale.ROOT,
        "Protocol classes (%d): inst=%d/%d (%.1f%%) br=%d/%d (%.1f%%) line=%d/%d (%.1f%%) "
            + "meth=%d/%d (%.1f%%) packetClasses=%d/%d",
        Integer.valueOf(rows.size()),
        Integer.valueOf(pIc), Integer.valueOf(pIt), pct(pIc, pIt),
        Integer.valueOf(pBc), Integer.valueOf(pBt), pct(pBc, pBt),
        Integer.valueOf(pLc), Integer.valueOf(pLt), pct(pLc, pLt),
        Integer.valueOf(pMc), Integer.valueOf(pMt), pct(pMc, pMt),
        Integer.valueOf(pktCovered), Integer.valueOf(pktClasses)));
    System.out.println(String.format(Locale.ROOT,
        "Full server JAR: inst=%d/%d (%.1f%%) br=%d/%d (%.1f%%) line=%d/%d (%.1f%%) "
            + "meth=%d/%d (%.1f%%)",
        Integer.valueOf(allInstCov), Integer.valueOf(allInstTot), pct(allInstCov, allInstTot),
        Integer.valueOf(allBrCov), Integer.valueOf(allBrTot), pct(allBrCov, allBrTot),
        Integer.valueOf(allLineCov), Integer.valueOf(allLineTot), pct(allLineCov, allLineTot),
        Integer.valueOf(allMethCov), Integer.valueOf(allMethTot), pct(allMethCov, allMethTot)));
    System.out.println("Coverage summary written to " + outTsv);
  }

  private static boolean isProtocolClass(String named) {
    String s = named.substring(named.lastIndexOf('/') + 1);
    return s.startsWith("Packet") || s.equals("NetHandler") || s.equals("NetLoginHandler")
        || s.equals("NetServerHandler") || s.startsWith("Network") || s.startsWith("EntityTracker")
        || s.equals("ServerConfigurationManager") || s.equals("PlayerManager")
        || s.equals("PlayerInstance") || s.equals("DataWatcher")
        || s.equals("CompressedStreamTools")
        || s.startsWith("ForgeHooks") || s.equals("MessageManager")
        || s.equals("FMLServerHandler") || s.equals("FMLCommonHandler")
        || s.startsWith("mod_Worldline") || s.startsWith("WorldlineProbeForge");
  }

  private static Map<String, String> loadServerMappings(Path tiny) throws IOException {
    Map<String, String> map = new LinkedHashMap<String, String>();
    if (!Files.isRegularFile(tiny)) {
      return map;
    }
    try (BufferedReader br = Files.newBufferedReader(tiny, StandardCharsets.UTF_8)) {
      String line;
      while ((line = br.readLine()) != null) {
        if (!line.startsWith("c\t")) {
          continue;
        }
        String[] parts = line.split("\t", -1);
        if (parts.length >= 4 && !parts[3].isEmpty()) {
          map.put(parts[3], parts[1]);
        }
      }
    }
    return map;
  }

  private static Path jacocoJar(Path root, String name) {
    Path jar = root.resolve("local/jacoco").resolve(name);
    if (!Files.isRegularFile(jar)) {
      throw new IllegalStateException("missing JaCoCo JAR: " + jar);
    }
    return jar;
  }

  private static double pct(int cov, int tot) {
    return tot == 0 ? 0.0 : (100.0 * cov) / tot;
  }

  private static final class Row {
    final String obf, named;
    final int ic, it, bc, bt, lc, lt, mc, mt;

    Row(String obf, String named, int ic, int it, int bc, int bt, int lc, int lt, int mc, int mt) {
      this.obf = obf;
      this.named = named;
      this.ic = ic;
      this.it = it;
      this.bc = bc;
      this.bt = bt;
      this.lc = lc;
      this.lt = lt;
      this.mc = mc;
      this.mt = mt;
    }
  }
}
