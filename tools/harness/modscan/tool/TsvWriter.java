import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Deterministic UTF-8 LF TSV formatters for {@code modscan-report 1}, {@code mod-inventory 1},
 * and {@code mod-conflicts 1}.
 */
final class TsvWriter {
  private TsvWriter() {
  }

  static String formatScanReport(List<ScanModels.Finding> findings) {
    StringBuilder sb = new StringBuilder();
    sb.append("# modscan-report 1\n");
    sb.append("archive\tdisplay_name\trole\tcall_site\tcategory\tseverity\ttarget\thits\tdetail\n");
    for (ScanModels.Finding f : findings) {
      ScanModels.FindingKey k = f.key();
      row(sb, k.archiveId(), k.displayName(), k.role(), k.callSite(),
          k.category(), k.severity(), k.target(), Integer.toString(f.hits()), k.detail());
    }
    return sb.toString();
  }

  static String formatInventoryReport(List<ScanModels.InventoryRecord> records) {
    StringBuilder sb = new StringBuilder();
    sb.append("# mod-inventory 1\n");
    sb.append("archive\tdisplay_name\trole\torder\tsha256\tbytes\tclasses\tformat\tloader\t")
        .append("target_version\tmod_version\tvanilla_overrides_count\tvanilla_overrides\t")
        .append("mixin_targets_count\tmixin_targets\tblocks_count\titems_count\t")
        .append("entities_count\ttile_entities_count\tconfigs\tid_claims_count\t")
        .append("packets\tdependencies\n");
    for (ScanModels.InventoryRecord r : records) {
      Set<String> realMixins = r.mixinTargets().stream()
          .filter(s -> !s.startsWith("mixin-class:"))
          .collect(Collectors.toCollection(java.util.TreeSet::new));
      row(sb,
          r.archiveId(),
          r.displayName(),
          r.role(),
          r.installOrder() >= 0 ? Integer.toString(r.installOrder()) : "-",
          r.sha256(),
          Long.toString(r.bytes()),
          Integer.toString(r.classCount()),
          r.format(),
          r.loader(),
          r.targetVersion(),
          r.modVersion(),
          Integer.toString(r.vanillaOverrides().size()),
          joinSet(r.vanillaOverrides(), 24),
          Integer.toString(realMixins.size()),
          joinSet(realMixins, 24),
          Integer.toString(r.blocks().size()),
          Integer.toString(r.items().size()),
          Integer.toString(r.entities().size()),
          Integer.toString(r.tileEntities().size()),
          joinSet(r.configFiles(), 12),
          Integer.toString(r.idClaims().size()),
          joinSet(r.packets(), 16),
          joinSet(r.dependencies(), 20));
    }
    return sb.toString();
  }

  static String formatConflictsReport(List<ScanModels.ConflictRecord> conflicts) {
    StringBuilder sb = new StringBuilder();
    sb.append("# mod-conflicts 1\n");
    sb.append("kind\tseverity\tconflict_key\tmod_count\tarchives\tdetail\n");
    for (ScanModels.ConflictRecord c : conflicts) {
      row(sb,
          c.kind(),
          c.severity(),
          c.conflictKey(),
          Integer.toString(c.count()),
          String.join("; ", c.archives()),
          c.detail());
    }
    return sb.toString();
  }

  static void emit(Path outPath, String text) throws IOException {
    if (outPath == null) {
      System.out.print(text);
      return;
    }
    Path parent = outPath.toAbsolutePath().normalize().getParent();
    if (parent != null) {
      Files.createDirectories(parent);
    }
    Files.writeString(outPath, text, StandardCharsets.UTF_8);
  }

  private static String joinSet(Set<String> items, int limit) {
    if (items.isEmpty()) return "-";
    String joined = items.stream().limit(limit).collect(Collectors.joining(", "));
    if (items.size() > limit) {
      return joined + " (+" + (items.size() - limit) + " more)";
    }
    return joined;
  }

  private static void row(StringBuilder sb, String... cols) {
    for (int i = 0; i < cols.length; i++) {
      if (i > 0) sb.append('\t');
      sb.append(clean(cols[i]));
    }
    sb.append('\n');
  }

  private static String clean(String value) {
    if (value == null || value.isEmpty()) return "-";
    String sanitized = value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ').trim();
    return sanitized.isEmpty() ? "-" : sanitized;
  }
}
