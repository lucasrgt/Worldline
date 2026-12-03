import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * The catalog of named visual acceptance criteria: each classic port defect (a mapped-twin
 * ablation), the scenes that show it, and the targeted region criteria that catch what the six
 * whole-frame metrics miss. Every criterion is checked against the renderer noise runs (it must
 * stay under half its threshold) and its ablation (the signal must reach twice the threshold).
 */
final class RenderFeatures {
  record Defect(String ablation, String feature, List<String> scenes) {}

  /** A region criterion: {@code metric} over the named {@code roi} lines of {@code scene}. */
  record Criterion(String feature, String ablation, String scene, String metric,
      List<String> rois, double threshold) {}

  private static final List<String> VIGNETTE = List.of("centre", "top-left", "mid-left",
      "bottom-left");
  private static final List<String> AO = List.of("flat", "edge-z", "edge-x", "corner");

  private static final List<Criterion> CORE_CRITERIA = List.of(
      new Criterion("GUI block icon lighting", "gui-item-light-flat", "feature-gui-block-light",
          "face-ratio", List.of("wool-top", "wool-left", "wool-right"), 0.03),
      new Criterion("GUI block icon lighting", "gui-item-light-flat", "feature-gui-block-light",
          "face-ratio", List.of("stone-top", "stone-left", "stone-right"), 0.03),
      new Criterion("World face shading", "face-shade-flat", "feature-face-light",
          "face-ratio", List.of("top", "left", "right"), 0.03),
      new Criterion("Hotbar selection position", "hotbar-offset", "feature-hotbar-select",
          "roi-dssim", List.of("frame"), 0.10),
      new Criterion("Font shadow", "font-shadow-off", "feature-hotbar-select",
          "roi-profile", List.of("chat"), 8.0),
      new Criterion("Sky colour by biome", "sky-temperature", "feature-sky-sunset",
          "roi-mean", List.of("sky"), 0.5),
      new Criterion("Sunrise and sunset colours", "sunrise-off", "feature-sky-sunset",
          "roi-mean", List.of("glow"), 2.0),
      new Criterion("Dropped item spin speed", "item-spin", "anim-item-spin-bob",
          "roi-motion", List.of("diamond", "log"), 4.6),
      new Criterion("Dropped item bob speed", "item-bob", "anim-item-spin-bob",
          "roi-motion", List.of("diamond", "log"), 4.6),
      new Criterion("Light curve (glowstone)", "light-linear", "feature-light-ramp",
          "face-ratio", levels("g", 13, "g14"), 0.03),
      new Criterion("Light curve (torch)", "light-linear", "feature-light-ramp",
          "face-ratio", levels("t", 14, "g14"), 0.03),
      new Criterion("Torch light level", "torch-light-15", "feature-light-ramp",
          "face-ratio", levels("t", 14, "g14"), 0.03),
      new Criterion("Darkness at light 0", "light-floor", "feature-light-ramp",
          "roi-mean", List.of("g0", "t0", "dark"), 2.0),
      new Criterion("Darkness at light 0", "light-floor", "feature-night-sky",
          "roi-mean", List.of("ground"), 2.0),
      new Criterion("Night sky light", "night-skylight", "feature-night-sky",
          "roi-mean", List.of("ground"), 2.0),
      new Criterion("Night fog and sky", "night-fog", "feature-night-sky",
          "roi-mean", List.of("horizon"), 2.0),
      new Criterion("Star count", "star-count", "feature-night-sky",
          "blob-count", List.of("stars"), 0.15),
      new Criterion("Star size", "star-size", "feature-night-sky",
          "blob-size", List.of("stars"), 0.15),
      new Criterion("Star brightness", "star-bright", "feature-night-sky",
          "blob-luma", List.of("stars"), 8.0),
      new Criterion("No stars by day", "stars-by-day", "feature-sun",
          "blob-count", List.of("day-stars"), 0.15),
      new Criterion("Sun size", "sun-size", "feature-sun",
          "blob-pixels", List.of("sun"), 0.15),
      new Criterion("Sun position", "celestial-linear", "feature-sun",
          "blob-centroid", List.of("sun"), 3.0),
      new Criterion("Moon size", "moon-size", "feature-moon",
          "blob-pixels", List.of("moon"), 0.15),
      new Criterion("Moon position", "celestial-linear", "feature-moon",
          "blob-centroid", List.of("moon"), 3.0),
      new Criterion("Vignette in the dark", "no-vignette", "feature-vignette-cave",
          "face-ratio", VIGNETTE, 0.05),
      new Criterion("Vignette follows light", "vignette-inverted", "feature-vignette-cave",
          "face-ratio", VIGNETTE, 0.05),
      new Criterion("Vignette follows light", "vignette-inverted", "feature-vignette-day",
          "face-ratio", VIGNETTE, 0.05),
      new Criterion("No vignette when fast", "vignette-fast", "feature-vignette-fast",
          "face-ratio", VIGNETTE, 0.05),
      new Criterion("Smooth lighting on", "ao-inverted", "feature-ao-on",
          "face-ratio", AO, 0.03),
      new Criterion("Smooth lighting off", "ao-inverted", "feature-ao-off",
          "face-ratio", AO, 0.03),
      new Criterion("Smooth lighting fast", "ao-inverted", "feature-ao-fast",
          "face-ratio", AO, 0.03),
      new Criterion("Smooth lighting weights", "ao-face-weight", "feature-ao-on",
          "face-ratio", AO, 0.03));

