import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Parses {@code render-scene 1} text scripts into {@link RenderScene} instances. */
public final class RenderSceneParser {
  private RenderSceneParser() {
  }

  public static RenderScene parse(Path file) throws IOException {
    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
    RenderScene scene = new RenderScene();
    boolean headerSeen = false;
    int lineNo = 0;
    for (String raw : lines) {
      lineNo++;
      String trimmed = stripComment(raw).trim();
      if (trimmed.isEmpty()) {
        continue;
      }
      if (!headerSeen) {
        if (!"render-scene 1".equals(trimmed)) {
          throw new IllegalArgumentException(
              file + ":" + lineNo + ": expected 'render-scene 1', got: " + trimmed);
        }
        headerSeen = true;
        continue;
      }
      parseLine(scene, trimmed, file, lineNo);
    }
    if (!headerSeen || scene.name.isEmpty()) {
      throw new IllegalArgumentException(file + ": missing header or scene name");
    }
    return scene;
  }

  private static String stripComment(String raw) {
    int hash = raw.indexOf('#');
    return hash >= 0 ? raw.substring(0, hash) : raw;
  }

  private static void parseLine(RenderScene scene, String line, Path file, int lineNo) {
    String[] parts = line.split("\\s+");
    String key = parts[0];
    switch (key) {
      case "name" -> scene.name = arg(parts, 1, file, lineNo);
      case "world" -> scene.worldMode = arg(parts, 1, file, lineNo);
      case "seed" -> scene.seed = Long.parseLong(arg(parts, 1, file, lineNo));
      case "preload" -> scene.preload = Integer.parseInt(arg(parts, 1, file, lineNo));
      case "camera" -> parseCamera(scene, parts, file, lineNo);
      case "graphics" -> scene.fancy = parseGraphics(arg(parts, 1, file, lineNo), file, lineNo);
      case "render-distance" -> scene.renderDistance = Integer.parseInt(arg(parts, 1, file, lineNo));
      case "gui-scale" -> scene.guiScale = Integer.parseInt(arg(parts, 1, file, lineNo));
      case "time" -> scene.time = Long.parseLong(arg(parts, 1, file, lineNo));
      case "weather" -> scene.weather = arg(parts, 1, file, lineNo);
      case "partial-ticks" -> scene.partialTicks = Float.parseFloat(arg(parts, 1, file, lineNo));
      case "ticks" -> scene.warmupTicks = Integer.parseInt(arg(parts, 1, file, lineNo));
      case "screen" -> scene.screen = arg(parts, 1, file, lineNo);
      case "hide-gui" -> scene.hideGui = Integer.parseInt(arg(parts, 1, file, lineNo)) != 0;
      case "health" -> scene.health = Integer.parseInt(arg(parts, 1, file, lineNo));
      case "air" -> scene.air = Integer.parseInt(arg(parts, 1, file, lineNo));
      case "held" -> scene.heldSlot = Integer.parseInt(arg(parts, 1, file, lineNo));
      case "armor" -> parseArmor(scene, parts, file, lineNo);
      case "hotbar" -> scene.hotbar.add(parseSlot(parts, file, lineNo));
      case "inv" -> scene.inventory.add(parseSlot(parts, file, lineNo));
      case "chest-item" -> scene.chestItems.add(parseSlot(parts, file, lineNo));
      case "furnace-item" -> scene.furnaceItems.add(parseSlot(parts, file, lineNo));
      case "craft-item" -> scene.craftItems.add(parseSlot(parts, file, lineNo));
      case "furnace-state" -> parseFurnaceState(scene, parts, file, lineNo);
      case "fill" -> parseFill(scene, parts, file, lineNo);
      case "block" -> parseBlock(scene, parts, file, lineNo);
      case "sign" -> parseSign(scene, line, file, lineNo);
      case "spawner" -> parseSpawner(scene, parts, file, lineNo);
      case "mob" -> parseMob(scene, parts, file, lineNo);
      case "drop" -> parseDrop(scene, parts, file, lineNo);
      case "minecart" -> parseMinecart(scene, parts, file, lineNo);
      case "boat" -> parseBoat(scene, parts, file, lineNo);
      case "arrow" -> parseArrow(scene, parts, file, lineNo);
      case "painting" -> parsePainting(scene, parts, file, lineNo);
      default -> {
        if (!RenderSceneExtras.parse(scene, key, parts, line, file, lineNo)) {
          throw new IllegalArgumentException(
              file + ":" + lineNo + ": unknown directive: " + key);
        }
      }
    }
  }

