import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Compares official Minecraft 1.2.5 bytecode directly against official Beta 1.7.3 bytecode to
 * classify every class and member as {@code same-semantics}, {@code different-equivalent}, or
 * {@code none}, and generates the public-safe vanilla-only aggregate delta table.
 */
final class EraDeltaClassifier {
  private final EraJarIndex mc125;
  private final EraJarIndex b173;

  EraDeltaClassifier(EraJarIndex mc125, EraJarIndex b173) {
    this.mc125 = mc125;
    this.b173 = b173;
  }

  EraDeltaModels.Classification classifyNonVanilla(
      String surface, String targetClass, String member, String desc) {
    String concept = EraDeltaConcepts.classify(targetClass, member, desc, "");
    String detail = switch (surface) {
      case "forge-hook" -> "forge-injected-vanilla-hook";
      case "forge" -> "forge-1.2.5-api";
      case "fml" -> "fml-1.2.5-api";
      case "modloader" -> "modloader-1.2.5-api";
      default -> "loader-api";
    };
    return new EraDeltaModels.Classification("none", concept, "-", detail);
  }

  EraDeltaModels.Classification classifyVanillaClass(String mc125Class) {
    String b173Cls = resolveB173Class(mc125Class);
    if (b173Cls == null) {
      String concept = EraDeltaConcepts.classify(mc125Class, "<class>", "", "");
      return new EraDeltaModels.Classification("none", concept, "-", "class-absent-in-b1.7.3");
    }
    boolean renamed = !b173Cls.equals(mc125Class);
    String concept = EraDeltaConcepts.classify(
        mc125Class, "<class>", "", renamed ? "renamed-class" : "");
    if (renamed) {
      return new EraDeltaModels.Classification(
          "different-equivalent", concept, b173Cls, "renamed-class");
    }
    return new EraDeltaModels.Classification("same-semantics", concept, b173Cls, "matched-class");
  }

  EraDeltaModels.Classification classifyVanillaMember(
      String mc125Class, String kind, String memberName, String desc) {
    String b173Cls = resolveB173Class(mc125Class);
    if (b173Cls == null) {
      String concept = EraDeltaConcepts.classify(mc125Class, memberName, desc, "");
      return new EraDeltaModels.Classification("none", concept, "-", "class-absent-in-b1.7.3");
    }
    boolean classRenamed = !b173Cls.equals(mc125Class);
    String b173Desc = TinyMappings.remapDescriptor(desc, EraDeltaRenames.CLASS_RENAMES);
    EraDeltaModels.MemberInfo m125 = findMember(mc125, mc125Class, kind, memberName, desc);
    List<EraDeltaModels.ClassInfo> bHier = b173.namedHierarchy(b173Cls);

    Match exact = findExact(bHier, kind, memberName, b173Desc);
    if (exact != null) {
      String sem = detectSemanticDelta(mc125Class, m125, b173Cls, exact.member(), classRenamed);
      String concept = EraDeltaConcepts.classify(mc125Class, memberName, desc, sem);
      if (!sem.isEmpty()) {
        return new EraDeltaModels.Classification(
            "different-equivalent", concept, formatMatch(exact), sem);
      }
      return new EraDeltaModels.Classification(
          "same-semantics", concept, formatMatch(exact), "exact-bytecode-match");
    }

    Match diffSig = findByName(bHier, kind, memberName, b173Desc);
    if (diffSig != null) {
      String concept = EraDeltaConcepts.classify(
          mc125Class, memberName, desc, "signature-changed");
      return new EraDeltaModels.Classification(
          "different-equivalent", concept, formatMatch(diffSig), "signature-changed");
    }

    Match renamed = findRenamed(mc125Class, bHier, kind, memberName, b173Desc);
    if (renamed != null) {
      String detail = renamed.member().desc().equals(b173Desc)
          ? "renamed-in-b1.7.3" : "renamed-and-signature-changed";
      String concept = EraDeltaConcepts.classify(mc125Class, memberName, desc, detail);
      return new EraDeltaModels.Classification(
          "different-equivalent", concept, formatMatch(renamed), detail);
    }

    String concept = EraDeltaConcepts.classify(mc125Class, memberName, desc, "");
    return new EraDeltaModels.Classification("none", concept, "-", "absent-in-b1.7.3");
  }

