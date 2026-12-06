import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Computes deterministic cross-mod conflicts: shared vanilla class overrides, duplicate non-vanilla
 * class collisions, overlapping StationAPI Mixin targets, and duplicate default/configured block,
 * item, entity, and packet IDs or channels.
 */
final class ConflictAnalyzer {
  private ConflictAnalyzer() {
  }

  static List<ScanModels.ConflictRecord> analyze(List<ScanModels.InventoryRecord> records) {
    List<ScanModels.ConflictRecord> out = new ArrayList<>();
    addVanillaOverrideConflicts(records, out);
    addClassCollisions(records, out);
    addMixinTargetConflicts(records, out);
    addIdClaimConflicts(records, out);
    Collections.sort(out);
    return out;
  }

  private static void addVanillaOverrideConflicts(
      List<ScanModels.InventoryRecord> records,
      List<ScanModels.ConflictRecord> out) {
    Map<String, List<ScanModels.InventoryRecord>> byClass = new TreeMap<>();
    for (ScanModels.InventoryRecord rec : records) {
      if (isLibraryRole(rec.role())) continue;
      for (String ov : rec.vanillaOverrides()) {
        byClass.computeIfAbsent(ov, ignored -> new ArrayList<>()).add(rec);
      }
    }
    for (Map.Entry<String, List<ScanModels.InventoryRecord>> entry : byClass.entrySet()) {
      List<ScanModels.InventoryRecord> mods = entry.getValue();
      if (mods.size() < 2) continue;
      mods.sort(Comparator.comparingInt(ConflictAnalyzer::orderKey)
          .thenComparing(ScanModels.InventoryRecord::archiveId));
      List<String> names = mods.stream().map(ConflictAnalyzer::label).toList();
      String winner = label(mods.get(mods.size() - 1));
      out.add(new ScanModels.ConflictRecord(
          "VANILLA_CLASS_OVERRIDE", "HIGH", entry.getKey(), mods.size(), names,
          "last-writer-wins=" + winner));
    }
  }

  private static void addClassCollisions(
      List<ScanModels.InventoryRecord> records,
      List<ScanModels.ConflictRecord> out) {
    Map<String, List<ScanModels.InventoryRecord>> byClass = new TreeMap<>();
    for (ScanModels.InventoryRecord rec : records) {
      if (isLibraryRole(rec.role())) continue;
      Set<String> vanillaPlain = new TreeSet<>();
      for (String ov : rec.vanillaOverrides()) {
        int p = ov.indexOf('(');
        vanillaPlain.add(p > 0 ? ov.substring(0, p) : ov);
      }
      for (String cls : rec.allClasses()) {
        if (!vanillaPlain.contains(cls)) {
          byClass.computeIfAbsent(cls, ignored -> new ArrayList<>()).add(rec);
        }
      }
    }
    Map<String, Set<String>> groupedByModSet = new TreeMap<>();
    for (Map.Entry<String, List<ScanModels.InventoryRecord>> entry : byClass.entrySet()) {
      List<ScanModels.InventoryRecord> mods = entry.getValue();
      if (mods.size() < 2) continue;
      mods.sort(Comparator.comparingInt(ConflictAnalyzer::orderKey)
          .thenComparing(ScanModels.InventoryRecord::archiveId));
      String key = String.join("|", mods.stream().map(ConflictAnalyzer::label).toList());
      groupedByModSet.computeIfAbsent(key, ignored -> new TreeSet<>()).add(entry.getKey());
    }
    for (Map.Entry<String, Set<String>> entry : groupedByModSet.entrySet()) {
      List<String> mods = List.of(entry.getKey().split("\\|"));
      Set<String> classes = entry.getValue();
      String sample = classes.stream().limit(5).reduce((a, b) -> a + "," + b).orElse("");
      String extra = classes.size() > 5 ? " (+" + (classes.size() - 5) + " more)" : "";
      String sev = sample.contains("/api/") ? "MEDIUM" : "HIGH";
      out.add(new ScanModels.ConflictRecord(
          "NON_VANILLA_CLASS_COLLISION", sev, classes.size() + " classes", mods.size(), mods,
          "classes=" + sample + extra));
    }
  }

