import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/** Parses JaCoCo 0.8.12 XML reports across Beta 1.7.3 and Minecraft 1.2.5 worldgen classes. */
final class TerrainCoverageReport {
  static final List<String> WORLDGEN_CLASSES = Collections.unmodifiableList(Arrays.asList(
      "ChunkProviderGenerate", "ChunkProviderHell", "ChunkProviderSky",
      "WorldGenerator", "WorldGenBigTree", "WorldGenCactus", "WorldGenClay",
      "WorldGenDeadBush", "WorldGenDungeons", "WorldGenFire", "WorldGenFlowers",
      "WorldGenForest", "WorldGenGlowStone1", "WorldGenGlowStone2", "WorldGenHellLava",
      "WorldGenLakes", "WorldGenLiquids", "WorldGenMinable", "WorldGenPumpkin",
      "WorldGenReed", "WorldGenTaiga1", "WorldGenTaiga2", "WorldGenTallGrass", "WorldGenTrees",
      "MapGenBase", "MapGenCaves", "MapGenCavesHell",
      "NoiseGenerator", "NoiseGenerator2", "NoiseGeneratorOctaves",
      "NoiseGeneratorOctaves2", "NoiseGeneratorPerlin",
      "WorldChunkManager", "WorldChunkManagerHell",
      "BiomeGenBase", "BiomeGenDesert", "BiomeGenForest", "BiomeGenHell",
      "BiomeGenRainforest", "BiomeGenSky", "BiomeGenSwamp", "BiomeGenTaiga"));

  private TerrainCoverageReport() {
  }

