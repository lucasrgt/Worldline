import java.util.List;

/**
 * Extended Vulkan-port visual acceptance criteria, noise scenes, and defect catalog entries
 * merged into {@link RenderFeatures}.
 */
final class RenderFeaturesVulkan {
  static final List<RenderFeatures.Criterion> CRITERIA = List.of(
      new RenderFeatures.Criterion("Block-break crack order", "crack-reverse",
          "feature-block-crack", "roi-mean", List.of("crack"), 5.0),
      new RenderFeatures.Criterion("Damage tint", "hurt-tint-off",
          "feature-entity-hurt", "roi-mean", List.of("body"), 4.0),
      new RenderFeatures.Criterion("Player armor pass", "armor-off",
          "feature-entity-armor", "roi-mean", List.of("torso"), 4.0),
      new RenderFeatures.Criterion("Held map canvas", "map-canvas-off",
          "feature-held-map", "roi-mean", List.of("canvas"), 4.0),
      new RenderFeatures.Criterion("Anaglyph colour mask", "anaglyph-mask-off",
          "feature-anaglyph-mask", "roi-mean", List.of("edge-l", "edge-r"), 4.0),
      new RenderFeatures.Criterion("Entity ground shadow", "entity-shadow-off",
          "feature-entity-shadow", "face-ratio", List.of("floor", "shadow"), 0.04),
      new RenderFeatures.Criterion("Biome grass tint", "biome-tint-off",
          "feature-biome-tint", "roi-mean", List.of("grass"), 4.0),
      new RenderFeatures.Criterion("Redstone wire tint", "redstone-tint-off",
          "feature-redstone-tint", "roi-mean", List.of("wire"), 3.0),
      new RenderFeatures.Criterion("Stair block orientation", "stair-orient-flat",
          "feature-block-orient", "roi-mean", List.of("left", "right"), 5.0),
      new RenderFeatures.Criterion("GUI tooltip backdrop", "gui-tooltip-bg-off",
          "feature-gui-tooltip", "roi-mean", List.of("tooltip"), 3.0),
      new RenderFeatures.Criterion("Particle vertex tint", "particle-tint-white",
          "feature-particle-tint", "roi-mean", List.of("dust"), 4.0));

  static final List<String> NOISE_SCENES = List.of(
      "feature-block-crack", "feature-entity-hurt", "feature-entity-armor", "feature-held-map",
      "feature-anaglyph-mask", "feature-entity-shadow", "feature-biome-tint",
      "feature-redstone-tint", "feature-block-orient", "feature-gui-tooltip",
      "feature-particle-tint");

  static final List<RenderFeatures.Defect> DEFECTS = List.of(
      new RenderFeatures.Defect("armor-off", "Player armor pass",
          List.of("feature-entity-armor")),
      new RenderFeatures.Defect("map-canvas-off", "Held map canvas",
          List.of("feature-held-map")),
      new RenderFeatures.Defect("anaglyph-mask-off", "Anaglyph colour mask",
          List.of("feature-anaglyph-mask")),
      new RenderFeatures.Defect("entity-shadow-off", "Entity ground shadow",
          List.of("feature-entity-shadow")),
      new RenderFeatures.Defect("biome-tint-off", "Biome grass tint",
          List.of("feature-biome-tint")),
      new RenderFeatures.Defect("redstone-tint-off", "Redstone wire tint",
          List.of("feature-redstone-tint")),
      new RenderFeatures.Defect("stair-orient-flat", "Stair block orientation",
          List.of("feature-block-orient")),
      new RenderFeatures.Defect("gui-tooltip-bg-off", "GUI tooltip backdrop",
          List.of("feature-gui-tooltip")),
      new RenderFeatures.Defect("particle-tint-white", "Particle vertex tint",
          List.of("feature-particle-tint")));

  private RenderFeaturesVulkan() {
  }
}
