import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Matches Minecraft 1.2.5 to Beta 1.7.3 by Calamus identity (the same intermediary name is the
 * same class or member) and cross-checks every match with the RetroMCP-name matching of
 * {@link EraDeltaClassifier}. Writes the {@code era-correspondence 1} table
 * (contracts/formats/era-correspondence.format).
 */
final class EraCorrespondence {
  static final String AGREE = "agree";
  static final String CALAMUS_ONLY = "calamus-only";
  static final String RETROMCP_ONLY = "retromcp-only";
  static final String DISAGREE = "disagree";
  static final String ABSENT = "absent";
  /** Both name one virtual method: RetroMCP answers with a supertype's declaration of it. */
  static final String AGREE_OVERRIDE = "agree-override";
  private static final List<String> CHECKS =
      List.of(AGREE, AGREE_OVERRIDE, CALAMUS_ONLY, RETROMCP_ONLY, DISAGREE, ABSENT);

  record Row(String kind, String check, EraCalamusIndex.CalClass owner,
      EraCalamusIndex.Member member, EraCalamusIndex.CalClass targetOwner,
      EraCalamusIndex.Member target, String retroTarget, String detail) {
  }

  final List<Row> rows = new ArrayList<>();
  /** Class-level check per RetroMCP 1.2.5 class name, for the vanilla delta table. */
  final Map<String, String> classChecks = new TreeMap<>();
  final Map<String, int[]> counts = new TreeMap<>();

  private final EraCalamusIndex mc125;
  private final EraCalamusIndex b173;
  private final EraDeltaClassifier classifier;
  /** Beta 1.7.3 members by each of their RetroMCP names. */
  private final Map<String, EraCalamusIndex.Member> b173ByRetro = new java.util.HashMap<>();

  EraCorrespondence(EraCalamusIndex mc125, EraCalamusIndex b173, EraDeltaClassifier classifier) {
    this.mc125 = mc125;
    this.b173 = b173;
    this.classifier = classifier;
    for (EraCalamusIndex.CalClass node : b173.classes.values()) {
      for (EraCalamusIndex.Member member : node.members.values()) {
        b173ByRetro.put(member.retro(), member);
        b173ByRetro.put(member.retroServer(), member);
      }
    }
  }

  EraCorrespondence build() {
    for (EraCalamusIndex.CalClass owner : mc125.classes.values()) {
      EraCalamusIndex.CalClass target = b173.classes.get(owner.inter);
      String retroClass = classifier.resolveB173Class(owner.retro);
      if (retroClass == null && !"-".equals(owner.retroServer)) {
        retroClass = classifier.resolveB173Class(owner.retroServer);
      }
      String check = target == null ? check(null, retroClass)
          : check(target.retro, target.retroServer, retroClass);
      classChecks.put(owner.retro, check);
      count("class", check);
      rows.add(new Row("c", check, owner, null, target, null, dash(retroClass), "-"));
      for (EraCalamusIndex.Member member : owner.members.values()) {
        if ("<clinit>".equals(member.inter())) continue;
        memberRow(owner, member, target);
      }
    }
    return this;
  }

  private void memberRow(EraCalamusIndex.CalClass owner, EraCalamusIndex.Member member,
      EraCalamusIndex.CalClass target) {
    EraCalamusIndex.CalClass targetOwner = null;
    EraCalamusIndex.Member found = null;
    if (target != null) {
      for (EraCalamusIndex.CalClass node : b173.hierarchy(target.inter)) {
        found = node.members.get(member.key());
        if (found != null) {
          targetOwner = node;
          break;
        }
      }
    }
    String retro = retroTarget(owner, member.kind(), member.retro());
    String server = member.retroServer();
    if (!"-".equals(server) && !server.equals(member.retro())) {
      count(member.kind() + "-retromcp-split-name", ABSENT);
      if (retro == null) retro = retroTarget(owner, member.kind(), server);
    }
    String check = found == null ? check(null, retro)
        : check(found.retro(), found.retroServer(), retro);
    EraCalamusIndex.Member retroMember = retro == null ? null : b173ByRetro.get(retro);
    if (DISAGREE.equals(check) && retroMember != null && retroMember.key().equals(found.key())) {
      check = AGREE_OVERRIDE;
    }
    String detail = found != null && !found.interDesc().equals(member.interDesc())
        ? "descriptor-changed" : "-";
    count(member.kind(), check);
    if (!"-".equals(detail)) count(member.kind() + "-descriptor-changed", check);
    rows.add(new Row(member.kind(), check, owner, member, targetOwner, found, dash(retro), detail));
  }

