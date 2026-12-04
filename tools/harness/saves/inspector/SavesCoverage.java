import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Runs JaCoCo 0.8.12 coverage on the mapped saves twin across all scenarios for a game version,
 * reporting line, branch, and instruction coverage across all saves/Anvil/NBT classes.
 */
final class SavesCoverage {
  private static final String VERSION = "0.8.12";
  private static final List<String> MC125_CLASSES = Collections.unmodifiableList(Arrays.asList(
      "AnvilChunkLoader", "AnvilChunkLoaderPending", "AnvilConverterData",
      "AnvilSaveConverter", "AnvilSaveConverterFileFilter", "AnvilSaveHandler",
      "ChunkLoader", "CompressedStreamTools", "NibbleArrayReader",
      "RegionFile", "RegionFileCache", "RegionFileChunkBuffer",
      "SaveFormatOld", "SaveHandler", "ThreadedFileIOBase", "WorldInfo",
      "MapCoord", "MapData", "MapInfo", "MapStorage", "WorldSavedData",
      "NBTBase", "NBTTagByte", "NBTTagByteArray", "NBTTagCompound", "NBTTagDouble",
      "NBTTagEnd", "NBTTagFloat", "NBTTagInt", "NBTTagIntArray", "NBTTagList",
      "NBTTagLong", "NBTTagShort", "NBTTagString"));
  private static final List<String> B173_CLASSES = Collections.unmodifiableList(Arrays.asList(
      "ChunkFile", "ChunkFilePattern", "ChunkFolderPattern", "ChunkLoader",
      "CompressedStreamTools", "McRegionChunkLoader", "MinecraftException", "PlayerNBTManager",
      "RegionFile", "RegionFileCache", "RegionFileChunkBuffer", "SaveConverterMcRegion",
      "SaveFormatOld", "SaveOldDir", "WorldInfo",
      "MapCoord", "MapData", "MapDataBase", "MapInfo", "MapStorage",
      "NBTBase", "NBTTagByte", "NBTTagByteArray", "NBTTagCompound", "NBTTagDouble",
      "NBTTagEnd", "NBTTagFloat", "NBTTagInt", "NBTTagList", "NBTTagLong",
      "NBTTagShort", "NBTTagString"));

  private SavesCoverage() {
  }

  static void runAll(Path root, Path out, Path officialJar, SavesGameVersion game,
      SavesRunner runner) throws Exception {
    Path agent = jar(root, "org.jacoco.agent-" + VERSION + "-runtime.jar");
    Path cli = jar(root, "org.jacoco.cli-" + VERSION + "-nodeps.jar");
    List<String> classes = game.is125() ? MC125_CLASSES : B173_CLASSES;
    String twinMode = System.getenv("WORLDLINE_SAVES_COVERAGE_TWIN");
    if ("official".equals(twinMode)) {
      SavesOfficialCoverage.run(root, out, officialJar, game, runner, classes, agent, cli);
      return;
    }
    Path covDir = out.resolve("coverage");
    SavesEvidence.deleteTree(covDir);
    Path execDir = covDir.resolve("exec");
    Path dumpDir = covDir.resolve("dumped");
    Files.createDirectories(execDir);
    Files.createDirectories(dumpDir);

    List<Path> execFiles = new ArrayList<Path>();
    System.out.println("saves coverage [" + game.id + "]: executing " + game.cases.size()
        + " mapped-twin runs with JaCoCo " + VERSION + " (1-by-1 for seedFrom ordering, -Xmx1g)");
    for (SavesGameVersion.CaseSpec spec : game.cases) {
      Path runDir = covDir.resolve("runs").resolve(spec.name());
      SavesEvidence.deleteTree(runDir);
      Files.createDirectories(runDir);
      if (spec.seedFrom() != null) {
        Path srcWorld = covDir.resolve("runs").resolve(spec.seedFrom()).resolve("world");
        SavesEvidence.copyTree(srcWorld, runDir.resolve("world"));
      }
      Path execFile = execDir.resolve(spec.name() + ".exec");
      Path runDump = covDir.resolve("dump-" + spec.name());
      Path log = covDir.resolve("logs").resolve(spec.name() + ".log");
      Files.createDirectories(log.getParent());
      List<String> jvmArgs = Arrays.asList(
          "-javaagent:" + agent + "=destfile=" + execFile
              + ",inclnolocationclasses=true,excludes=Saves*:MappedSaves*:OfficialSaves*",
          "-Dsaves.dump=" + runDump);
      Process p = runner.launch("mapped", spec.name(), runDir, log, jvmArgs);
      SavesRunner.awaitAll(Collections.singletonList(p), Collections.singletonList(log));
      execFiles.add(execFile);
      SavesEvidence.copyMissingTree(runDump, dumpDir);
      SavesEvidence.deleteTree(runDump);
    }

    Path merged = covDir.resolve("merged.exec");
    mergeExec(root, cli, execFiles, merged);
    Path staged = stageClasses(root, game, classes, dumpDir, covDir.resolve("saves-classes"));
    Path xml = covDir.resolve("saves.xml");
    Path html = covDir.resolve("html");
    runCli(root, Arrays.asList(javaTool("java"), "-Xmx1g", "-jar", cli.toString(),
        "report", merged.toString(), "--classfiles", staged.toString(),
        "--sourcefiles", game.mappedSrc(root).toString(),
        "--xml", xml.toString(), "--html", html.toString()));
    summarizeXml(root, game, classes, null, covDir, xml, "Mapped-Twin");
    if ("both".equals(twinMode)) {
      SavesOfficialCoverage.run(root, out, officialJar, game, runner, classes, agent, cli);
    }
  }

