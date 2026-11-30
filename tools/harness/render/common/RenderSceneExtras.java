import java.nio.file.Path;

/** Parses extended video-option, GUI, tooltip, and entity directives for {@link RenderScene}. */
final class RenderSceneExtras {
  private RenderSceneExtras() {
  }

  static boolean parse(RenderScene scene, String key, String[] parts, String line, Path file,
      int lineNo) {
    switch (key) {
      case "ambient-occlusion" -> scene.ambientOcclusion = boolFlag(parts, 1, file, lineNo);
      case "view-bobbing" -> scene.viewBobbing = boolFlag(parts, 1, file, lineNo);
      case "walk-bob" -> {
        scene.walkBobDist = Float.parseFloat(arg(parts, 1, file, lineNo));
        scene.walkBobAmp = Float.parseFloat(arg(parts, 2, file, lineNo));
      }
      case "anaglyph" -> scene.anaglyph = boolFlag(parts, 1, file, lineNo);
      case "advanced-opengl" -> scene.advancedOpengl = boolFlag(parts, 1, file, lineNo);
      case "limit-framerate" -> scene.limitFramerate = intArg(parts, 1, file, lineNo);
      case "third-person" -> scene.thirdPerson = boolFlag(parts, 1, file, lineNo);
      case "smooth-camera" -> scene.smoothCamera = boolFlag(parts, 1, file, lineNo);
      case "hurt-time" -> {
        scene.hurtTime = intArg(parts, 1, file, lineNo);
        scene.attackedYaw = parts.length > 2 ? Float.parseFloat(parts[2]) : 0.0F;
      }
      case "fire" -> scene.playerFire = intArg(parts, 1, file, lineNo);
      case "portal-time" -> scene.portalTime = Float.parseFloat(arg(parts, 1, file, lineNo));
      case "sleep" -> {
        scene.sleeping = true;
        scene.sleepX = intArg(parts, 1, file, lineNo);
        scene.sleepY = intArg(parts, 2, file, lineNo);
        scene.sleepZ = intArg(parts, 3, file, lineNo);
        scene.sleepTimer = parts.length > 4 ? Integer.parseInt(parts[4]) : 50;
      }
      case "mouse-gui" -> {
        scene.mouseSet = true;
        scene.mouseGuiX = intArg(parts, 1, file, lineNo);
        scene.mouseGuiY = intArg(parts, 2, file, lineNo);
      }
      case "texture-pack" -> scene.texturePack = arg(parts, 1, file, lineNo);
      case "last-server" -> scene.lastServer = arg(parts, 1, file, lineNo);
      case "chat-msg" -> scene.chatMessages.add(tail(line, file, lineNo));
      case "chat-input" -> scene.chatInput = tail(line, file, lineNo);
      case "record-msg" -> scene.recordMessage = tail(line, file, lineNo);
      case "stats-tab" -> scene.statsTab = arg(parts, 1, file, lineNo);
      case "achievement-toast" -> {
        scene.achievementToast = intArg(parts, 1, file, lineNo);
        scene.achievementToastMs = parts.length > 2 ? Integer.parseInt(parts[2]) : 1500;
      }
      case "probe-before" -> scene.probesBefore.add(tail(line, file, lineNo));
      case "probe" -> scene.probes.add(tail(line, file, lineNo));
      case "probe-after" -> scene.probesAfter.add(tail(line, file, lineNo));
      case "rename-folder" -> scene.renameFolder = arg(parts, 1, file, lineNo);
      case "edit-sign" -> scene.editSignLines = splitSignLines(tail(line, file, lineNo));
      case "dispenser-item" -> scene.dispenserItems.add(new RenderScene.SlotItem(
          intArg(parts, 1, file, lineNo), intArg(parts, 2, file, lineNo),
          intArg(parts, 3, file, lineNo), intArg(parts, 4, file, lineNo)));
      case "seed-save" -> parseSeedSave(scene, line, file, lineNo);
      case "tnt" -> scene.tnts.add(new RenderScene.TntOp(
          dblArg(parts, 1, file, lineNo), dblArg(parts, 2, file, lineNo),
          dblArg(parts, 3, file, lineNo), intArg(parts, 4, file, lineNo)));
      case "falling" -> scene.fallings.add(new RenderScene.FallingOp(
          intArg(parts, 1, file, lineNo), dblArg(parts, 2, file, lineNo),
          dblArg(parts, 3, file, lineNo), dblArg(parts, 4, file, lineNo)));
      case "projectile" -> scene.projectiles.add(new RenderScene.ProjectileOp(
          arg(parts, 1, file, lineNo), dblArg(parts, 2, file, lineNo),
          dblArg(parts, 3, file, lineNo), dblArg(parts, 4, file, lineNo)));
      default -> {
        return false;
      }
    }
    return true;
  }

  private static void parseSeedSave(RenderScene scene, String line, Path file, int lineNo) {
    String[] p = line.split("\\s+", 6);
    String folder = arg(p, 1, file, lineNo);
    long lastPlayed = Long.parseLong(arg(p, 2, file, lineNo));
    long size = Long.parseLong(arg(p, 3, file, lineNo));
    int version = Integer.parseInt(arg(p, 4, file, lineNo));
    String title = arg(p, 5, file, lineNo);
    scene.seedSaves.add(new RenderScene.SeedSaveOp(folder, title, lastPlayed, size, version));
  }

  private static String[] splitSignLines(String textSpec) {
    String[] raw = textSpec.split("\\|", -1);
    String[] out = new String[] {"", "", "", ""};
    for (int i = 0; i < Math.min(4, raw.length); i++) {
      out[i] = raw[i];
    }
    return out;
  }

  private static String tail(String line, Path file, int lineNo) {
    int sp = line.indexOf(' ');
    if (sp < 0) {
      throw new IllegalArgumentException(file + ":" + lineNo + ": missing text argument");
    }
    return line.substring(sp + 1).trim();
  }

  private static boolean boolFlag(String[] p, int idx, Path file, int lineNo) {
    String v = arg(p, idx, file, lineNo);
    if ("1".equals(v) || "true".equals(v) || "on".equals(v)) {
      return true;
    }
    if ("0".equals(v) || "false".equals(v) || "off".equals(v)) {
      return false;
    }
    throw new IllegalArgumentException(file + ":" + lineNo + ": invalid boolean: " + v);
  }

  private static int intArg(String[] p, int idx, Path file, int lineNo) {
    return Integer.parseInt(arg(p, idx, file, lineNo));
  }

  private static double dblArg(String[] p, int idx, Path file, int lineNo) {
    return Double.parseDouble(arg(p, idx, file, lineNo));
  }

  private static String arg(String[] parts, int index, Path file, int lineNo) {
    if (index >= parts.length) {
      throw new IllegalArgumentException(
          file + ":" + lineNo + ": missing argument " + index + " for " + parts[0]);
    }
    return parts[index];
  }
}
