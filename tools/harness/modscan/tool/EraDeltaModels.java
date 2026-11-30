import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Shared immutable and indexed data models for Minecraft 1.2.5 vs Beta 1.7.3 era-delta scans. */
final class EraDeltaModels {
  private EraDeltaModels() {
  }

  record MemberInfo(
      String kind,
      String name,
      String desc,
      String clientObf,
      String serverObf,
      Set<String> altNames,
      Set<Integer> intConsts,
      Set<String> touchedClasses,
      Set<String> touchedFields) {
    String key() {
      return kind + ":" + name + ":" + desc;
    }
  }

  static final class ClassInfo {
    final String named;
    String clientObf = "-";
    String serverObf = "-";
    String superNamed;
    final Set<String> interfacesNamed = new TreeSet<>();
    final Map<String, MemberInfo> members = new TreeMap<>();
    final Map<String, Integer> clinitArraySizes = new HashMap<>();

    ClassInfo(String named) {
      this.named = named;
    }
  }

  record Classification(
      String status,
      String concept,
      String b173Equivalent,
      String detail) {
  }

  record VanillaClassDelta(
      String concept,
      String mc125Class,
      String mc125ClientObf,
      String mc125ServerObf,
      String b173Class,
      String b173ClientObf,
      String b173ServerObf,
      String classStatus,
      int membersTotal,
      int sameSemantics,
      int differentEquivalent,
      int noneCount,
      String deltaNotes) {
  }

  record RefKey(
      String surface,
      String refKind,
      String mc125Class,
      String mc125ObfClass,
      String member,
      String descriptor) implements Comparable<RefKey> {
    @Override
    public int compareTo(RefKey o) {
      int c = surface.compareTo(o.surface);
      if (c != 0) return c;
      c = mc125Class.compareTo(o.mc125Class);
      if (c != 0) return c;
      c = member.compareTo(o.member);
      if (c != 0) return c;
      c = descriptor.compareTo(o.descriptor);
      if (c != 0) return c;
      return refKind.compareTo(o.refKind);
    }
  }

  record ModApiRef(
      String modArchive,
      RefKey key,
      Classification classification,
      int hits,
      Set<String> callSites) {
  }

  record AggregateApiRef(
      int rank,
      int modCount,
      int totalHits,
      String surface,
      Set<String> refKinds,
      String mc125Class,
      String mc125ObfClass,
      String member,
      String descriptor,
      Classification classification,
      Set<String> mods) {
  }
}