  List<EraDeltaModels.VanillaClassDelta> computeVanillaDeltaTable() {
    List<EraDeltaModels.VanillaClassDelta> rows = new ArrayList<>();
    for (EraDeltaModels.ClassInfo info : mc125.namedClasses.values()) {
      String b173Cls = resolveB173Class(info.named);
      EraDeltaModels.ClassInfo bInfo = b173Cls == null ? null : b173.namedClasses.get(b173Cls);
      int same = 0;
      int diff = 0;
      int none = 0;
      Set<String> notes = new TreeSet<>();
      if (bInfo == null) {
        notes.add("class-absent-in-b1.7.3");
      } else if (!bInfo.named.equals(info.named)) {
        notes.add("renamed-from:" + EraDeltaConcepts.simpleName(bInfo.named));
      }
      for (EraDeltaModels.MemberInfo mem : info.members.values()) {
        if ("<clinit>".equals(mem.name())) continue;
        EraDeltaModels.Classification c =
            classifyVanillaMember(info.named, mem.kind(), mem.name(), mem.desc());
        switch (c.status()) {
          case "same-semantics" -> same++;
          case "different-equivalent" -> {
            diff++;
            if (!c.detail().isEmpty()) {
              for (String tag : c.detail().split(";")) {
                if (!tag.isEmpty()) notes.add(tag);
              }
            }
          }
          default -> none++;
        }
      }
      int total = same + diff + none;
      String clsStatus = bInfo == null ? "none"
          : (diff > 0 || none > 0 || !bInfo.named.equals(info.named)
              ? "different-equivalent" : "same-semantics");
      rows.add(new EraDeltaModels.VanillaClassDelta(
          classConcept(info.named, notes),
          info.named, info.clientObf, info.serverObf,
          bInfo == null ? "-" : bInfo.named,
          bInfo == null ? "-" : bInfo.clientObf,
          bInfo == null ? "-" : bInfo.serverObf,
          clsStatus, total, same, diff, none,
          notes.isEmpty() ? "-" : String.join(";", notes)));
    }
    rows.sort((a, b) -> {
      int c = a.concept().compareTo(b.concept());
      return c != 0 ? c : a.mc125Class().compareTo(b.mc125Class());
    });
    return rows;
  }

  private static String classConcept(String namedClass, Set<String> notes) {
    if ("net/minecraft/src/Block".equals(namedClass)) return "extended-block-ids";
    if ("net/minecraft/src/ItemStack".equals(namedClass)) return "item-nbt";
    if ("net/minecraft/src/World".equals(namedClass)) return "world-height-256";
    if ("net/minecraft/src/Chunk".equals(namedClass)
        || "net/minecraft/src/RegionFile".equals(namedClass)) {
      return "anvil-vs-mcregion";
    }
    String hint = notes.contains("height-256-vs-128") ? "height-256-vs-128"
        : (notes.contains("block-ids-4096-vs-256") ? "block-ids-4096-vs-256"
            : (notes.contains("item-nbt-semantics") ? "item-nbt-semantics" : ""));
    return EraDeltaConcepts.classify(namedClass, "<class>", "", hint);
  }

  private static boolean isWorldHeightClass(String simple) {
    return simple.startsWith("World") || simple.startsWith("Chunk")
        || simple.startsWith("Block") || simple.equals("ItemBlock")
        || simple.startsWith("Entity") || simple.startsWith("MapGen")
        || simple.startsWith("Spawner") || simple.startsWith("Packet")
        || simple.equals("IBlockAccess");
  }

  private static boolean isBlockIdClass(String simple) {
    return simple.startsWith("Block") || simple.startsWith("Item")
        || simple.equals("Chunk") || simple.equals("ExtendedBlockStorage")
        || simple.startsWith("Anvil") || simple.equals("Packet51MapChunk")
        || simple.equals("Packet52MultiBlockChange");
  }

  private String detectSemanticDelta(
      String mc125Class,
      EraDeltaModels.MemberInfo m125,
      String b173Cls,
      EraDeltaModels.MemberInfo mB173,
      boolean classRenamed) {
    List<String> reasons = new ArrayList<>();
    if (classRenamed) reasons.add("renamed-class");
    String simple = EraDeltaConcepts.simpleName(mc125Class);
    EraDeltaModels.ClassInfo c125 = mc125.namedClasses.get(mc125Class);
    EraDeltaModels.ClassInfo cB173 = b173.namedClasses.get(b173Cls);

    if (m125 != null && "f".equals(m125.kind()) && c125 != null && cB173 != null) {
      if (Integer.valueOf(4096).equals(c125.clinitArraySizes.get(m125.name()))
          && Integer.valueOf(256).equals(cB173.clinitArraySizes.get(mB173.name()))) {
        reasons.add("block-ids-4096-vs-256");
      }
    }
    if (m125 != null && "m".equals(m125.kind())) {
      Set<Integer> c1 = m125.intConsts();
      Set<Integer> c2 = mB173.intConsts();
      boolean heightPair = isWorldHeightClass(simple)
          && (c1.contains(256) || c1.contains(255))
          && (c2.contains(128) || c2.contains(127));
      boolean worldCoord256 = (simple.equals("World") || simple.equals("Chunk"))
          && m125.desc().startsWith("(III") && c1.contains(256) && !c2.contains(256);
      if (heightPair || worldCoord256) reasons.add("height-256-vs-128");
      if (isBlockIdClass(simple) && c1.contains(4096) && c2.contains(256)) {
        reasons.add("block-ids-4096-vs-256");
      }
      if (m125.touchedFields().contains("net/minecraft/src/ItemStack#stackTagCompound")) {
        reasons.add("item-nbt-semantics");
      }
      if (m125.touchedClasses().contains("net/minecraft/src/ExtendedBlockStorage")
          || m125.touchedFields().contains("net/minecraft/src/Chunk#storageArrays")
          || m125.touchedFields().contains("net/minecraft/src/Chunk#blockBiomeArray")) {
        reasons.add("anvil-vs-mcregion-semantics");
      }
      if (EraDeltaRenames.PROTOCOL_29_CHANGED.contains(simple)
          && ("readPacketData".equals(m125.name())
              || "writePacketData".equals(m125.name())
              || "getPacketSize".equals(m125.name()))) {
        reasons.add("protocol-29-vs-14");
      }
      if (touchesNewSubsystem(m125.touchedClasses())) {
        reasons.add("1.2.5-subsystem-semantics");
      }
    }
    return String.join(";", reasons);
  }

