import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Runs the deliberate-defect ablations of {@link RenderFeatures} on the mapped twin (load-time
 * {@code RenderAblation} transforms, never game files) and the renderer-noise runs (llvmpipe
 * settings and sub-pixel offsets), then reports the six whole-frame metrics and every visual
 * criterion against the frozen evidence. {@code calibrate NAME...} reruns only those runs
 * ({@code report}: none) and reports from the saved rest.
 */
final class RenderCalibrate {
  private record Pair(String label, String base, String cmp, String run) {}

  /** Scene pairs that differ by an option instead of an ablation (whole-frame metrics only). */
  private static final List<Pair> PAIRS = List.of(
      new Pair("vignette-off (day)", "terrain-day-fancy", "terrain-day-fancy", "no-vignette"),
      new Pair("vignette-off (cave)", "opt-cave-ao-on", "opt-cave-ao-on", "no-vignette"),
      new Pair("ao-off (cave+slabs)", "opt-cave-ao-on", "opt-cave-ao-off", ""),
      new Pair("fog-off (day)", "terrain-day-fancy", "terrain-day-fancy", "no-fog"),
      new Pair("fog-off (nether)", "terrain-nether", "terrain-nether", "no-fog"),
      new Pair("fog-off (underwater)", "terrain-underwater", "terrain-underwater", "no-fog"),
      new Pair("fog-off (lava)", "opt-lava-fog", "opt-lava-fog", "no-fog"),
      new Pair("fancy-vs-fast (day)", "terrain-day-fancy", "terrain-day-fast", ""),
      new Pair("fancy-vs-fast (sky)", "opt-sky-clouds-fancy", "opt-sky-clouds-fast", ""),
      new Pair("fancy-vs-fast (cave)", "opt-cave-ao-on", "opt-cave-fast", ""),
      new Pair("anaglyph-on (day)", "terrain-day-fancy", "opt-anaglyph", ""),
      new Pair("texpack-swap (day)", "terrain-day-fancy", "pack-terrain-day", ""),
      new Pair("texpack-swap (blocks)", "block-closeup-slabs-stairs", "pack-blocks-closeup", ""),
      new Pair("rd-normal-vs-tiny", "terrain-day-fancy", "opt-rd-tiny", ""));

  private RenderCalibrate() {
  }

  static void run(Path root, Path workDir, Path scenesDir, Path evidenceDir, List<String> only)
      throws Exception {
    RenderBuilder.BuildOutput build = new RenderBuilder(root, workDir).build();
    if (!build.twin().isModular()) {
      throw new IllegalStateException("calibrate needs load-time rewriting (JDK 9+ twin)");
    }
    Path calDir = workDir.resolve("calibrate");
    for (String name : only) {
      boolean known = name.equals("report") || RenderFeatures.NOISE.containsKey(name)
          || RenderFeatures.DEFECTS.stream().anyMatch(d -> d.ablation().equals(name));
      if (!known) {
        throw new IllegalArgumentException("unknown calibrate run " + name);
      }
    }
    Set<String> allScenes = new LinkedHashSet<>(RenderFeatures.NOISE_SCENES);
    for (Map.Entry<String, List<String>> noise : RenderFeatures.NOISE.entrySet()) {
      if (only.isEmpty() || only.contains(noise.getKey())) {
        List<String> jvm = new ArrayList<>();
        Map<String, String> env = new LinkedHashMap<>();
        for (String item : noise.getValue()) {
          if (item.startsWith("-D")) {
            jvm.add(item);
          } else {
            env.put(item.substring(0, item.indexOf('=')), item.substring(item.indexOf('=') + 1));
          }
        }
        RenderProcess.runTwin(root, build, false, calDir.resolve(noise.getKey()), null,
            paths(scenesDir, allScenes), noise.getKey(), jvm, env);
      }
    }
    for (RenderFeatures.Defect d : RenderFeatures.DEFECTS) {
      if (only.isEmpty() || only.contains(d.ablation())) {
        RenderProcess.runTwin(root, build, false, calDir.resolve(d.ablation()), null,
            paths(scenesDir, d.scenes()), "ablate-" + d.ablation(),
            List.of("-Dworldline.ablation=" + d.ablation()));
      }
    }
    StringBuilder tsv = new StringBuilder("section\tname\tscene\tvalues\n");
    Report report = new Report(scenesDir, evidenceDir, calDir, tsv);
    report.pairs();
    report.noise(allScenes);
    report.defects();
    boolean ok = RenderFeatures.report(report::load, tsv);
    Path outTsv = calDir.resolve("calibration.tsv");
    Files.writeString(outTsv, tsv.toString(), StandardCharsets.UTF_8);
    System.out.println("  report: " + root.relativize(outTsv));
    if (!ok) {
      throw new IllegalStateException("a visual criterion lacks its noise margin or signal gap");
    }
  }