  private static void parseCamera(RenderScene scene, String[] p, Path file, int lineNo) {
    scene.camX = Double.parseDouble(arg(p, 1, file, lineNo));
    String ySpec = arg(p, 2, file, lineNo);
    if (ySpec.startsWith("~")) {
      scene.camYRelative = true;
      scene.camY = ySpec.length() == 1 ? 0.0 : Double.parseDouble(ySpec.substring(1));
    } else {
      scene.camYRelative = false;
      scene.camY = Double.parseDouble(ySpec);
    }
    scene.camZ = Double.parseDouble(arg(p, 3, file, lineNo));
    scene.yaw = Float.parseFloat(arg(p, 4, file, lineNo));
    scene.pitch = Float.parseFloat(arg(p, 5, file, lineNo));
  }

  private static boolean parseGraphics(String mode, Path file, int lineNo) {
    if ("fancy".equals(mode)) {
      return true;
    }
    if ("fast".equals(mode)) {
      return false;
    }
    throw new IllegalArgumentException(file + ":" + lineNo + ": invalid graphics: " + mode);
  }

  private static void parseArmor(RenderScene scene, String[] p, Path file, int lineNo) {
    for (int i = 0; i < 4; i++) {
      scene.armor[i] = Integer.parseInt(arg(p, i + 1, file, lineNo));
    }
  }

  private static RenderScene.SlotItem parseSlot(String[] p, Path file, int lineNo) {
    return new RenderScene.SlotItem(
        Integer.parseInt(arg(p, 1, file, lineNo)),
        Integer.parseInt(arg(p, 2, file, lineNo)),
        Integer.parseInt(arg(p, 3, file, lineNo)),
        Integer.parseInt(arg(p, 4, file, lineNo)));
  }

  private static void parseFurnaceState(RenderScene scene, String[] p, Path file, int lineNo) {
    scene.furnaceBurn = Integer.parseInt(arg(p, 1, file, lineNo));
    scene.furnaceCurrentBurn = Integer.parseInt(arg(p, 2, file, lineNo));
    scene.furnaceCook = Integer.parseInt(arg(p, 3, file, lineNo));
  }

  private static void parseFill(RenderScene scene, String[] p, Path file, int lineNo) {
    scene.fills.add(new RenderScene.FillOp(
        Integer.parseInt(arg(p, 1, file, lineNo)), Integer.parseInt(arg(p, 2, file, lineNo)),
        Integer.parseInt(arg(p, 3, file, lineNo)), Integer.parseInt(arg(p, 4, file, lineNo)),
        Integer.parseInt(arg(p, 5, file, lineNo)), Integer.parseInt(arg(p, 6, file, lineNo)),
        Integer.parseInt(arg(p, 7, file, lineNo)), Integer.parseInt(arg(p, 8, file, lineNo))));
  }

  private static void parseBlock(RenderScene scene, String[] p, Path file, int lineNo) {
    scene.blocks.add(new RenderScene.BlockOp(
        Integer.parseInt(arg(p, 1, file, lineNo)), Integer.parseInt(arg(p, 2, file, lineNo)),
        Integer.parseInt(arg(p, 3, file, lineNo)), Integer.parseInt(arg(p, 4, file, lineNo)),
        Integer.parseInt(arg(p, 5, file, lineNo))));
  }

