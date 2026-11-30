import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Runs controlled deliberate-removal ablation pairs on the official Beta 1.7.3 client and reports
 * exact deltas in {@code channel_mean}, {@code hist_*_16}, and {@code luma_grid 32 18} to
 * calibrate Vulkan tolerance thresholds.
 */
final class RenderCalibrate {
  private static final double PIXELS = 854.0 * 480.0;

  private record AblationCase(
      String label, String baseScene, String cmpScene, String ablationFlag) {}

  private record ParsedStats(
      double meanR, double meanG, double meanB,
      int[] histR, int[] histG, int[] histB, int[] luma) {}

  private RenderCalibrate() {
  }

  static void run(Path root, Path workDir, Path scenesDir, Path evidenceDir) throws Exception {
    RenderBuilder.BuildOutput build = new RenderBuilder(root, workDir).build();
    Path calDir = workDir.resolve("calibrate");
    RenderBuilder.cleanDir(calDir);

    List<Path> noFogScenes = List.of(
        scenesDir.resolve("terrain-day-fancy.scene"),
        scenesDir.resolve("terrain-nether.scene"),
        scenesDir.resolve("terrain-underwater.scene"),
        scenesDir.resolve("opt-lava-fog.scene"));
    List<Path> noVigScenes = List.of(
        scenesDir.resolve("terrain-day-fancy.scene"),
        scenesDir.resolve("opt-cave-ao-on.scene"));

    Path noFogOut = calDir.resolve("no-fog");
    Path noVigOut = calDir.resolve("no-vignette");
    RenderProcess.runTwin(root, build, true, noFogOut, null, noFogScenes,
        "ablate-no-fog", List.of("-Dworldline.ablation=no-fog"));
    RenderProcess.runTwin(root, build, true, noVigOut, null, noVigScenes,
        "ablate-no-vignette", List.of("-Dworldline.ablation=no-vignette"));

    List<AblationCase> cases = List.of(
        new AblationCase("vignette-off (day)", "terrain-day-fancy", "terrain-day-fancy",
            "no-vignette"),
        new AblationCase("vignette-off (cave)", "opt-cave-ao-on", "opt-cave-ao-on",
            "no-vignette"),
        new AblationCase("ao-off (cave+slabs)", "opt-cave-ao-on", "opt-cave-ao-off", ""),
        new AblationCase("fog-off (day)", "terrain-day-fancy", "terrain-day-fancy", "no-fog"),
        new AblationCase("fog-off (nether)", "terrain-nether", "terrain-nether", "no-fog"),
        new AblationCase("fog-off (underwater)", "terrain-underwater", "terrain-underwater",
            "no-fog"),
        new AblationCase("fog-off (lava)", "opt-lava-fog", "opt-lava-fog", "no-fog"),
        new AblationCase("fancy-vs-fast (day)", "terrain-day-fancy", "terrain-day-fast", ""),
        new AblationCase("fancy-vs-fast (sky)", "opt-sky-clouds-fancy", "opt-sky-clouds-fast", ""),
        new AblationCase("fancy-vs-fast (cave)", "opt-cave-ao-on", "opt-cave-fast", ""),
        new AblationCase("anaglyph-on (day)", "terrain-day-fancy", "opt-anaglyph", ""),
        new AblationCase("texpack-swap (day)", "terrain-day-fancy", "pack-terrain-day", ""),
        new AblationCase("texpack-swap (blocks)", "block-closeup-slabs-stairs",
            "pack-blocks-closeup", ""),
        new AblationCase("rd-normal-vs-tiny", "terrain-day-fancy", "opt-rd-tiny", ""));

    System.out.println("\n=== Vulkan Tolerance Calibration: Deliberate-Removal Ablations ===");
    System.out.printf("%-24s %9s %9s %9s %8s %8s %8s%n",
        "Ablation", "MeanMax", "HistL1", "HistEMD", "LumaL1", "LumaL2", "LumaMax");
    StringBuilder tsv = new StringBuilder(
        "ablation\tmean_r_d\tmean_g_d\tmean_b_d\tmean_max\thist_l1\thist_emd"
            + "\tluma_l1\tluma_l2\tluma_max\n");
    for (AblationCase c : cases) {
      ParsedStats base = parse(evidenceDir.resolve(c.baseScene + ".evidence"));
      Path cmpPath = switch (c.ablationFlag) {
        case "no-fog" -> noFogOut.resolve(c.cmpScene + ".evidence");
        case "no-vignette" -> noVigOut.resolve(c.cmpScene + ".evidence");
        default -> evidenceDir.resolve(c.cmpScene + ".evidence");
      };
      ParsedStats cmp = parse(cmpPath);
      reportRow(c.label, base, cmp, tsv);
    }
    Path outTsv = calDir.resolve("calibration.tsv");
    Files.writeString(outTsv, tsv.toString(), StandardCharsets.UTF_8);
    System.out.println("  report: " + root.relativize(outTsv));
  }

