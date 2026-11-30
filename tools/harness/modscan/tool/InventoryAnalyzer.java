import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Builds {@code mod-inventory 1} records from walked archives, {@link VanillaBaseline},
 * metadata manifests ({@code fabric.mod.json}, {@code mcmod.info}), bytecode extraction, and
 * bundled modpack config files.
 */
final class InventoryAnalyzer {
  private InventoryAnalyzer() {
  }

  static List<ScanModels.InventoryRecord> analyze(
      ScanModels.WalkResult walk, VanillaBaseline baseline) {
    List<ScanModels.InventoryRecord> records = new ArrayList<>();
    for (ScanModels.ArchiveUnit unit : walk.archives()) {
      records.add(analyzeUnit(unit, baseline));
    }
    attachPackConfigs(records, walk.packConfigs());
    return records;
  }

  private static ScanModels.InventoryRecord analyzeUnit(
      ScanModels.ArchiveUnit unit, VanillaBaseline baseline) {
    ScanModels.BytecodeInventory bc = BytecodeExtractor.extract(unit, baseline);
    ManifestInfo manifest = parseManifests(unit);
    boolean is125 = bc.loaderHints().contains("ModLoader-1.2.5")
        || bc.loaderHints().contains("Forge-1.2.5")
        || "1.2.5".equals(manifest.mcVersion());
    Set<String> allClasses = new TreeSet<>();
    Set<String> vanillaOverrides = new TreeSet<>();
    Set<String> obfCandidates = new TreeSet<>();

    for (String entry : unit.classes().keySet()) {
      String internal = entry.substring(0, entry.length() - 6);
      allClasses.add(internal);
      if (!is125) {
        boolean inClient = baseline.clientClasses.contains(internal);
        boolean inServer = baseline.serverClasses.contains(internal);
        if (inClient || inServer) {
          String side = inClient && inServer ? "both" : (inClient ? "client" : "server");
          vanillaOverrides.add(internal + "(" + side + ")");
          continue;
        }
      }
      if (looksLikeObfuscatedVanilla(internal)) {
        obfCandidates.add(internal);
      }
    }

    Set<String> deps = new TreeSet<>(bc.dependencies());
    deps.addAll(manifest.dependencies());
    Set<String> mixinTargets = new TreeSet<>(bc.mixinTargets());
    mixinTargets.addAll(manifest.mixinClasses());

    Set<String> configFiles = new TreeSet<>();
    List<ScanModels.IdClaim> claims = new ArrayList<>(bc.claims());
    for (Map.Entry<String, String> entry : unit.textEntries().entrySet()) {
      String lower = entry.getKey().toLowerCase(Locale.ROOT);
      if (lower.endsWith(".cfg") || lower.endsWith(".properties") || lower.endsWith(".props")
          || lower.endsWith("btwconfig.txt")) {
        configFiles.add(entry.getKey());
        claims.addAll(ConfigParser.parseConfig(
            unit.archiveId(), unit.displayName(), entry.getKey(), entry.getValue()));
      }
    }

    FormatInfo fmt = classifyFormat(unit, manifest, bc, vanillaOverrides);
    String modVersion = !manifest.version().isEmpty() ? manifest.version()
        : (!bc.versionHint().isEmpty() ? bc.versionHint() : "-");
    String targetVersion = !manifest.mcVersion().isEmpty() ? manifest.mcVersion() : fmt.mcVersion();
    Collections.sort(claims);

    return new ScanModels.InventoryRecord(
        unit.archiveId(), unit.displayName(), unit.role(), unit.installOrder(),
        unit.sha256(), unit.bytes(), unit.classes().size(),
        fmt.format(), fmt.loader(), targetVersion, modVersion,
        vanillaOverrides, obfCandidates, mixinTargets,
        bc.blocks(), bc.items(), bc.entities(), bc.tileEntities(),
        configFiles, claims, bc.packets(), deps, allClasses);
  }