  static final List<Criterion> CRITERIA = concat(CORE_CRITERIA, RenderFeaturesVulkan.CRITERIA);

  /** The scenes the noise runs render: every criterion scene and one scene per kind. */
  static final List<String> NOISE_SCENES = concat(List.of("feature-gui-block-light",
      "feature-face-light", "feature-hotbar-select", "feature-sky-sunset", "anim-item-spin-bob",
      "terrain-day-fancy", "opt-cave-ao-on", "gui-inventory", "gui-main-menu", "anim-block-break",
      "feature-light-ramp", "feature-night-sky", "feature-moon", "feature-sun",
      "feature-vignette-day", "feature-vignette-cave", "feature-vignette-fast", "feature-ao-on",
      "feature-ao-off", "feature-ao-fast"), RenderFeaturesVulkan.NOISE_SCENES);

  /**
   * Legitimate renderer noise: llvmpipe settings that change rasterization or shader code but
   * not GL semantics ({@code KEY=VALUE} environment), and sub-pixel projection offsets that move
   * every triangle edge the way another GPU's rasterizer and precision would ({@code -D} flag).
   */
  static final Map<String, List<String>> NOISE = new LinkedHashMap<>();

  static {
    NOISE.put("noise-threads-4", List.of("LP_NUM_THREADS=4"));
    NOISE.put("noise-vector-128", List.of("LP_NATIVE_VECTOR_WIDTH=128"));
    NOISE.put("noise-no-linear-rast", List.of("LP_PERF=no_rast_linear"));
    NOISE.put("noise-subpixel-a", List.of("-Dworldline.noise.jitter=0.30,0.20"));
    NOISE.put("noise-subpixel-b", List.of("-Dworldline.noise.jitter=-0.25,0.40"));
  }

  private static final List<Defect> CORE_DEFECTS = List.of(
      new Defect("gui-item-light-flat", "GUI block icon lighting",
          List.of("gui-inventory", "gui-chest", "gui-tooltip-inventory", "hud-gameplay",
              "feature-gui-block-light")),
      new Defect("face-shade-flat", "World face shading",
          List.of("terrain-day-fancy", "terrain-day-fast", "blocks-showcase",
              "block-closeup-slabs-stairs", "feature-face-light")),
      new Defect("light-linear", "Light curve",
          List.of("terrain-night", "opt-cave-ao-on", "terrain-nether", "feature-light-ramp")),
      new Defect("torch-light-15", "Torch light level",
          List.of("terrain-night", "opt-cave-ao-on", "feature-light-ramp")),
      new Defect("light-floor", "Darkness at light 0",
          List.of("opt-cave-ao-on", "hud-vignette-cave", "feature-light-ramp",
              "feature-night-sky")),
      new Defect("night-skylight", "Night sky light",
          List.of("terrain-night", "opt-ao-night-on", "feature-night-sky")),
      new Defect("night-fog", "Night fog and sky",
          List.of("terrain-night", "feature-night-sky")),
      new Defect("star-count", "Star count", List.of("feature-night-sky", "feature-moon")),
      new Defect("star-size", "Star size", List.of("feature-night-sky", "feature-moon")),
      new Defect("star-bright", "Star brightness", List.of("feature-night-sky", "feature-moon")),
      new Defect("stars-by-day", "No stars by day",
          List.of("terrain-day-fancy", "opt-sky-clouds-fancy", "feature-sun")),
      new Defect("sun-size", "Sun size", List.of("feature-sun")),
      new Defect("moon-size", "Moon size", List.of("feature-moon")),
      new Defect("celestial-linear", "Sun and moon position",
          List.of("terrain-night", "feature-sky-sunset", "feature-sun", "feature-moon")),
      new Defect("ao-inverted", "Smooth lighting follows the option",
          List.of("opt-cave-ao-on", "opt-cave-ao-off", "noise-block-edges-seams",
              "feature-ao-on", "feature-ao-off", "feature-ao-fast")),
      new Defect("ao-face-weight", "Smooth lighting weights",
          List.of("opt-cave-ao-on", "noise-block-edges-seams", "feature-ao-on")),
      new Defect("no-fog", "Fog present",
          List.of("terrain-day-fancy", "terrain-nether", "terrain-underwater", "opt-lava-fog")),
      new Defect("fog-start", "Fog start distance",
          List.of("terrain-day-fancy", "noise-grazing-flat", "terrain-nether")),
      new Defect("fog-color", "Fog colour",
          List.of("terrain-day-fancy", "noise-grazing-flat", "terrain-nether")),
      new Defect("sky-temperature", "Sky colour by biome",
          List.of("terrain-day-fancy", "opt-sky-clouds-fancy", "noise-water-horizon",
              "feature-sky-sunset")),
      new Defect("sunrise-off", "Sunrise and sunset colours",
          List.of("terrain-day-fancy", "opt-sky-clouds-fancy", "feature-sky-sunset")),
      new Defect("water-ice-pass0", "Water and ice blend pass",
          List.of("noise-water-horizon", "block-closeup-fluids-fire-portal", "noise-glass-sky",
              "terrain-underwater")),
      new Defect("leaves-fast", "Fancy leaves",
          List.of("terrain-day-fancy", "opt-sky-clouds-fancy")),
      new Defect("cloud-height", "Cloud height",
          List.of("opt-sky-clouds-fancy", "opt-sky-clouds-fast")),
      new Defect("cloud-speed", "Cloud drift speed",
          List.of("opt-sky-clouds-fancy", "opt-sky-clouds-fast")),
      new Defect("item-spin", "Dropped item spin speed",
          List.of("entities-objects", "anim-sheep-walk-shear", "anim-item-spin-bob")),
      new Defect("item-bob", "Dropped item bob speed",
          List.of("entities-objects", "anim-sheep-walk-shear", "anim-item-spin-bob")),
      new Defect("hotbar-offset", "Hotbar selection position",
          List.of("hud-gameplay", "hud-overlays", "terrain-day-fancy", "feature-hotbar-select")),
      new Defect("font-shadow-off", "Font shadow",
          List.of("gui-main-menu", "gui-options", "hud-overlays", "feature-hotbar-select")),
      new Defect("no-vignette", "Vignette",
          List.of("terrain-day-fancy", "opt-cave-ao-on", "feature-vignette-day",
              "feature-vignette-cave")),
      new Defect("vignette-inverted", "Vignette follows light",
          List.of("hud-vignette-day", "hud-vignette-cave", "feature-vignette-day",
              "feature-vignette-cave")),
      new Defect("vignette-fast", "No vignette when fast",
          List.of("terrain-day-fast", "opt-cave-fast", "feature-vignette-fast")),
      new Defect("hurt-tint-off", "Damage tint",
          List.of("entity-hurt-effects", "anim-entity-hurt", "feature-entity-hurt")),
      new Defect("crack-reverse", "Block-break crack stage order",
          List.of("anim-block-break", "feature-block-crack")));