  private static void reportRow(
      String label, ParsedStats a, ParsedStats b, StringBuilder tsv) {
    double dr = Math.abs(a.meanR - b.meanR);
    double dg = Math.abs(a.meanG - b.meanG);
    double db = Math.abs(a.meanB - b.meanB);
    double meanMax = Math.max(dr, Math.max(dg, db));
    double histL1 = Math.max(histL1(a.histR, b.histR),
        Math.max(histL1(a.histG, b.histG), histL1(a.histB, b.histB)));
    double histEmd = Math.max(histEmd(a.histR, b.histR),
        Math.max(histEmd(a.histG, b.histG), histEmd(a.histB, b.histB)));
    double sumAbs = 0.0;
    double sumSq = 0.0;
    int maxCell = 0;
    for (int i = 0; i < a.luma.length; i++) {
      int d = Math.abs(a.luma[i] - b.luma[i]);
      sumAbs += d;
      sumSq += (double) d * d;
      if (d > maxCell) {
        maxCell = d;
      }
    }
    double lumaL1 = sumAbs / a.luma.length;
    double lumaL2 = Math.sqrt(sumSq / a.luma.length);
    System.out.printf(Locale.ROOT, "%-24s %9.3f %9.4f %9.4f %8.3f %8.3f %8d%n",
        label, meanMax, histL1, histEmd, lumaL1, lumaL2, maxCell);
    tsv.append(String.format(Locale.ROOT,
        "%s\t%.4f\t%.4f\t%.4f\t%.4f\t%.5f\t%.5f\t%.4f\t%.4f\t%d%n",
        label, dr, dg, db, meanMax, histL1, histEmd, lumaL1, lumaL2, maxCell));
  }

  private static double histL1(int[] a, int[] b) {
    long sum = 0L;
    for (int i = 0; i < 16; i++) {
      sum += Math.abs(a[i] - b[i]);
    }
    return sum / (2.0 * PIXELS);
  }

  private static double histEmd(int[] a, int[] b) {
    double cdfDiff = 0.0;
    double emd = 0.0;
    for (int i = 0; i < 16; i++) {
      cdfDiff += (a[i] - b[i]) / PIXELS;
      emd += Math.abs(cdfDiff);
    }
    return emd;
  }

  private static ParsedStats parse(Path file) throws Exception {
    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
    double mr = 0.0;
    double mg = 0.0;
    double mb = 0.0;
    int[] hr = new int[16];
    int[] hg = new int[16];
    int[] hb = new int[16];
    List<Integer> grid = new ArrayList<>(576);
    boolean inGrid = false;
    for (String line : lines) {
      if (line.startsWith("end ")) {
        inGrid = false;
      } else if (inGrid) {
        for (String tok : line.trim().split("\\s+")) {
          grid.add(Integer.parseInt(tok));
        }
      } else if (line.startsWith("channel_mean ")) {
        String[] p = line.split("\\s+");
        mr = Double.parseDouble(p[1].substring(2));
        mg = Double.parseDouble(p[2].substring(2));
        mb = Double.parseDouble(p[3].substring(2));
      } else if (line.startsWith("hist_r_16 ")) {
        parseHist(line, hr);
      } else if (line.startsWith("hist_g_16 ")) {
        parseHist(line, hg);
      } else if (line.startsWith("hist_b_16 ")) {
        parseHist(line, hb);
      } else if (line.startsWith("luma_grid ")) {
        inGrid = true;
      }
    }
    int[] luma = new int[grid.size()];
    for (int i = 0; i < luma.length; i++) {
      luma[i] = grid.get(i);
    }
    return new ParsedStats(mr, mg, mb, hr, hg, hb, luma);
  }

  private static void parseHist(String line, int[] dst) {
    String[] p = line.split("\\s+");
    for (int i = 0; i < 16; i++) {
      dst[i] = Integer.parseInt(p[i + 1]);
    }
  }
}