  private static ManifestInfo parseManifests(ScanModels.ArchiveUnit unit) {
    String kind = "";
    String version = "";
    String mcVersion = "";
    Set<String> deps = new TreeSet<>();
    Set<String> mixins = new TreeSet<>();

    String fabricJson = unit.textEntries().get("fabric.mod.json");
    if (fabricJson != null) {
      Map<String, Object> root = JsonLite.asObject(JsonLite.parse(fabricJson));
      if (root != null) {
        kind = "fabric";
        String ver = JsonLite.asString(root.get("version"));
        if (ver != null) version = ver;
        Map<String, Object> depMap = JsonLite.asObject(root.get("depends"));
        if (depMap != null) {
          for (Map.Entry<String, Object> e : depMap.entrySet()) {
            if ("minecraft".equals(e.getKey())) mcVersion = String.valueOf(e.getValue());
            else {
              deps.add(e.getKey() + ":" + e.getValue());
              if ("stationapi".equals(e.getKey())) kind = "stationapi";
            }
          }
        }
        Map<String, Object> ep = JsonLite.asObject(root.get("entrypoints"));
        if (ep != null && ep.keySet().stream().anyMatch(k -> k.startsWith("stationapi:"))) {
          kind = "stationapi";
        }
        if ("fabric".equals(kind)
            && unit.displayName().toLowerCase(Locale.ROOT).startsWith("station")) {
          kind = "stationapi";
        }
      }
    }

    String mcmod = unit.textEntries().get("mcmod.info");
    if (mcmod != null) {
      Object parsed = JsonLite.parse(mcmod);
      List<Object> arr = JsonLite.asArray(parsed);
      Map<String, Object> first = arr != null && !arr.isEmpty()
          ? JsonLite.asObject(arr.get(0)) : JsonLite.asObject(parsed);
      if (first != null) {
        if (kind.isEmpty()) kind = "forge-mcmod";
        String ver = JsonLite.asString(first.get("version"));
        String mcv = JsonLite.asString(first.get("mcversion"));
        if (ver != null && !ver.isEmpty()) version = ver;
        if (mcv != null && !mcv.isEmpty()) mcVersion = mcv;
        List<Object> depList = JsonLite.asArray(first.get("dependencies"));
        if (depList != null) {
          for (Object d : depList) {
            if (d != null && !d.toString().isBlank()) deps.add(d.toString());
          }
        }
      }
    }

    for (Map.Entry<String, String> entry : unit.textEntries().entrySet()) {
      if (!entry.getKey().endsWith("mixins.json")) continue;
      Map<String, Object> root = JsonLite.asObject(JsonLite.parse(entry.getValue()));
      if (root == null) continue;
      String pkg = JsonLite.asString(root.get("package"));
      for (String key : List.of("mixins", "client", "server")) {
        List<Object> list = JsonLite.asArray(root.get(key));
        if (list == null) continue;
        for (Object item : list) {
          if (item != null) {
            mixins.add("mixin-class:" + (pkg != null ? pkg.replace('.', '/') + "/" : "")
                + item.toString().replace('.', '/'));
          }
        }
      }
    }
    return new ManifestInfo(kind, version, mcVersion, deps, mixins);
  }