  private static void parseSign(RenderScene scene, String line, Path file, int lineNo) {
    String[] p = line.split("\\s+", 7);
    int x = Integer.parseInt(arg(p, 1, file, lineNo));
    int y = Integer.parseInt(arg(p, 2, file, lineNo));
    int z = Integer.parseInt(arg(p, 3, file, lineNo));
    boolean wall = "wall".equals(arg(p, 4, file, lineNo));
    int meta = Integer.parseInt(arg(p, 5, file, lineNo));
    String textSpec = arg(p, 6, file, lineNo);
    String[] rawLines = textSpec.split("\\|", -1);
    String[] lines = new String[] {"", "", "", ""};
    for (int i = 0; i < Math.min(4, rawLines.length); i++) {
      lines[i] = rawLines[i];
    }
    scene.signs.add(new RenderScene.SignOp(x, y, z, wall, meta, lines));
  }

  private static void parseSpawner(RenderScene scene, String[] p, Path file, int lineNo) {
    scene.spawners.add(new RenderScene.SpawnerOp(
        Integer.parseInt(arg(p, 1, file, lineNo)), Integer.parseInt(arg(p, 2, file, lineNo)),
        Integer.parseInt(arg(p, 3, file, lineNo)), arg(p, 4, file, lineNo)));
  }

  private static void parseMob(RenderScene scene, String[] p, Path file, int lineNo) {
    String extra = p.length > 6 ? p[6] : "";
    scene.mobs.add(new RenderScene.MobOp(
        arg(p, 1, file, lineNo), Double.parseDouble(arg(p, 2, file, lineNo)),
        Double.parseDouble(arg(p, 3, file, lineNo)), Double.parseDouble(arg(p, 4, file, lineNo)),
        Float.parseFloat(arg(p, 5, file, lineNo)), extra));
  }

  private static void parseDrop(RenderScene scene, String[] p, Path file, int lineNo) {
    scene.drops.add(new RenderScene.DropOp(
        Integer.parseInt(arg(p, 1, file, lineNo)), Integer.parseInt(arg(p, 2, file, lineNo)),
        Integer.parseInt(arg(p, 3, file, lineNo)), Double.parseDouble(arg(p, 4, file, lineNo)),
        Double.parseDouble(arg(p, 5, file, lineNo)), Double.parseDouble(arg(p, 6, file, lineNo))));
  }

  private static void parseMinecart(RenderScene scene, String[] p, Path file, int lineNo) {
    scene.minecarts.add(new RenderScene.MinecartOp(
        Integer.parseInt(arg(p, 1, file, lineNo)), Double.parseDouble(arg(p, 2, file, lineNo)),
        Double.parseDouble(arg(p, 3, file, lineNo)), Double.parseDouble(arg(p, 4, file, lineNo)),
        Float.parseFloat(arg(p, 5, file, lineNo))));
  }

  private static void parseBoat(RenderScene scene, String[] p, Path file, int lineNo) {
    scene.boats.add(new RenderScene.BoatOp(
        Double.parseDouble(arg(p, 1, file, lineNo)), Double.parseDouble(arg(p, 2, file, lineNo)),
        Double.parseDouble(arg(p, 3, file, lineNo)), Float.parseFloat(arg(p, 4, file, lineNo))));
  }

  private static void parseArrow(RenderScene scene, String[] p, Path file, int lineNo) {
    scene.arrows.add(new RenderScene.ArrowOp(
        Double.parseDouble(arg(p, 1, file, lineNo)), Double.parseDouble(arg(p, 2, file, lineNo)),
        Double.parseDouble(arg(p, 3, file, lineNo)), Float.parseFloat(arg(p, 4, file, lineNo)),
        Float.parseFloat(arg(p, 5, file, lineNo))));
  }

  private static void parsePainting(RenderScene scene, String[] p, Path file, int lineNo) {
    scene.paintings.add(new RenderScene.PaintingOp(
        arg(p, 1, file, lineNo), Integer.parseInt(arg(p, 2, file, lineNo)),
        Integer.parseInt(arg(p, 3, file, lineNo)), Integer.parseInt(arg(p, 4, file, lineNo)),
        Integer.parseInt(arg(p, 5, file, lineNo))));
  }

  private static String arg(String[] parts, int index, Path file, int lineNo) {
    if (index >= parts.length) {
      throw new IllegalArgumentException(
          file + ":" + lineNo + ": missing argument " + index + " for " + parts[0]);
    }
    return parts[index];
  }
}
