import java.util.Map;
import java.util.Set;

/**
 * Archive-role predicates for the Beta 1.7.3 mod-surface corpus: StationAPI shells, loader and
 * loader-API archives, and runtime-library-only archives.
 */
final class ModSurfaceB173ArchiveRoles {
  private ModSurfaceB173ArchiveRoles() {
  }

  static boolean isStationApiShell(String lower, ZipReader.ZipContents contents) {
    if (lower.startsWith("stationapi-")) {
      return true;
    }
    String fj = contents.textEntries().get("fabric.mod.json");
    if (fj != null) {
      Map<?, ?> root = JsonLite.asObject(JsonLite.parse(fj));
      String id = root == null ? null : JsonLite.asString(root.get("id"));
      return "stationapi".equals(id) || "fabricloader".equals(id);
    }
    return false;
  }

  static boolean isLoaderArchive(String lower, ZipReader.ZipContents contents) {
    if (lower.startsWith("modloader") || lower.startsWith("minecraftforge")
        || lower.startsWith("audiomod") || lower.startsWith("shockahpi")
        || lower.startsWith("playerapi") || lower.startsWith("guiapi")
        || lower.contains("overrideapi") || lower.startsWith("id resolver")
        || lower.startsWith("forgesapimp_") || lower.startsWith("fabric-loader")
        || lower.startsWith("sponge-mixin") || lower.startsWith("babric-loom")
        || lower.contains("toolbase.class-sapi")) {
      return true;
    }
    String manifest = contents.textEntries().get("META-INF/MANIFEST.MF");
    return manifest != null && manifest.contains("Premain-Class:");
  }

  static boolean isRuntimeLibOnly(Set<String> classEntries) {
    for (String entry : classEntries) {
      if (!entry.startsWith("org/objectweb/asm/") && !entry.startsWith("org/apache/logging/")
          && !entry.startsWith("org/slf4j/") && !entry.startsWith("com/google/")
          && !entry.startsWith("org/apache/commons/") && !entry.startsWith("org/spongepowered/")
          && !entry.startsWith("net/fabricmc/") && !entry.startsWith("de/matthiasmann/twl/")
          && !entry.startsWith("org/simpleyaml/") && !entry.startsWith("com/sk89q/")
          && !entry.startsWith("META-INF/")) {
        return false;
      }
    }
    return true;
  }
}