  private static FormatInfo classifyFormat(
      ScanModels.ArchiveUnit unit, ManifestInfo manifest,
      ScanModels.BytecodeInventory bc, Set<String> vanillaOverrides) {
    if (unit.role().equals("resource-pack") || unit.role().equals("asset-patch")) {
      return new FormatInfo(unit.role(), "none", "-");
    }
    if (unit.role().equals("runtime-lib") || unit.role().equals("bundled-lib")) {
      return new FormatInfo(unit.role(), "library", "-");
    }
    if (unit.role().equals("agent")) {
      return new FormatInfo("java-agent", "instrumentation", "b1.7.3");
    }
    if ("stationapi".equals(manifest.kind())) {
      String fmt = unit.classes().isEmpty() ? "stationapi-bundle" : "stationapi";
      return new FormatInfo(fmt, "Fabric/Babric+StationAPI", "b1.7.3");
    }
    if ("fabric".equals(manifest.kind())) {
      return new FormatInfo("fabric", "Fabric/Babric", "b1.7.3");
    }
    boolean is125 = bc.loaderHints().contains("ModLoader-1.2.5")
        || bc.loaderHints().contains("Forge-1.2.5")
        || "1.2.5".equals(manifest.mcVersion());
    String mcVer = is125 ? "1.2.5" : "b1.7.3";
    boolean hasForge = bc.loaderHints().contains("Forge") || bc.loaderHints().contains("Forge-1.2.5")
        || "forge-mcmod".equals(manifest.kind());
    boolean hasMp = bc.loaderHints().contains("ModLoaderMp");
    boolean hasModClass = !bc.modClasses().isEmpty();
    String loader = hasForge ? (hasMp ? "ModLoader+ModLoaderMp+Forge" : "ModLoader+Forge")
        : (hasMp ? "ModLoader+ModLoaderMp"
            : (hasModClass || bc.loaderHints().contains("ModLoader-b1.7.3")
                || bc.loaderHints().contains("ModLoader-1.2.5") ? "ModLoader" : "jar-patch"));
    if (!vanillaOverrides.isEmpty()) {
      return new FormatInfo(hasModClass ? "jar-mod+modloader" : "jar-mod", loader, mcVer);
    }
    if (hasForge) return new FormatInfo("forge", loader, mcVer);
    if (hasModClass) return new FormatInfo("modloader", loader, mcVer);
    return new FormatInfo(unit.role().equals("jar-mod") ? "jar-mod" : "mod-library", loader, mcVer);
  }

  private static void attachPackConfigs(
      List<ScanModels.InventoryRecord> records, List<ScanModels.PackConfigFile> packConfigs) {
    if (packConfigs.isEmpty()) return;
    List<ScanModels.IdClaim> allPackClaims = new ArrayList<>();
    for (ScanModels.PackConfigFile cfg : packConfigs) {
      allPackClaims.addAll(ConfigParser.parseConfig(
          cfg.packId() + "!" + cfg.entryPath(), cfg.entryPath(), cfg.entryPath(), cfg.content()));
    }
    for (ScanModels.InventoryRecord rec : records) {
      String normDisp = normalizeKey(rec.displayName());
      for (ScanModels.PackConfigFile cfg : packConfigs) {
        String base = cfg.entryPath().substring(cfg.entryPath().lastIndexOf('/') + 1);
        String stem = normalizeKey(base.replaceFirst("\\.[^.]+$", "").replaceFirst("^mod_", ""));
        if (stem.length() >= 4 && !stem.equals("modloader") && !stem.startsWith("idresolver")
            && normDisp.contains(stem)) {
          rec.configFiles().add(cfg.entryPath());
        }
      }
    }
    if (!allPackClaims.isEmpty()) {
      Set<String> files = new TreeSet<>();
      for (ScanModels.PackConfigFile cfg : packConfigs) files.add(cfg.entryPath());
      Collections.sort(allPackClaims);
      records.add(new ScanModels.InventoryRecord(
          packConfigs.get(0).packId() + "!__pack_configs__",
          "Pack Bundled Configs & IDResolver", "pack-config", 0, "-", 0L, 0,
          "pack-config", "ModLoader+Forge+IDResolver", "b1.7.3", "-",
          Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(),
          files, allPackClaims, Set.of(), Set.of(), Set.of()));
    }
  }

  private static boolean looksLikeObfuscatedVanilla(String internal) {
    if (internal.startsWith("net/minecraft/client/") || internal.startsWith("net/minecraft/server/")) {
      return true;
    }
    if (internal.contains("/")) return false;
    String base = internal.contains("$") ? internal.substring(0, internal.indexOf('$')) : internal;
    return base.length() >= 1 && base.length() <= 3 && base.matches("[a-z]+");
  }

  private static String normalizeKey(String raw) {
    return raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
  }

  private record ManifestInfo(
      String kind, String version, String mcVersion,
      Set<String> dependencies, Set<String> mixinClasses) {
  }

  private record FormatInfo(String format, String loader, String mcVersion) {
  }
}
