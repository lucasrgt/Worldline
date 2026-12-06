import java.util.List;
import java.util.Map;
import java.util.Set;

/** Shared immutable data models for ModScan reports, inventory records, and conflicts. */
final class ScanModels {
  private ScanModels() {
  }

  record ArchiveUnit(
      String archiveId,
      String parentId,
      String displayName,
      String role,
      int installOrder,
      String sha256,
      long bytes,
      Map<String, byte[]> classes,
      Map<String, String> textEntries) {
  }

  record PackConfigFile(
      String packId,
      String entryPath,
      String content) {
  }

  record WalkResult(
      List<ArchiveUnit> archives,
      List<PackConfigFile> packConfigs) {
  }

  record FindingKey(
      String archiveId,
      String displayName,
      String role,
      String callSite,
      String category,
      String severity,
      String target,
      String detail) implements Comparable<FindingKey> {

    @Override
    public int compareTo(FindingKey other) {
      int c = archiveId.compareTo(other.archiveId);
      if (c != 0) return c;
      c = callSite.compareTo(other.callSite);
      if (c != 0) return c;
      c = category.compareTo(other.category);
      if (c != 0) return c;
      c = severity.compareTo(other.severity);
      if (c != 0) return c;
      c = target.compareTo(other.target);
      if (c != 0) return c;
      return detail.compareTo(other.detail);
    }
  }

  record Finding(
      FindingKey key,
      int hits) {
  }

  record IdClaim(
      String archiveId,
      String displayName,
      String ownerMod,
      String kind,
      String name,
      String idValue,
      String source) implements Comparable<IdClaim> {

    @Override
    public int compareTo(IdClaim other) {
      int c = archiveId.compareTo(other.archiveId);
      if (c != 0) return c;
      c = kind.compareTo(other.kind);
      if (c != 0) return c;
      c = idValue.compareTo(other.idValue);
      if (c != 0) return c;
      c = name.compareTo(other.name);
      if (c != 0) return c;
      return source.compareTo(other.source);
    }
  }

  record BytecodeInventory(
      Set<String> modClasses,
      Set<String> blocks,
      Set<String> items,
      Set<String> entities,
      Set<String> tileEntities,
      Set<String> packets,
      Set<String> dependencies,
      Set<String> mixinTargets,
      Set<String> loaderHints,
      List<IdClaim> claims,
      String versionHint) {
  }

  record InventoryRecord(
      String archiveId,
      String displayName,
      String role,
      int installOrder,
      String sha256,
      long bytes,
      int classCount,
      String format,
      String loader,
      String targetVersion,
      String modVersion,
      Set<String> vanillaOverrides,
      Set<String> obfOverrideCandidates,
      Set<String> mixinTargets,
      Set<String> blocks,
      Set<String> items,
      Set<String> entities,
      Set<String> tileEntities,
      Set<String> configFiles,
      List<IdClaim> idClaims,
      Set<String> packets,
      Set<String> dependencies,
      Set<String> allClasses) {
  }

  record ConflictRecord(
      String kind,
      String severity,
      String conflictKey,
      int count,
      List<String> archives,
      String detail) implements Comparable<ConflictRecord> {

    @Override
    public int compareTo(ConflictRecord other) {
      int c = kind.compareTo(other.kind);
      if (c != 0) return c;
      c = severity.compareTo(other.severity);
      if (c != 0) return c;
      c = conflictKey.compareTo(other.conflictKey);
      if (c != 0) return c;
      return detail.compareTo(other.detail);
    }
  }
}
