import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Parses JaCoCo 0.8.12 XML reports across Beta 1.7.3 client render and GUI classes. */
final class RenderCoverageReport {
  static final Map<String, List<String>> CATEGORIES = buildCategories();
  private static final List<String> KEY_CLASSES = List.of(
      "EntityRenderer", "RenderGlobal", "RenderBlocks", "ItemRenderer", "RenderItem",
      "RenderPlayer", "RenderLiving", "RenderEngine", "GuiIngame", "GuiScreen",
      "GuiContainer", "GameSettings", "TexturePackList", "TexturePackCustom");

  private RenderCoverageReport() {
  }

  private static Map<String, List<String>> buildCategories() {
    Map<String, List<String>> map = new LinkedHashMap<>();
    map.put("core-render", List.of(
        "ClippingHelper", "ClippingHelperImpl", "ColorizerFoliage", "ColorizerGrass",
        "ColorizerWater", "EffectRenderer", "EntityRenderer", "EntitySorter", "FontRenderer",
        "Frustrum", "GLAllocation", "ItemRenderer", "LoadingScreenRenderer", "MapItemRenderer",
        "OpenGlCapsChecker", "RenderBlocks", "RenderEngine", "RenderGlobal", "RenderHelper",
        "RenderList", "RenderManager", "RenderSorter", "ScaledResolution", "Tessellator",
        "WorldRenderer"));
    map.put("entity-render", List.of(
        "Render", "RenderArrow", "RenderBiped", "RenderBoat", "RenderChicken", "RenderCow",
        "RenderCreeper", "RenderEntity", "RenderFallingSand", "RenderFireball", "RenderFish",
        "RenderGhast", "RenderGiantZombie", "RenderItem", "RenderLightningBolt", "RenderLiving",
        "RenderMinecart", "RenderPainting", "RenderPig", "RenderPlayer", "RenderSheep",
        "RenderSlime", "RenderSnowball", "RenderSpider", "RenderSquid", "RenderTNTPrimed",
        "RenderWolf"));
    map.put("tile-render", List.of(
        "TileEntityMobSpawnerRenderer", "TileEntityRenderer", "TileEntityRendererPiston",
        "TileEntitySignRenderer", "TileEntitySpecialRenderer"));
    map.put("models", List.of(
        "ModelBase", "ModelBed", "ModelBiped", "ModelBoat", "ModelChicken", "ModelCow",
        "ModelCreeper", "ModelGhast", "ModelMinecart", "ModelPig", "ModelQuadruped",
        "ModelRenderer", "ModelSheep1", "ModelSheep2", "ModelSkeleton", "ModelSlime",
        "ModelSpider", "ModelSquid", "ModelWolf", "ModelZombie", "PositionTextureVertex",
        "SignModel", "TexturedQuad"));
    map.put("textures", List.of(
        "TextureCompassFX", "TextureFX", "TextureFlamesFX", "TextureLavaFX",
        "TextureLavaFlowFX", "TexturePackBase", "TexturePackCustom", "TexturePackDefault",
        "TexturePackList", "TexturePortalFX", "TextureWatchFX", "TextureWaterFX",
        "TextureWaterFlowFX"));
    map.put("gui-screens", List.of(
        "GuiAchievements", "GuiChat", "GuiChest", "GuiConflictWarning", "GuiConnectFailed",
        "GuiConnecting", "GuiContainer", "GuiControls", "GuiCrafting", "GuiCreateWorld",
        "GuiDispenser", "GuiDownloadTerrain", "GuiEditSign", "GuiErrorScreen", "GuiFurnace",
        "GuiGameOver", "GuiIngameMenu", "GuiInventory", "GuiMainMenu", "GuiMultiplayer",
        "GuiOptions", "GuiRenameWorld", "GuiScreen", "GuiSelectWorld", "GuiSleepMP", "GuiStats",
        "GuiTexturePacks", "GuiUnused", "GuiVideoSettings", "GuiYesNo"));
    map.put("hud-widgets", List.of(
        "ChatLine", "Gui", "GuiAchievement", "GuiButton", "GuiIngame", "GuiParticle",
        "GuiSlider", "GuiSlot", "GuiSlotStats", "GuiSlotStatsBlock", "GuiSlotStatsGeneral",
        "GuiSlotStatsItem", "GuiSmallButton", "GuiTextField", "GuiTexturePackSlot",
        "GuiWorldSlot"));
    map.put("settings", List.of(
        "EnumOptions", "EnumOptionsMappingHelper", "GameSettings", "KeyBinding"));
    return map;
  }

