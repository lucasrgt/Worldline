import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Deterministically walks archives (JAR/ZIP) and directories, recursively descending into nested
 * JARs/ZIPs (MultiMC packs, Fabric Jar-in-Jar {@code META-INF/jars/*.jar}) while resolving
 * MultiMC jarmod display names and install order from {@code mmc-pack.json} and {@code patches/}.
 */
final class ArchiveWalker {
  private static final int MAX_DEPTH = 6;

  private ArchiveWalker() {
  }

  static ScanModels.WalkResult walk(List<Path> inputs, boolean skipLibs) throws Exception {
    List<Path> files = collectInputFiles(inputs);
    List<ScanModels.ArchiveUnit> archives = new ArrayList<>();
    List<ScanModels.PackConfigFile> packConfigs = new ArrayList<>();
    for (Path file : files) {
      String id = file.getFileName().toString();
      byte[] raw = Files.readAllBytes(file);
      ZipReader.ZipContents contents = ZipReader.readFile(file, true);
      walkContents(id, "", id, -1, raw, contents, 0, archives, packConfigs);
    }
    archives.sort(Comparator.comparing(ScanModels.ArchiveUnit::archiveId));
    packConfigs.sort(Comparator.comparing(ScanModels.PackConfigFile::packId)
        .thenComparing(ScanModels.PackConfigFile::entryPath));
    if (skipLibs) {
      archives = archives.stream()
          .filter(unit -> !unit.role().equals("runtime-lib")
              && !unit.role().equals("bundled-lib")
              && !unit.role().equals("resource-pack"))
          .toList();
    }
    return new ScanModels.WalkResult(archives, packConfigs);
  }

  private static List<Path> collectInputFiles(List<Path> inputs) throws IOException {
    List<Path> out = new ArrayList<>();
    for (Path input : inputs) {
      Path norm = input.toAbsolutePath().normalize();
      if (Files.isDirectory(norm)) {
        try (Stream<Path> stream = Files.walk(norm)) {
          stream.filter(Files::isRegularFile)
              .filter(path -> ZipReader.isArchiveName(path.getFileName().toString()))
              .sorted()
              .forEach(out::add);
        }
      } else if (Files.isRegularFile(norm) && ZipReader.isArchiveName(norm.getFileName().toString())) {
        out.add(norm);
      } else {
        throw new IllegalArgumentException("not a readable archive or directory: " + input);
      }
    }
    out.sort(Comparator.comparing(path -> path.getFileName().toString() + "\0" + path));
    return out;
  }

  private static void walkContents(
      String archiveId,
      String parentId,
      String displayName,
      int installOrder,
      byte[] raw,
      ZipReader.ZipContents contents,
      int depth,
      List<ScanModels.ArchiveUnit> archives,
      List<ScanModels.PackConfigFile> packConfigs) throws Exception {
    String sha256 = HexDigest.sha256Hex(raw);
    Map<String, MmcMeta> mmcMeta = extractMmcMetadata(contents.textEntries());
    boolean isModpack = !mmcMeta.isEmpty() || containsModpackLayout(contents.nestedArchives());
    if (isModpack) {
      for (Map.Entry<String, String> entry : contents.textEntries().entrySet()) {
        if (isConfigPath(entry.getKey())) {
          packConfigs.add(new ScanModels.PackConfigFile(
              archiveId, stripPackRoot(entry.getKey(), true), entry.getValue()));
        }
      }
    }

    String role = classifyRole(archiveId, displayName, contents, isModpack);
    if (!isModpack || !contents.classes().isEmpty()) {
      archives.add(new ScanModels.ArchiveUnit(
          archiveId, parentId, displayName, role, installOrder, sha256, raw.length,
          contents.classes(), contents.textEntries()));
    }

    for (Map.Entry<String, byte[]> nested : contents.nestedArchives().entrySet()) {
      String entryName = nested.getKey();
      String childId = archiveId + "!" + stripPackRoot(entryName, isModpack);
      MmcMeta meta = findMmcMeta(entryName, mmcMeta);
      String childName = meta != null ? meta.displayName() : baseName(entryName);
      int childOrder = meta != null ? meta.order() : -1;
      ZipReader.ZipContents childContents = ZipReader.readBytes(
          nested.getValue(), depth + 1 < MAX_DEPTH);
      walkContents(childId, archiveId, childName, childOrder, nested.getValue(),
          childContents, depth + 1, archives, packConfigs);
    }
  }

  private static Map<String, MmcMeta> extractMmcMetadata(Map<String, String> textEntries) {
    Map<String, MmcMeta> out = new LinkedHashMap<>();
    String mmcJson = null;
    for (Map.Entry<String, String> entry : textEntries.entrySet()) {
      if (entry.getKey().endsWith("mmc-pack.json")) {
        mmcJson = entry.getValue();
        break;
      }
    }
    Map<String, Integer> uidOrder = new LinkedHashMap<>();
    Map<String, String> uidName = new LinkedHashMap<>();
    if (mmcJson != null) {
      Map<String, Object> root = JsonLite.asObject(JsonLite.parse(mmcJson));
      List<Object> components = root == null ? null : JsonLite.asArray(root.get("components"));
      if (components != null) {
        int order = 1;
        for (Object item : components) {
          Map<String, Object> comp = JsonLite.asObject(item);
          if (comp == null) continue;
          String uid = JsonLite.asString(comp.get("uid"));
          String name = JsonLite.asString(comp.get("cachedName"));
          if (uid != null && uid.startsWith("org.multimc.jarmod.")) {
            uidOrder.put(uid, order++);
            if (name != null) uidName.put(uid, name);
          }
        }
      }
    }
    for (Map.Entry<String, String> entry : textEntries.entrySet()) {
      if (!entry.getKey().contains("patches/") || !entry.getKey().endsWith(".json")) continue;
      Map<String, Object> patch = JsonLite.asObject(JsonLite.parse(entry.getValue()));
      List<Object> jarMods = patch == null ? null : JsonLite.asArray(patch.get("jarMods"));
      if (jarMods == null || jarMods.isEmpty()) continue;
      Map<String, Object> first = JsonLite.asObject(jarMods.get(0));
      if (first == null) continue;
      String uid = JsonLite.asString(patch.get("uid"));
      String file = JsonLite.asString(first.get("MMC-filename"));
      String disp = JsonLite.asString(first.get("MMC-displayname"));
      if (disp == null && uid != null) disp = uidName.get(uid);
      if (file != null && disp != null) {
        int ord = uid != null ? uidOrder.getOrDefault(uid, 9999) : 9999;
        out.put(file, new MmcMeta(disp, ord));
      }
    }
    return out;
  }

  private static MmcMeta findMmcMeta(String entryName, Map<String, MmcMeta> mmcMeta) {
    if (mmcMeta.isEmpty() || !entryName.contains("jarmods/")) return null;
    return mmcMeta.get(baseName(entryName));
  }

  private static String classifyRole(
      String archiveId,
      String displayName,
      ZipReader.ZipContents contents,
      boolean isModpack) {
    if (isModpack) return "modpack";
    String lowerId = archiveId.toLowerCase(Locale.ROOT);
    String lowerName = displayName.toLowerCase(Locale.ROOT);
    if (lowerId.contains("/shaderpacks/") || lowerId.contains("/texturepacks/")) {
      return "resource-pack";
    }
    if (lowerName.startsWith("stationapi-")) return "loader";
    if (contents.classes().isEmpty()) {
      return lowerId.contains("!jarmods/") ? "asset-patch" : "resource-pack";
    }
    if (lowerId.contains("/libraries/") || lowerId.endsWith("/lwjgl.jar")
        || lowerId.endsWith("/lwjgl_util.jar") || lowerId.endsWith("/jinput.jar")) {
      return "runtime-lib";
    }
    if (lowerId.contains("!meta-inf/jars/")) {
      if (lowerName.startsWith("station-") || lowerName.startsWith("unsafeevents")
          || lowerName.startsWith("spasm-")) {
        return "loader-module";
      }
      return "bundled-lib";
    }
    String manifest = contents.textEntries().get("META-INF/MANIFEST.MF");
    if (lowerId.contains("/agent/") || lowerName.contains("jarmod-agent")
        || lowerName.contains("legacyfix")
        || (manifest != null && manifest.contains("Premain-Class:"))) {
      return "agent";
    }
    if (lowerId.contains("!jarmods/")) {
      return isLoaderName(lowerName) ? "loader" : "jar-mod";
    }
    return "mod";
  }

  private static boolean isLoaderName(String lower) {
    return lower.startsWith("modloader") || lower.startsWith("minecraftforge")
        || lower.startsWith("audiomod") || lower.startsWith("shockahpi")
        || lower.startsWith("playerapi") || lower.startsWith("guiapi")
        || lower.startsWith("overrideapi") || lower.startsWith("id resolver")
        || lower.startsWith("forgesapimp");
  }

  private static boolean containsModpackLayout(Map<String, byte[]> nested) {
    for (String key : nested.keySet()) {
      if (key.contains("jarmods/") || key.contains(".minecraft/mods/")) return true;
    }
    return false;
  }

  private static String stripPackRoot(String entryName, boolean isModpack) {
    if (!isModpack) return entryName;
    int idx = entryName.indexOf('/');
    if (idx > 0 && (entryName.contains("/jarmods/") || entryName.contains("/.minecraft/"))) {
      return entryName.substring(idx + 1);
    }
    return entryName;
  }

  private static boolean isConfigPath(String name) {
    String lower = name.toLowerCase(Locale.ROOT);
    if (lower.contains("/mod menu/") || lower.endsWith(".json")) return false;
    return lower.endsWith(".cfg") || lower.endsWith(".properties")
        || lower.endsWith(".props") || lower.endsWith("btwconfig.txt");
  }

  private static String baseName(String path) {
    int slash = path.lastIndexOf('/');
    return slash >= 0 ? path.substring(slash + 1) : path;
  }

  private record MmcMeta(String displayName, int order) {
  }
}