  static void mergeExec(Path root, Path cli, List<Path> execFiles, Path merged)
      throws Exception {
    List<String> cmd = new ArrayList<String>(Arrays.asList(
        javaTool("java"), "-Xmx1g", "-jar", cli.toString(), "merge"));
    for (Path f : execFiles) {
      cmd.add(f.toString());
    }
    cmd.add("--destfile");
    cmd.add(merged.toString());
    runCli(root, cmd);
  }

  private static Path stageClasses(Path root, SavesGameVersion game, List<String> names,
      Path dumped, Path target) throws IOException {
    Path mappedBin = game.mappedBin(root);
    Files.createDirectories(target.resolve("net/minecraft/src"));
    for (String name : names) {
      String rel = "net/minecraft/src/" + name + ".class";
      Path from = Files.isRegularFile(dumped.resolve(rel))
          ? dumped.resolve(rel) : mappedBin.resolve(rel);
      if (!Files.isRegularFile(from)) {
        throw new IllegalStateException("missing saves class: " + rel);
      }
      Files.copy(from, target.resolve(rel), StandardCopyOption.REPLACE_EXISTING);
    }
    return target;
  }

  static void summarizeXml(Path root, SavesGameVersion game, List<String> names,
      Map<String, String> obfToNamed, Path covDir, Path xml, String label) throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    Element doc = factory.newDocumentBuilder().parse(xml.toFile()).getDocumentElement();
    Map<String, int[]> lines = new LinkedHashMap<String, int[]>();
    Map<String, int[]> branches = new LinkedHashMap<String, int[]>();
    Map<String, int[]> insns = new LinkedHashMap<String, int[]>();
    NodeList nodes = doc.getElementsByTagName("class");
    for (int i = 0; i < nodes.getLength(); i++) {
      Element el = (Element) nodes.item(i);
      String full = el.getAttribute("name");
      String simple = obfToNamed != null ? obfToNamed.get(full)
          : full.substring(full.lastIndexOf('/') + 1);
      if (simple == null) {
        continue;
      }
      lines.put(simple, counter(el, "LINE"));
      branches.put(simple, counter(el, "BRANCH"));
      insns.put(simple, counter(el, "INSTRUCTION"));
    }
    StringBuilder tsv = new StringBuilder("class\tlines_covered\tlines_total\tline_pct"
        + "\tbranches_covered\tbranches_total\tbranch_pct"
        + "\tinstructions_covered\tinstructions_total\tinstruction_pct\n");
    int lc = 0, lt = 0, bc = 0, bt = 0, ic = 0, it = 0;
    int[] zero = {0, 0};
    System.out.println("\n=== JaCoCo 0.8.12 " + label + " Saves Coverage (" + game.id + ") ===");
    System.out.printf("%-30s %17s %18s %19s%n", "Class", "Lines", "Branches", "Instructions");
    for (String name : names) {
      int[] l = lines.containsKey(name) ? lines.get(name) : zero;
      int[] b = branches.containsKey(name) ? branches.get(name) : zero;
      int[] ins = insns.containsKey(name) ? insns.get(name) : zero;
      int lTot = l[0] + l[1], bTot = b[0] + b[1], iTot = ins[0] + ins[1];
      lc += l[1]; lt += lTot; bc += b[1]; bt += bTot; ic += ins[1]; it += iTot;
      System.out.printf("%-30s %4d/%-4d (%5.1f%%)  %4d/%-4d (%5s)  %5d/%-5d (%5.1f%%)%n",
          name, l[1], lTot, pct(l[1], lTot), b[1], bTot,
          bTot == 0 ? "  n/a" : String.format("%5.1f%%", Double.valueOf(pct(b[1], bTot))),
          ins[1], iTot, pct(ins[1], iTot));
      tsv.append(name).append('\t').append(l[1]).append('\t').append(lTot).append('\t')
          .append(String.format("%.2f", Double.valueOf(pct(l[1], lTot)))).append('\t')
          .append(b[1]).append('\t').append(bTot).append('\t')
          .append(bTot == 0 ? "n/a" : String.format("%.2f", Double.valueOf(pct(b[1], bTot))))
          .append('\t').append(ins[1]).append('\t').append(iTot).append('\t')
          .append(String.format("%.2f", Double.valueOf(pct(ins[1], iTot)))).append('\n');
    }
    System.out.printf("%-30s %4d/%-4d (%5.1f%%)  %4d/%-4d (%5.1f%%)  %5d/%-5d (%5.1f%%)%n",
        "TOTAL (" + names.size() + " classes)", lc, lt, pct(lc, lt), bc, bt, pct(bc, bt),
        ic, it, pct(ic, it));
    Path tsvPath = covDir.resolve("saves-coverage.tsv");
    SavesEvidence.writeUtf8(tsvPath, tsv.toString());
    System.out.println("  report: " + root.relativize(tsvPath));
  }

  private static int[] counter(Element el, String type) {
    NodeList children = el.getChildNodes();
    for (int i = 0; i < children.getLength(); i++) {
      Node n = children.item(i);
      if (n instanceof Element) {
        Element c = (Element) n;
        if ("counter".equals(c.getTagName()) && type.equals(c.getAttribute("type"))) {
          return new int[] {Integer.parseInt(c.getAttribute("missed")),
              Integer.parseInt(c.getAttribute("covered"))};
        }
      }
    }
    return new int[] {0, 0};
  }

  private static double pct(int cov, int tot) {
    return tot == 0 ? 100.0 : cov * 100.0 / tot;
  }

  static void runCli(Path root, List<String> cmd) throws Exception {
    ProcessBuilder pb = new ProcessBuilder(cmd).directory(root.toFile()).inheritIO();
    pb.environment().remove("DISPLAY");
    pb.environment().remove("WAYLAND_DISPLAY");
    pb.environment().remove("XAUTHORITY");
    Process p = pb.start();
    if (!p.waitFor(300, TimeUnit.SECONDS)) {
      p.destroyForcibly();
      throw new IllegalStateException("jacococli timed out");
    }
    if (p.exitValue() != 0) {
      throw new IllegalStateException("jacococli exited " + p.exitValue());
    }
  }

  private static Path jar(Path root, String name) {
    Path p = root.resolve("local/jacoco").resolve(name);
    if (!Files.isRegularFile(p)) {
      throw new IllegalStateException("coverage needs " + root.relativize(p));
    }
    return p;
  }

  static String javaTool(String name) {
    return Paths.get(System.getProperty("java.home"), "bin", name).toString();
  }
}
