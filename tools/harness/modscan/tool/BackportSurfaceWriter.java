import java.io.IOException;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Deterministic TSV formatter for the public vanilla-only {@code backport-surface 1} ledger and
 * detailed per-mod breakdowns under {@code local/reports/}.
 */
final class BackportSurfaceWriter {
  private static final List<String> CLASSIFICATIONS = List.of(
      "same-in-b1.7.3", "renamed", "signature-changed", "behaviour-changed", "1.2.5-only");

  private BackportSurfaceWriter() {
  }

  static String formatPublicTsv(List<BackportSurfaceModels.ClassifiedMember> rows) {
    StringBuilder sb = new StringBuilder();
    sb.append("backport-surface 1\n");
    sb.append("mc125_member\tmember_kind\tclassification\tb173_target")
        .append("\tcorrespondence_check\tshift_kinds\tfeature_bucket\tevidence_status")
        .append("\tlocal_mods\tcommunity_mods\tunion_mods\n");
    for (BackportSurfaceModels.ClassifiedMember r : rows) {
      requireVanillaMember(r.mc125Member());
      requireVanillaTarget(r.b173Target());
      row(sb,
          requireToken(r.mc125Member()),
          requireToken(r.memberKind()),
          requireToken(r.classification()),
          requireToken(r.b173Target()),
          requireToken(r.correspondenceCheck()),
          requireToken(r.shiftKinds()),
          requireToken(r.featureBucket()),
          requireToken(r.evidenceStatus()),
          Integer.toString(r.localMods()),
          Integer.toString(r.communityMods()),
          Integer.toString(r.unionMods()));
    }
    return sb.toString();
  }

  static void writeLocalReports(
      Path outDir, List<BackportSurfaceModels.ClassifiedMember> rows) throws IOException {
    TsvWriter.emit(outDir.resolve("classification-summary.tsv"), buildClassificationSummary(rows));
    TsvWriter.emit(outDir.resolve("feature-bucket-summary.tsv"), buildFeatureBucketSummary(rows));
    TsvWriter.emit(outDir.resolve("per-mod-summary.tsv"), buildPerModSummary(rows));
    TsvWriter.emit(outDir.resolve("per-mod-buckets.tsv"), buildPerModBuckets(rows));
    TsvWriter.emit(outDir.resolve("per-mod-gap-members.tsv"), buildPerModGapMembers(rows));
  }

  private static String buildClassificationSummary(
      List<BackportSurfaceModels.ClassifiedMember> rows) {
    Map<String, Integer> counts = new LinkedHashMap<>();
    for (String c : CLASSIFICATIONS) {
      counts.put(c, 0);
    }
    Map<String, Integer> shiftCounts = new TreeMap<>();
    for (BackportSurfaceModels.ClassifiedMember r : rows) {
      counts.merge(r.classification(), 1, Integer::sum);
      if (!"-".equals(r.shiftKinds())) {
        for (String shift : r.shiftKinds().split(";")) {
          shiftCounts.merge(shift, 1, Integer::sum);
        }
      }
    }
    StringBuilder sb = new StringBuilder();
    sb.append("section\tkey\tmember_count\n");
    counts.forEach((k, v) -> row(sb, "classification", k, Integer.toString(v)));
    shiftCounts.forEach((k, v) -> row(sb, "shift_kind", k, Integer.toString(v)));
    row(sb, "total", "vanilla_members", Integer.toString(rows.size()));
    return sb.toString();
  }

  private static String buildFeatureBucketSummary(
      List<BackportSurfaceModels.ClassifiedMember> rows) {
    Map<String, Integer> memberCounts = new LinkedHashMap<>();
    Map<String, Integer> callSums = new LinkedHashMap<>();
    Map<String, Set<String>> localGroups = new LinkedHashMap<>();
    Map<String, Set<String>> commGroups = new LinkedHashMap<>();
    Map<String, Set<String>> unionGroups = new LinkedHashMap<>();
    for (String bucket : BackportFeatureBuckets.ALL_BUCKETS) {
      memberCounts.put(bucket, 0);
      callSums.put(bucket, 0);
      localGroups.put(bucket, new TreeSet<>());
      commGroups.put(bucket, new TreeSet<>());
      unionGroups.put(bucket, new TreeSet<>());
    }
    Set<String> allLocalOnly = new TreeSet<>();
    Set<String> allCommOnly = new TreeSet<>();
    Set<String> allOnlyMods = new TreeSet<>();
    for (BackportSurfaceModels.ClassifiedMember r : rows) {
      if (!"1.2.5-only".equals(r.classification())) {
        continue;
      }
      String b = r.featureBucket();
      memberCounts.merge(b, 1, Integer::sum);
      callSums.merge(b, r.unionMods(), Integer::sum);
      localGroups.get(b).addAll(r.localModGroups());
      commGroups.get(b).addAll(r.communityModGroups());
      unionGroups.get(b).addAll(r.unionModGroups());
      allLocalOnly.addAll(r.localModGroups());
      allCommOnly.addAll(r.communityModGroups());
      allOnlyMods.addAll(r.unionModGroups());
    }
    StringBuilder sb = new StringBuilder();
    sb.append("feature_bucket\tmember_count\tlocal_calling_mods")
        .append("\tcommunity_calling_mods\tunion_calling_mods\tmember_call_sum\n");
    for (String b : BackportFeatureBuckets.ALL_BUCKETS) {
      row(sb,
          b,
          Integer.toString(memberCounts.get(b)),
          Integer.toString(localGroups.get(b).size()),
          Integer.toString(commGroups.get(b).size()),
          Integer.toString(unionGroups.get(b).size()),
          Integer.toString(callSums.get(b)));
    }
    row(sb, "TOTAL_1.2.5_ONLY",
        Integer.toString(memberCounts.values().stream().mapToInt(Integer::intValue).sum()),
        Integer.toString(allLocalOnly.size()),
        Integer.toString(allCommOnly.size()),
        Integer.toString(allOnlyMods.size()),
        Integer.toString(callSums.values().stream().mapToInt(Integer::intValue).sum()));
    return sb.toString();
  }