  static final List<Defect> DEFECTS = concat(CORE_DEFECTS, RenderFeaturesVulkan.DEFECTS);

  private static <T> List<T> concat(List<T> a, List<T> b) {
    List<T> out = new java.util.ArrayList<>(a.size() + b.size());
    out.addAll(a);
    out.addAll(b);
    return List.copyOf(out);
  }

  private RenderFeatures() {
  }

  /** {@code head}, then {@code prefix + level} for each level from {@code top} down to 0. */
  private static List<String> levels(String prefix, int top, String... head) {
    List<String> out = new java.util.ArrayList<>(List.of(head));
    for (int level = top; level >= 0; level--) {
      out.add(prefix + level);
    }
    return List.copyOf(out);
  }

  /** Prints the criteria table; false when a criterion lacks its noise margin or signal gap. */
  static boolean report(BiFunction<String, String, RenderEvidenceStats.Evidence> load,
      StringBuilder tsv) {
    System.out.println("\n=== Visual criteria: renderer noise floor vs ablation signal ===");
    System.out.printf("%-24s %-22s %-12s %9s %9s %9s %6s%n", "Feature", "Scene", "Metric",
        "Threshold", "Noise", "Signal", "Gap");
    boolean ok = true;
    for (Criterion c : CRITERIA) {
      RenderEvidenceStats.Evidence frozen = load.apply("", c.scene);
      double noise = 0.0;
      boolean noiseRun = false;
      for (String run : NOISE.keySet()) {
        RenderEvidenceStats.Evidence n = load.apply(run, c.scene);
        if (n != null && frozen != null) {
          noise = Math.max(noise, RenderRegionMetrics.metric(c.metric, c.rois, frozen, n));
          noiseRun = true;
        }
      }
      RenderEvidenceStats.Evidence ablated = load.apply(c.ablation, c.scene);
      if (frozen == null || ablated == null || !noiseRun) {
        System.out.printf("%-24s %-22s not run%n", c.feature, c.scene);
        continue;
      }
      double signal = RenderRegionMetrics.metric(c.metric, c.rois, frozen, ablated);
      boolean pass = noise <= c.threshold / 2.0 && signal >= c.threshold * 2.0;
      ok &= pass;
      System.out.printf(Locale.ROOT, "%-24s %-22s %-12s %9.4f %9.4f %9.4f %5.1fx%s%n",
          c.feature, c.scene, c.metric, c.threshold, noise, signal, signal / c.threshold,
          pass ? "" : "  FAIL");
      tsv.append(String.format(Locale.ROOT, "criterion\t%s\t%s\t%s %.4f %.5f %.5f%n",
          c.ablation, c.scene, c.metric, c.threshold, noise, signal));
    }
    return ok;
  }
}