  static List<String> allClasses() {
    List<String> out = new ArrayList<>();
    for (List<String> group : CATEGORIES.values()) {
      out.addAll(group);
    }
    return out;
  }

  static void summarize(Path root, Path covDir, Path xml, int sceneCount) throws Exception {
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
        "category\tclass\tlines_cov\tlines_tot\tline_pct\tbr_cov\tbr_tot\tbr_pct\n");
    int totLc = 0;
    int totLt = 0;
    int totBc = 0;
    int totBt = 0;
    System.out.println("\n=== JaCoCo 0.8.12 Mapped-Twin Render & GUI Coverage ("
        + sceneCount + " scenes) ===");
    System.out.printf("%-16s %6s %18s %18s%n", "Category", "Classes", "Lines", "Branches");
    for (Map.Entry<String, List<String>> entry : CATEGORIES.entrySet()) {
      int lc = 0;
      int lt = 0;
      int bc = 0;
      int bt = 0;
      for (String name : entry.getValue()) {
        int[] l = lines.getOrDefault(name, new int[] {0, 0});
        int[] b = branches.getOrDefault(name, new int[] {0, 0});
        int lTot = l[0] + l[1];
        int bTot = b[0] + b[1];
        lc += l[1];
        lt += lTot;
        bc += b[1];
        bt += bTot;
        tsv.append(entry.getKey()).append('\t').append(name).append('\t')
            .append(l[1]).append('\t').append(lTot).append('\t')
            .append(String.format(Locale.ROOT, "%.2f", pct(l[1], lTot))).append('\t')
            .append(b[1]).append('\t').append(bTot).append('\t')
            .append(bTot == 0 ? "n/a" : String.format(Locale.ROOT, "%.2f", pct(b[1], bTot)))
            .append('\n');
      }
      totLc += lc;
      totLt += lt;
      totBc += bc;
      totBt += bt;
      System.out.printf(Locale.ROOT, "%-16s %6d  %5d/%-5d (%5.1f%%)  %5d/%-5d (%5.1f%%)%n",
          entry.getKey(), entry.getValue().size(), lc, lt, pct(lc, lt), bc, bt, pct(bc, bt));
    }
    System.out.printf(Locale.ROOT, "%-16s %6d  %5d/%-5d (%5.1f%%)  %5d/%-5d (%5.1f%%)%n",
        "TOTAL", allClasses().size(), totLc, totLt, pct(totLc, totLt),
        totBc, totBt, pct(totBc, totBt));
    System.out.println("\nKey classes:");
    for (String name : KEY_CLASSES) {
      int[] l = lines.getOrDefault(name, new int[] {0, 0});
      int[] b = branches.getOrDefault(name, new int[] {0, 0});
      int lt = l[0] + l[1];
      int bt = b[0] + b[1];
      System.out.printf(Locale.ROOT, "  %-22s lines=%4d/%-4d (%5.1f%%)  branches=%4d/%-4d (%5s)%n",
          name, l[1], lt, pct(l[1], lt), b[1], bt,
          bt == 0 ? "  n/a" : String.format(Locale.ROOT, "%5.1f%%", pct(b[1], bt)));
    }
    Path tsvPath = covDir.resolve("render-coverage.tsv");
    Files.writeString(tsvPath, tsv.toString(), StandardCharsets.UTF_8);
    System.out.println("  reports: " + root.relativize(tsvPath) + ", " + root.relativize(xml));
  }

  private static int[] counter(Element element, String type) {
    NodeList children = element.getChildNodes();
    for (int i = 0; i < children.getLength(); i++) {
      if (children.item(i) instanceof Element child
          && child.getTagName().equals("counter")
          && child.getAttribute("type").equals(type)) {
        return new int[] {
            Integer.parseInt(child.getAttribute("missed")),
            Integer.parseInt(child.getAttribute("covered"))
        };
      }
    }
    return new int[] {0, 0};
  }

  private static double pct(int covered, int total) {
    return total == 0 ? 100.0 : covered * 100.0 / total;
  }
}
