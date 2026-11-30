import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Parses JaCoCo 0.8.12 XML reports across all Beta 1.7.3 worldgen classes. */
final class TerrainCoverageReport {
  static final List<String> WORLDGEN_CLASSES = List.of(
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
      "BiomeGenRainforest", "BiomeGenSky", "BiomeGenSwamp", "BiomeGenTaiga");

  private TerrainCoverageReport() {
  }

  static void summarize(Path root, Path covDir, Path xml) throws Exception {
    var factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    Element doc = factory.newDocumentBuilder().parse(xml.toFile()).getDocumentElement();
    Map<String, int[]> lines = new LinkedHashMap<>();
    Map<String, int[]> branches = new LinkedHashMap<>();
    NodeList classNodes = doc.getElementsByTagName("class");
    for (int i = 0; i < classNodes.getLength(); i++) {
      Element el = (Element) classNodes.item(i);
      String full = el.getAttribute("name");
      String simple = full.substring(full.lastIndexOf('/') + 1);
      lines.put(simple, counter(el, "LINE"));
      branches.put(simple, counter(el, "BRANCH"));
    }
    StringBuilder tsv = new StringBuilder(
        "class\tlines_covered\tlines_total\tline_pct\tbranches_covered\tbranches_total\tbranch_pct\n");
    int lcAll = 0, ltAll = 0, bcAll = 0, btAll = 0;
    int lcVan = 0, ltVan = 0, bcVan = 0, btVan = 0;
    System.out.println("\n=== JaCoCo 0.8.12 Mapped-Twin Worldgen Coverage ===");
    System.out.printf("%-26s %16s %18s%n", "Class", "Lines", "Branches");
    for (String name : WORLDGEN_CLASSES) {
      int[] l = lines.getOrDefault(name, new int[] {0, 0});
      int[] b = branches.getOrDefault(name, new int[] {0, 0});
      int lt = l[0] + l[1], bt = b[0] + b[1];
      lcAll += l[1];
      ltAll += lt;
      bcAll += b[1];
      btAll += bt;
      if (!"ChunkProviderSky".equals(name)) {
        lcVan += l[1];
        ltVan += lt;
        bcVan += b[1];
        btVan += bt;
      }
      System.out.printf("%-26s %4d/%-4d (%5.1f%%)  %4d/%-4d (%5s)%n",
          name, l[1], lt, pct(l[1], lt), b[1], bt, bt == 0 ? "  n/a" : fmtPct(b[1], bt));
      tsv.append(name).append('\t').append(l[1]).append('\t').append(lt).append('\t')
          .append(String.format("%.2f", pct(l[1], lt))).append('\t')
          .append(b[1]).append('\t').append(bt).append('\t')
          .append(bt == 0 ? "n/a" : String.format("%.2f", pct(b[1], bt))).append('\n');
    }
    System.out.printf("%-26s %4d/%-4d (%5.1f%%)  %4d/%-4d (%5.1f%%)%n",
        "TOTAL (vanilla 41)", lcVan, ltVan, pct(lcVan, ltVan), bcVan, btVan, pct(bcVan, btVan));
    System.out.printf("%-26s %4d/%-4d (%5.1f%%)  %4d/%-4d (%5.1f%%)%n",
        "TOTAL (all 42 incl. Sky)", lcAll, ltAll, pct(lcAll, ltAll),
        bcAll, btAll, pct(bcAll, btAll));
    Path tsvPath = covDir.resolve("worldgen-coverage.tsv");
    Files.writeString(tsvPath, tsv.toString(), StandardCharsets.UTF_8);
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
      List<String> missed = new ArrayList<>();
      List<String> partial = new ArrayList<>();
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
    Files.writeString(path, out.toString(), StandardCharsets.UTF_8);
    return path;
  }

  private static int[] counter(Element element, String type) {
    NodeList children = element.getChildNodes();
    for (int index = 0; index < children.getLength(); index++)
      if (children.item(index) instanceof Element child && child.getTagName().equals("counter")
          && child.getAttribute("type").equals(type))
        return new int[] {Integer.parseInt(child.getAttribute("missed")),
            Integer.parseInt(child.getAttribute("covered"))};
    return new int[] {0, 0};
  }

  private static double pct(int covered, int total) {
    return total == 0 ? 100.0 : covered * 100.0 / total;
  }

  private static String fmtPct(int covered, int total) {
    return String.format("%5.1f%%", pct(covered, total));
  }
}