  private static String buildPerModSummary(List<BackportSurfaceModels.ClassifiedMember> rows) {
    Map<String, Map<String, Integer>> perArchive = new TreeMap<>(Comparator.naturalOrder());
    Map<String, Set<String>> bucketsPerArchive = new TreeMap<>(Comparator.naturalOrder());
    for (BackportSurfaceModels.ClassifiedMember r : rows) {
      for (String archive : r.archives()) {
        Map<String, Integer> c = perArchive.computeIfAbsent(archive, k -> new LinkedHashMap<>());
        c.merge("total", 1, Integer::sum);
        c.merge(r.classification(), 1, Integer::sum);
        if ("1.2.5-only".equals(r.classification())) {
          bucketsPerArchive.computeIfAbsent(archive, k -> new TreeSet<>()).add(r.featureBucket());
        }
      }
    }
    StringBuilder sb = new StringBuilder();
    sb.append("archive\tcalled_members\tsame_in_b1.7.3\trenamed")
        .append("\tsignature_changed\tbehaviour_changed\tonly_1.2.5\tonly_1.2.5_buckets\n");
    for (Map.Entry<String, Map<String, Integer>> entry : perArchive.entrySet()) {
      String archive = entry.getKey();
      Map<String, Integer> c = entry.getValue();
      int bCount = bucketsPerArchive.getOrDefault(archive, Set.of()).size();
      row(sb,
          archive,
          Integer.toString(c.getOrDefault("total", 0)),
          Integer.toString(c.getOrDefault("same-in-b1.7.3", 0)),
          Integer.toString(c.getOrDefault("renamed", 0)),
          Integer.toString(c.getOrDefault("signature-changed", 0)),
          Integer.toString(c.getOrDefault("behaviour-changed", 0)),
          Integer.toString(c.getOrDefault("1.2.5-only", 0)),
          Integer.toString(bCount));
    }
    return sb.toString();
  }

  private static String buildPerModBuckets(List<BackportSurfaceModels.ClassifiedMember> rows) {
    Map<String, Map<String, Integer>> counts = new TreeMap<>();
    for (BackportSurfaceModels.ClassifiedMember r : rows) {
      if (!"1.2.5-only".equals(r.classification())) {
        continue;
      }
      for (String archive : r.archives()) {
        counts.computeIfAbsent(archive, k -> new TreeMap<>())
            .merge(r.featureBucket(), 1, Integer::sum);
      }
    }
    StringBuilder sb = new StringBuilder();
    sb.append("archive\tfeature_bucket\tmember_count\n");
    for (Map.Entry<String, Map<String, Integer>> archEntry : counts.entrySet()) {
      String archive = archEntry.getKey();
      for (Map.Entry<String, Integer> bEntry : archEntry.getValue().entrySet()) {
        row(sb, archive, bEntry.getKey(), Integer.toString(bEntry.getValue()));
      }
    }
    return sb.toString();
  }

  private static String buildPerModGapMembers(List<BackportSurfaceModels.ClassifiedMember> rows) {
    Map<String, List<BackportSurfaceModels.ClassifiedMember>> perArchive = new TreeMap<>();
    for (BackportSurfaceModels.ClassifiedMember r : rows) {
      if ("same-in-b1.7.3".equals(r.classification())) {
        continue;
      }
      for (String archive : r.archives()) {
        perArchive.computeIfAbsent(archive, k -> new java.util.ArrayList<>()).add(r);
      }
    }
    StringBuilder sb = new StringBuilder();
    sb.append("archive\tclassification\tfeature_bucket\tshift_kinds\tmc125_member\tb173_target\n");
    for (Map.Entry<String, List<BackportSurfaceModels.ClassifiedMember>> e : perArchive.entrySet()) {
      String archive = e.getKey();
      for (BackportSurfaceModels.ClassifiedMember r : e.getValue()) {
        row(sb, archive, r.classification(), r.featureBucket(), r.shiftKinds(),
            r.mc125Member(), r.b173Target());
      }
    }
    return sb.toString();
  }

  private static void requireVanillaMember(String member) {
    if (!member.startsWith("net/minecraft/") || !member.contains("#") || !member.contains(":")) {
      throw new IllegalStateException("Non-vanilla or malformed member rejected: " + member);
    }
  }

  private static void requireVanillaTarget(String target) {
    if ("-".equals(target)) {
      return;
    }
    if (!target.startsWith("net/minecraft/") || !target.contains("#")) {
      throw new IllegalStateException("Non-vanilla b1.7.3 target rejected: " + target);
    }
  }

  private static String requireToken(String value) {
    if (value == null || value.isEmpty()
        || value.indexOf('\t') >= 0 || value.indexOf('\n') >= 0 || value.indexOf(' ') >= 0) {
      throw new IllegalStateException("Invalid whitespace/empty token in public TSV: " + value);
    }
    return value;
  }

  private static void row(StringBuilder sb, String... cols) {
    for (int i = 0; i < cols.length; i++) {
      if (i > 0) {
        sb.append('\t');
      }
      sb.append(cols[i]);
    }
    sb.append('\n');
  }
}