  private static void addMixinTargetConflicts(
      List<ScanModels.InventoryRecord> records,
      List<ScanModels.ConflictRecord> out) {
    Map<String, Set<String>> byTarget = new TreeMap<>();
    for (ScanModels.InventoryRecord rec : records) {
      if (isLibraryRole(rec.role())) continue;
      for (String target : rec.mixinTargets()) {
        if (target.startsWith("mixin-class:")) continue;
        byTarget.computeIfAbsent(target, ignored -> new TreeSet<>()).add(label(rec));
      }
    }
    for (Map.Entry<String, Set<String>> entry : byTarget.entrySet()) {
      if (entry.getValue().size() < 2) continue;
      out.add(new ScanModels.ConflictRecord(
          "MIXIN_TARGET_OVERLAP", "MEDIUM", entry.getKey(), entry.getValue().size(),
          new ArrayList<>(entry.getValue()), "shared-@Mixin-target"));
    }
  }

  private static void addIdClaimConflicts(
      List<ScanModels.InventoryRecord> records,
      List<ScanModels.ConflictRecord> out) {
    Map<String, List<ScanModels.IdClaim>> defaultClaims = new TreeMap<>();
    Map<String, List<ScanModels.IdClaim>> configClaims = new TreeMap<>();
    Map<String, List<ScanModels.IdClaim>> resolvedClaims = new TreeMap<>();
    for (ScanModels.InventoryRecord rec : records) {
      if (isLibraryRole(rec.role())) continue;
      for (ScanModels.IdClaim claim : rec.idClaims()) {
        String key = claim.kind() + ":" + claim.idValue();
        if (claim.source().equals("idresolver-resolved")) {
          resolvedClaims.computeIfAbsent(key, ignored -> new ArrayList<>()).add(claim);
        } else if (claim.source().startsWith("config:")) {
          configClaims.computeIfAbsent(key, ignored -> new ArrayList<>()).add(claim);
        } else {
          defaultClaims.computeIfAbsent(key, ignored -> new ArrayList<>()).add(claim);
        }
      }
    }
    emitClaimConflicts("DEFAULT_ID_CONFLICT", "MEDIUM", defaultClaims, out);
    emitClaimConflicts("CONFIG_ID_CONFLICT", "HIGH", configClaims, out);
    emitClaimConflicts("RESOLVED_ID_CONFLICT", "HIGH", resolvedClaims, out);
  }

  private static void emitClaimConflicts(
      String conflictKind,
      String severity,
      Map<String, List<ScanModels.IdClaim>> byId,
      List<ScanModels.ConflictRecord> out) {
    for (Map.Entry<String, List<ScanModels.IdClaim>> entry : byId.entrySet()) {
      Map<String, Set<String>> owners = new TreeMap<>();
      for (ScanModels.IdClaim claim : entry.getValue()) {
        String owner = normalizeOwner(claim.ownerMod());
        owners.computeIfAbsent(owner, ignored -> new TreeSet<>())
            .add(claim.name() + "[" + claim.source() + "]");
      }
      if (owners.size() < 2) continue;
      List<String> modList = new ArrayList<>(owners.keySet());
      Set<String> details = new LinkedHashSet<>();
      for (Map.Entry<String, Set<String>> oe : owners.entrySet()) {
        details.add(oe.getKey() + "=" + String.join(",", oe.getValue()));
      }
      out.add(new ScanModels.ConflictRecord(
          conflictKind, severity, entry.getKey(), modList.size(), modList,
          String.join("; ", details)));
    }
  }

  private static boolean isLibraryRole(String role) {
    return "runtime-lib".equals(role) || "bundled-lib".equals(role)
        || "resource-pack".equals(role);
  }

  private static int orderKey(ScanModels.InventoryRecord rec) {
    return rec.installOrder() >= 0 ? rec.installOrder() : 100000;
  }

  private static String label(ScanModels.InventoryRecord rec) {
    if (rec.installOrder() >= 0) {
      return "#" + rec.installOrder() + ":" + rec.displayName();
    }
    return rec.displayName();
  }

  private static String normalizeOwner(String raw) {
    String s = raw.replaceFirst("^mod_", "");
    int slash = s.lastIndexOf('/');
    return slash >= 0 ? s.substring(slash + 1) : s;
  }
}
