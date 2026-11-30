import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parses bundled Forge {@code .cfg}, ModLoader {@code .cfg}/{@code .properties}/{@code .props},
 * {@code BTWConfig.txt}, and {@code IDResolverknownIDs.properties} to extract configured and
 * original default block/item/entity IDs.
 */
final class ConfigParser {
  private ConfigParser() {
  }

  static List<ScanModels.IdClaim> parseConfig(
      String archiveId,
      String displayName,
      String entryPath,
      String content) {
    List<ScanModels.IdClaim> out = new ArrayList<>();
    String base = baseName(entryPath);
    if (base.equalsIgnoreCase("IDResolverknownIDs.properties")) {
      parseIdResolver(archiveId, displayName, content, out);
      return out;
    }
    if (base.equalsIgnoreCase("IDResolvermodPriorities.properties")
        || base.equalsIgnoreCase("ModLoader.cfg")
        || base.equalsIgnoreCase("instance.cfg")
        || base.equalsIgnoreCase("alias.properties")
        || base.equalsIgnoreCase("bindings.properties")
        || base.equalsIgnoreCase("itemnames.properties")) {
      return out;
    }
    String ownerMod = stemName(base);
    String section = "";
    for (String rawLine : content.split("\\R")) {
      String line = rawLine.trim();
      if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) {
        continue;
      }
      if (line.endsWith("{")) {
        section = line.substring(0, line.length() - 1).trim().toLowerCase(Locale.ROOT);
        continue;
      }
      if (line.equals("}")) {
        section = "";
        continue;
      }
      int eq = line.indexOf('=');
      if (eq <= 0 || eq >= line.length() - 1) {
        continue;
      }
      String key = line.substring(0, eq).trim();
      String val = line.substring(eq + 1).trim();
      int colon = key.indexOf(':');
      if (colon > 0 && colon < key.length() - 1 && section.isEmpty()) {
        key = key.substring(colon + 1).trim();
      }
      Integer parsed = parseIntOrNull(val);
      if (parsed == null) {
        continue;
      }
      String kind = inferIdKind(key, section, parsed);
      if (kind != null) {
        out.add(new ScanModels.IdClaim(
            archiveId, displayName, ownerMod, kind, key, parsed.toString(),
            "config:" + base));
      }
    }
    return out;
  }

  private static void parseIdResolver(
      String archiveId,
      String displayName,
      String content,
      List<ScanModels.IdClaim> out) {
    for (String rawLine : content.split("\\R")) {
      String line = rawLine.trim();
      if (line.isEmpty() || line.startsWith("#")) {
        continue;
      }
      int eq = line.indexOf('=');
      if (eq <= 0) continue;
      String lhs = line.substring(0, eq).trim();
      String rhs = line.substring(eq + 1).trim();
      String kind;
      if (lhs.startsWith("BlockID.")) {
        kind = "block";
      } else if (lhs.startsWith("ItemID.")) {
        kind = "item";
      } else {
        continue;
      }
      String[] parts = lhs.split("\\|");
      if (parts.length < 3) continue;
      String itemClass = parts[0].substring(lhs.indexOf('.') + 1);
      String modName = parts[1];
      String defaultId = parts[2];
      if (parseIntOrNull(defaultId) != null) {
        out.add(new ScanModels.IdClaim(archiveId, displayName, modName,
            kind, itemClass, defaultId, "idresolver-default"));
      }
      if (parseIntOrNull(rhs) != null) {
        out.add(new ScanModels.IdClaim(archiveId, displayName, modName,
            kind, itemClass, rhs, "idresolver-resolved"));
      }
    }
  }

  static String inferIdKind(String key, String section, int value) {
    if (value <= 0 || value > 32767) {
      return null;
    }
    String lowerKey = key.toLowerCase(Locale.ROOT);
    String lowerSec = section.toLowerCase(Locale.ROOT);
    if (lowerKey.contains("chance") || lowerKey.contains("rate") || lowerKey.contains("limit")
        || lowerKey.contains("max") || lowerKey.contains("min") || lowerKey.contains("delay")
        || lowerKey.contains("time") || lowerKey.contains("radius") || lowerKey.contains("range")
        || lowerKey.contains("size") || lowerKey.contains("speed") || lowerKey.contains("freq")
        || lowerKey.contains("cost") || lowerKey.contains("power") || lowerKey.contains("key")
        || lowerKey.contains("volume") || lowerKey.contains("height")
        || lowerKey.contains("disable") || lowerKey.contains("enable")
        || lowerKey.contains("color") || lowerKey.contains("colour")
        || lowerKey.contains("gui")) {
      return null;
    }
    if (lowerSec.equals("block") || lowerSec.equals("blocks")) {
      return value <= 255 ? "block" : "block";
    }
    if (lowerSec.equals("item") || lowerSec.equals("items")) {
      return "item";
    }
    if (lowerKey.contains("entity") && lowerKey.contains("id")) {
      return "entity";
    }
    if (lowerKey.contains("packet") && lowerKey.contains("id")) {
      return "packet";
    }
    boolean looksLikeId = lowerKey.endsWith("id") || lowerKey.endsWith(".id")
        || lowerKey.startsWith("id") || lowerKey.contains("blockid")
        || lowerKey.contains("itemid") || lowerKey.startsWith("block")
        || lowerKey.startsWith("item") || lowerKey.startsWith("fc");
    if (!looksLikeId) {
      return null;
    }
    if (lowerKey.contains("item") || value >= 256) {
      return "item";
    }
    if (value >= 96 && value <= 255) {
      return "block";
    }
    return null;
  }

  private static Integer parseIntOrNull(String value) {
    try {
      return Integer.parseInt(value);
    } catch (NumberFormatException ignored) {
      return null;
    }
  }

  private static String baseName(String path) {
    int idx = path.lastIndexOf('/');
    return idx >= 0 ? path.substring(idx + 1) : path;
  }

  private static String stemName(String file) {
    int dot = file.lastIndexOf('.');
    return dot > 0 ? file.substring(0, dot) : file;
  }
}