  private static List<Path> paths(Path scenesDir, Iterable<String> names) {
    List<Path> out = new ArrayList<>();
    for (String name : names) {
      out.add(scenesDir.resolve(name + ".scene"));
    }
    return out;
  }

  /** Prints the whole-frame tables; {@link #load} reads frozen ({@code run = ""}) or run output. */
  static final class Report {
    private final Path scenesDir;
    private final Path evidenceDir;
    private final Path calDir;
    private final StringBuilder tsv;
    private final Map<String, RenderEvidenceStats.Evidence> cache = new LinkedHashMap<>();

    Report(Path scenesDir, Path evidenceDir, Path calDir, StringBuilder tsv) {
      this.scenesDir = scenesDir;
      this.evidenceDir = evidenceDir;
      this.calDir = calDir;
      this.tsv = tsv;
    }

    RenderEvidenceStats.Evidence load(String run, String scene) {
      String key = run + "/" + scene;
      if (!cache.containsKey(key)) {
        Path file = run.isEmpty() ? evidenceDir.resolve(scene + ".evidence")
            : calDir.resolve(run).resolve(scene + ".evidence");
        try {
          cache.put(key, Files.isRegularFile(file) ? RenderEvidenceStats.parse(file) : null);
        } catch (Exception error) {
          throw new IllegalStateException("cannot read " + file, error);
        }
      }
      return cache.get(key);
    }

    boolean gui(String scene) {
      try {
        return Files.readAllLines(scenesDir.resolve(scene + ".scene")).contains("world none");
      } catch (Exception error) {
        throw new IllegalStateException(error);
      }
    }

    void pairs() {
      System.out.println("\n=== Option and ablation pairs: whole-frame metrics ===");
      header("Pair");
      for (Pair p : PAIRS) {
        row("pair", p.label, p.base, load("", p.base), load(p.run, p.cmp), false);
      }
    }

    void noise(Set<String> scenes) {
      System.out.println("\n=== Renderer noise (llvmpipe settings, sub-pixel offsets) vs frozen evidence ===");
      header("Variant / scene");
      for (String run : RenderFeatures.NOISE.keySet()) {
        for (String scene : scenes) {
          row("noise", run, scene, load("", scene), load(run, scene), gui(scene));
        }
      }
    }

    void defects() {
      System.out.println("\n=== Defect ablations: whole-frame metrics (gate ratio > 1 rejects) ===");
      header("Ablation / scene");
      for (RenderFeatures.Defect d : RenderFeatures.DEFECTS) {
        for (String scene : d.scenes()) {
          row("defect", d.ablation(), scene, load("", scene), load(d.ablation(), scene),
              gui(scene));
        }
      }
    }

    private static void header(String first) {
      System.out.printf("%-44s %8s %8s %8s %7s %7s %6s %7s%n", first,
          "MeanMax", "HistL1", "HistEMD", "LumaL1", "LumaL2", "LumaMx", "Gate");
    }

    private void row(String section, String name, String scene,
        RenderEvidenceStats.Evidence base, RenderEvidenceStats.Evidence cmp, boolean gui) {
      String label = name + " / " + scene;
      if (base == null || cmp == null) {
        System.out.printf("%-44s not run%n", label);
        return;
      }
      double[] m = RenderEvidenceStats.frameMetrics(base, cmp);
      double gate = RenderEvidenceStats.gateRatio(m, gui);
      System.out.printf(Locale.ROOT, "%-44s %8.3f %8.4f %8.4f %7.3f %7.3f %6.0f %7.2f%s%n",
          label, m[0], m[1], m[2], m[3], m[4], m[5], gate,
          !section.equals("defect") ? "" : gate > 1.0 ? "  caught" : "  MISSED");
      tsv.append(String.format(Locale.ROOT, "%s\t%s\t%s\t%.4f %.5f %.5f %.4f %.4f %.0f %.3f%n",
          section, name, scene, m[0], m[1], m[2], m[3], m[4], m[5], gate));
    }
  }
}