  static void summarize(Path root, TerrainGameVersion game, Path covDir, Path xml)
      throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    Element doc = factory.newDocumentBuilder().parse(xml.toFile()).getDocumentElement();
    Map<String, int[]> lines = new LinkedHashMap<String, int[]>();
    Map<String, int[]> branches = new LinkedHashMap<String, int[]>();
    Map<String, int[]> insns = new LinkedHashMap<String, int[]>();
    NodeList classNodes = doc.getElementsByTagName("class");
    for (int i = 0; i < classNodes.getLength(); i++) {
      Element el = (Element) classNodes.item(i);
      String full = el.getAttribute("name");
      String simple = full.substring(full.lastIndexOf('/') + 1);
      lines.put(simple, counter(el, "LINE"));
      branches.put(simple, counter(el, "BRANCH"));
      insns.put(simple, counter(el, "INSTRUCTION"));
    }
    List<String> targetClasses = game.is125()
        ? TerrainCoverage125Classes.CLASSES : WORLDGEN_CLASSES;
    StringBuilder tsv = new StringBuilder("class\tlines_covered\tlines_total\tline_pct"
        + "\tbranches_covered\tbranches_total\tbranch_pct"
        + "\tinstructions_covered\tinstructions_total\tinstruction_pct\n");
    int lcAll = 0, ltAll = 0, bcAll = 0, btAll = 0, icAll = 0, itAll = 0;
    int lcVan = 0, ltVan = 0, bcVan = 0, btVan = 0, icVan = 0, itVan = 0;
    System.out.println("\n=== JaCoCo 0.8.12 Mapped-Twin Worldgen Coverage (" + game.id + ") ===");
    System.out.printf("%-34s %17s %18s %19s%n", "Class", "Lines", "Branches", "Instructions");
    int[] zero = {0, 0};
    for (String name : targetClasses) {
      int[] l = lines.containsKey(name) ? lines.get(name) : zero;
      int[] b = branches.containsKey(name) ? branches.get(name) : zero;
      int[] ins = insns.containsKey(name) ? insns.get(name) : zero;
      int lt = l[0] + l[1], bt = b[0] + b[1], it = ins[0] + ins[1];
      lcAll += l[1]; ltAll += lt; bcAll += b[1]; btAll += bt; icAll += ins[1]; itAll += it;
      if (!"ChunkProviderSky".equals(name)) {
        lcVan += l[1]; ltVan += lt; bcVan += b[1]; btVan += bt; icVan += ins[1]; itVan += it;
      }
      System.out.printf("%-34s %4d/%-4d (%5.1f%%)  %4d/%-4d (%5s)  %5d/%-5d (%5.1f%%)%n",
          name, l[1], lt, pct(l[1], lt), b[1], bt, bt == 0 ? "  n/a" : fmtPct(b[1], bt),
          ins[1], it, pct(ins[1], it));
      tsv.append(name).append('\t').append(l[1]).append('\t').append(lt).append('\t')
          .append(String.format("%.2f", Double.valueOf(pct(l[1], lt)))).append('\t')
          .append(b[1]).append('\t').append(bt).append('\t')
          .append(bt == 0 ? "n/a" : String.format("%.2f", Double.valueOf(pct(b[1], bt))))
          .append('\t').append(ins[1]).append('\t').append(it).append('\t')
          .append(String.format("%.2f", Double.valueOf(pct(ins[1], it)))).append('\n');
    }
    if (!game.is125()) {
      System.out.printf("%-34s %4d/%-4d (%5.1f%%)  %4d/%-4d (%5.1f%%)  %5d/%-5d (%5.1f%%)%n",
          "TOTAL (vanilla 41)", lcVan, ltVan, pct(lcVan, ltVan), bcVan, btVan, pct(bcVan, btVan),
          icVan, itVan, pct(icVan, itVan));
    }
    System.out.printf("%-34s %4d/%-4d (%5.1f%%)  %4d/%-4d (%5.1f%%)  %5d/%-5d (%5.1f%%)%n",
        "TOTAL (" + targetClasses.size() + " classes)", lcAll, ltAll, pct(lcAll, ltAll),
        bcAll, btAll, pct(bcAll, btAll), icAll, itAll, pct(icAll, itAll));
    Path tsvPath = covDir.resolve("worldgen-coverage.tsv");
    Files.write(tsvPath, tsv.toString().getBytes(StandardCharsets.UTF_8));
    Path missedPath = writeMissedLines(covDir, doc);
    System.out.println("  reports: " + root.relativize(tsvPath)
        + ", " + root.relativize(missedPath));
  }

  private static Path writeMissedLines(Path covDir, Element doc) throws Exception {
    StringBuilder out = new StringBuilder();
    NodeList sources = doc.getElementsByTagName("sourcefile");
    for (int i = 0; i < sources.getLength(); i++) {
      Element sf = (Element) sources.item(i);
      String name = sf.getAttribute("name");
      List<String> missed = new ArrayList<String>();
      List<String> partial = new ArrayList<String>();
      NodeList lines = sf.getElementsByTagName("line");
      for (int j = 0; j < lines.getLength(); j++) {
        Element line = (Element) lines.item(j);
        int nr = Integer.parseInt(line.getAttribute("nr"));
        int ci = Integer.parseInt(line.getAttribute("ci"));
        int mb = Integer.parseInt(line.getAttribute("mb"));
        int cb = Integer.parseInt(line.getAttribute("cb"));
        if (ci == 0)
          missed.add(Integer.toString(nr));
        else if (mb > 0)
          partial.add(nr + "(" + cb + "/" + (cb + mb) + "br)");
      }
      if (!missed.isEmpty() || !partial.isEmpty()) {
        out.append(name).append('\n');
        if (!missed.isEmpty())
          out.append("  missed lines: ").append(String.join(", ", missed)).append('\n');
        if (!partial.isEmpty())
          out.append("  partial branches: ").append(String.join(", ", partial)).append('\n');
      }
    }
    Path path = covDir.resolve("worldgen-missed-lines.txt");
    Files.write(path, out.toString().getBytes(StandardCharsets.UTF_8));
    return path;
  }

  private static int[] counter(Element element, String type) {
    NodeList children = element.getChildNodes();
    for (int index = 0; index < children.getLength(); index++) {
      Node node = children.item(index);
      if (node instanceof Element) {
        Element child = (Element) node;
        if ("counter".equals(child.getTagName()) && type.equals(child.getAttribute("type")))
          return new int[] {Integer.parseInt(child.getAttribute("missed")),
              Integer.parseInt(child.getAttribute("covered"))};
      }
    }
    return new int[] {0, 0};
  }

  private static double pct(int covered, int total) {
    return total == 0 ? 100.0 : covered * 100.0 / total;
  }

  private static String fmtPct(int covered, int total) {
    return String.format("%5.1f%%", Double.valueOf(pct(covered, total)));
  }
}