  private static boolean touchesNewSubsystem(Set<String> touched) {
    for (String cls : touched) {
      String s = EraDeltaConcepts.simpleName(cls);
      if (s.equals("FoodStats") || s.equals("Potion") || s.equals("PotionEffect")
          || s.equals("Enchantment") || s.equals("EnchantmentHelper")
          || s.equals("PlayerCapabilities") || s.equals("EntityAITasks")
          || s.equals("DamageSource") || s.equals("OpenGlHelper")) {
        return true;
      }
    }
    return false;
  }

  private String resolveB173Class(String mc125Class) {
    if (b173.namedClasses.containsKey(mc125Class)) return mc125Class;
    String renamed = EraDeltaRenames.CLASS_RENAMES.get(mc125Class);
    return (renamed != null && b173.namedClasses.containsKey(renamed)) ? renamed : null;
  }

  private static EraDeltaModels.MemberInfo findMember(
      EraJarIndex index, String cls, String kind, String name, String desc) {
    String key = kind + ":" + name + ":" + desc;
    for (EraDeltaModels.ClassInfo ci : index.namedHierarchy(cls)) {
      EraDeltaModels.MemberInfo found = ci.members.get(key);
      if (found != null) return found;
    }
    return null;
  }

  private static Match findExact(
      List<EraDeltaModels.ClassInfo> hierarchy, String kind, String name, String desc) {
    String key = kind + ":" + name + ":" + desc;
    for (EraDeltaModels.ClassInfo ci : hierarchy) {
      EraDeltaModels.MemberInfo found = ci.members.get(key);
      if (found != null) return new Match(ci.named, found);
    }
    return null;
  }

  private static Match findByName(
      List<EraDeltaModels.ClassInfo> hierarchy, String kind, String name, String targetDesc) {
    String targetParams = paramPrefix(targetDesc);
    Match fallback = null;
    for (EraDeltaModels.ClassInfo ci : hierarchy) {
      for (EraDeltaModels.MemberInfo mem : ci.members.values()) {
        if (!mem.kind().equals(kind) || !mem.name().equals(name)) continue;
        if (!targetParams.isEmpty() && paramPrefix(mem.desc()).equals(targetParams)) {
          return new Match(ci.named, mem);
        }
        if (fallback == null) fallback = new Match(ci.named, mem);
      }
    }
    return fallback;
  }

  private static Match findRenamed(
      String mc125Class,
      List<EraDeltaModels.ClassInfo> hierarchy,
      String kind,
      String name,
      String b173Desc) {
    String explicit = EraDeltaRenames.MEMBER_RENAMES.get(mc125Class + "#" + kind + ":" + name);
    if (explicit != null) {
      Match byExact = findExact(hierarchy, kind, explicit, b173Desc);
      if (byExact != null) return byExact;
      Match byName = findByName(hierarchy, kind, explicit, b173Desc);
      if (byName != null) return byName;
    }
    for (EraDeltaModels.ClassInfo ci : hierarchy) {
      for (EraDeltaModels.MemberInfo mem : ci.members.values()) {
        if (mem.kind().equals(kind) && mem.altNames().contains(name)
            && mem.desc().equals(b173Desc)) {
          return new Match(ci.named, mem);
        }
      }
    }
    return null;
  }

  private static String paramPrefix(String desc) {
    if (desc == null || !desc.startsWith("(")) return "";
    int close = desc.indexOf(')');
    return close > 0 ? desc.substring(0, close + 1) : "";
  }

  private static String formatMatch(Match match) {
    EraDeltaModels.MemberInfo m = match.member();
    return match.owner() + "#" + m.name() + ":" + m.desc();
  }

  private record Match(String owner, EraDeltaModels.MemberInfo member) {
  }
}