  /** RetroMCP's own match for one 1.2.5 RetroMCP member name, or null when it finds none. */
  private String retroTarget(EraCalamusIndex.CalClass owner, String kind, String retroKey) {
    String name = retroKey.substring(retroKey.indexOf('#') + 1);
    int colon = name.indexOf(':');
    String target = classifier.classifyVanillaMember(owner.retro, kind, name.substring(0, colon),
        name.substring(colon + 1)).b173Equivalent();
    return "-".equals(target) ? null : target;
  }

  /** RetroMCP names a few classes and members differently on the client and the server. */
  private static String check(String calamusClient, String calamusServer, String retro) {
    if (retro != null && retro.equals(calamusServer)) return AGREE;
    return check(calamusClient, retro);
  }

  private static String check(String calamus, String retro) {
    if (calamus == null && retro == null) return ABSENT;
    if (calamus == null) return RETROMCP_ONLY;
    if (retro == null) return CALAMUS_ONLY;
    return calamus.equals(retro) ? AGREE : DISAGREE;
  }

  private void count(String kind, String check) {
    counts.computeIfAbsent(kind, k -> new int[CHECKS.size()])[CHECKS.indexOf(check)]++;
  }

  String summary() {
    StringBuilder sb = new StringBuilder("kind " + String.join(" ", CHECKS) + "\n");
    counts.forEach((kind, c) -> {
      sb.append(kind);
      for (int value : c) sb.append(' ').append(value);
      sb.append('\n');
    });
    sb.append("unmapped-1.2.5 ").append(mc125.unmapped.size()).append('\n');
    sb.append("unmapped-b1.7.3 ").append(b173.unmapped.size()).append('\n');
    return sb.toString();
  }

  String format() {
    StringBuilder sb = new StringBuilder();
    sb.append("era-correspondence 1\n");
    for (Row row : rows) {
      if ("c".equals(row.kind())) {
        EraCalamusIndex.CalClass t = row.targetOwner();
        sb.append("c ");
        join(sb, row.check(), row.owner().inter, row.owner().clientObf, row.owner().serverObf,
            t == null ? "-" : t.clientObf, t == null ? "-" : t.serverObf, row.owner().feather,
            t == null ? "-" : t.feather, row.owner().retro, row.retroTarget());
        continue;
      }
      EraCalamusIndex.Member m = row.member();
      EraCalamusIndex.Member t = row.target();
      sb.append(row.kind()).append(' ');
      join(sb, row.check(), row.owner().inter, m.inter(), m.interDesc(),
          row.targetOwner() == null ? "-" : row.targetOwner().inter,
          t == null ? "-" : t.interDesc(), m.clientObf(), m.serverObf(),
          t == null ? "-" : t.clientObf(), t == null ? "-" : t.serverObf(), m.feather(),
          t == null ? "-" : t.feather(), m.retro(), t == null ? "-" : t.retro(),
          row.retroTarget(), row.detail());
    }
    return sb.toString();
  }

  /** Rows whose two matchings differ, for the findings report. */
  String findings() {
    StringBuilder sb = new StringBuilder("check\tkind\tmc125_retromcp\tcalamus_b173\tretromcp_b173"
        + "\tmc125_intermediary\tdetail\n");
    for (Row row : rows) {
      if (AGREE.equals(row.check()) || ABSENT.equals(row.check())
          || AGREE_OVERRIDE.equals(row.check())) {
        continue;
      }
      String source = row.member() == null ? row.owner().retro : row.member().retro();
      String calamus = row.member() == null
          ? (row.targetOwner() == null ? "-" : row.targetOwner().retro)
          : (row.target() == null ? "-" : row.target().retro());
      String inter = row.member() == null ? row.owner().inter
          : row.owner().inter + "#" + row.member().inter() + ":" + row.member().interDesc();
      sb.append(String.join("\t", row.check(), row.kind(), source, calamus, row.retroTarget(),
          inter, row.detail())).append('\n');
    }
    return sb.toString();
  }

  private static void join(StringBuilder sb, String... fields) {
    sb.append(String.join(" ", fields)).append('\n');
  }

  private static String dash(String value) {
    return value == null ? "-" : value;
  }
}
