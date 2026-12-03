import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Deterministic UTF-8 LF TSV formatters for {@code era-delta-mod 1},
 * {@code era-delta-aggregate 1}, and public-safe {@code vanilla-era-delta 2}.
 */
final class EraDeltaWriter {
  private EraDeltaWriter() {
  }

  static String formatModReport(List<EraDeltaModels.ModApiRef> rows) {
    StringBuilder sb = new StringBuilder();
    sb.append("# era-delta-mod 1\n");
    sb.append("mod_archive\tsurface\tref_kind\tmc125_class\tmc125_obf_class\tmember\t")
        .append("descriptor\tb173_status\tconcept\tb173_equivalent\thits\tcall_sites\tdetail\n");
    for (EraDeltaModels.ModApiRef r : rows) {
      EraDeltaModels.RefKey k = r.key();
      EraDeltaModels.Classification c = r.classification();
      row(sb,
          r.modArchive(),
          k.surface(),
          k.refKind(),
          k.mc125Class(),
          k.mc125ObfClass(),
          k.member(),
          k.descriptor(),
          c.status(),
          c.concept(),
          c.b173Equivalent(),
          Integer.toString(r.hits()),
          joinSet(r.callSites(), 8),
          c.detail());
    }
    return sb.toString();
  }

  static String formatAggregateReport(List<EraDeltaModels.AggregateApiRef> rows) {
    StringBuilder sb = new StringBuilder();
    sb.append("# era-delta-aggregate 1\n");
    sb.append("rank\tmod_count\ttotal_hits\tsurface\tref_kinds\tmc125_class\t")
        .append("mc125_obf_class\tmember\tdescriptor\tb173_status\tconcept\t")
        .append("b173_equivalent\tmods\tdetail\n");
    for (EraDeltaModels.AggregateApiRef r : rows) {
      EraDeltaModels.Classification c = r.classification();
      row(sb,
          Integer.toString(r.rank()),
          Integer.toString(r.modCount()),
          Integer.toString(r.totalHits()),
          r.surface(),
          String.join(",", r.refKinds()),
          r.mc125Class(),
          r.mc125ObfClass(),
          r.member(),
          r.descriptor(),
          c.status(),
          c.concept(),
          c.b173Equivalent(),
          String.join("; ", r.mods()),
          c.detail());
    }
    return sb.toString();
  }

  /**
   * Version 2 adds {@code correspondence_source}: which matchings map the class to Beta 1.7.3
   * ({@code calamus+retromcp} when both name the same class, {@code calamus} or
   * {@code retromcp} when only one does, {@code conflict} when they differ, {@code -} when none).
   */
  static String formatVanillaDelta(
      List<EraDeltaModels.VanillaClassDelta> rows, Map<String, String> classChecks) {
    StringBuilder sb = new StringBuilder();
    sb.append("# vanilla-era-delta 2\n");
    sb.append("concept\tmc125_class\tmc125_client_obf\tmc125_server_obf\tb173_class\t")
        .append("b173_client_obf\tb173_server_obf\tclass_status\tmembers_total\t")
        .append("same_semantics\tdifferent_equivalent\tnone\tdelta_notes\tcorrespondence_source\n");
    for (EraDeltaModels.VanillaClassDelta r : rows) {
      row(sb,
          r.concept(),
          r.mc125Class(),
          r.mc125ClientObf(),
          r.mc125ServerObf(),
          r.b173Class(),
          r.b173ClientObf(),
          r.b173ServerObf(),
          r.classStatus(),
          Integer.toString(r.membersTotal()),
          Integer.toString(r.sameSemantics()),
          Integer.toString(r.differentEquivalent()),
          Integer.toString(r.noneCount()),
          r.deltaNotes(),
          source(classChecks.get(r.mc125Class())));
    }
    return sb.toString();
  }

  private static String source(String check) {
    if (check == null) throw new IllegalStateException("class without a correspondence check");
    return switch (check) {
      case EraCorrespondence.AGREE -> "calamus+retromcp";
      case EraCorrespondence.CALAMUS_ONLY -> "calamus";
      case EraCorrespondence.RETROMCP_ONLY -> "retromcp";
      case EraCorrespondence.DISAGREE -> "conflict";
      default -> "-";
    };
  }

  private static String joinSet(Set<String> items, int limit) {
    if (items.isEmpty()) return "-";
    String joined = items.stream().limit(limit).collect(Collectors.joining("; "));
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
    String cleaned = value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ').trim();
    return cleaned.isEmpty() ? "-" : cleaned;
  }
}
