import java.util.Set;

/**
 * Immutable data carriers for the 1.2.5-to-Beta-1.7.3 static backport surface census.
 */
final class BackportSurfaceModels {
  private BackportSurfaceModels() {
  }

  /** Aggregated vanilla member call data across the local, community, and union mod corpora. */
  record MemberCallInput(
      String mc125Member,
      Set<String> kinds,
      String evidenceStatus,
      int localMods,
      int communityMods,
      int unionMods,
      Set<String> localModGroups,
      Set<String> communityModGroups,
      Set<String> unionModGroups,
      Set<String> archives) {

    String canonicalKind() {
      StringBuilder sb = new StringBuilder();
      if (kinds.contains("field")) {
        appendKind(sb, "field");
      }
      if (kinds.contains("method")) {
        appendKind(sb, "method");
      }
      if (kinds.contains("override")) {
        appendKind(sb, "override");
      }
      if (kinds.contains("reflect")) {
        appendKind(sb, "reflect");
      }
      return sb.toString();
    }

    private static void appendKind(StringBuilder sb, String token) {
      if (sb.length() > 0) {
        sb.append('+');
      }
      sb.append(token);
    }
  }

  /** Classified 1.2.5 vanilla member entry emitted to the public vanilla-only TSV and local reports. */
  record ClassifiedMember(
      String mc125Member,
      String memberKind,
      String classification,
      String b173Target,
      String correspondenceCheck,
      String shiftKinds,
      String featureBucket,
      String evidenceStatus,
      int localMods,
      int communityMods,
      int unionMods,
      Set<String> localModGroups,
      Set<String> communityModGroups,
      Set<String> unionModGroups,
      Set<String> archives) {
  }
}
