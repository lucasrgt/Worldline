import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Classifies 1.2.5 vanilla members into Beta 1.7.3 backport categories using Calamus era
 * correspondence and semantic shift analysis.
 */
final class BackportSurfaceClassifier {
  private static final Set<String> SEMANTIC_SHIFTS = Set.of(
      "height-256-vs-128",
      "block-ids-4096-vs-256",
      "item-nbt-semantics",
      "anvil-vs-mcregion-semantics",
      "protocol-29-vs-14",
      "1.2.5-subsystem-semantics");

  private static final Set<String> PROTOCOL_METHODS = Set.of(
      "readPacketData", "writePacketData", "getPacketSize");

  private static final Set<String> SUBSYSTEM_CLASSES = Set.of(
      "FoodStats", "Potion", "PotionEffect", "Enchantment", "EnchantmentHelper",
      "PlayerCapabilities", "EntityAITasks", "DamageSource", "OpenGlHelper");

  private final EraJarIndex jar125;
  private final EraJarIndex jarB173;
  private final EraDeltaClassifier eraClassifier;
  private final Map<String, String[]> corrByClass125 = new HashMap<>();
  private final Map<String, String[]> corrByMember125 = new HashMap<>();

  BackportSurfaceClassifier(EraJarIndex jar125, EraJarIndex jarB173, Path correspondencePath)
      throws IOException {
    this.jar125 = jar125;
    this.jarB173 = jarB173;
    this.eraClassifier = new EraDeltaClassifier(jar125, jarB173);
    loadCorrespondence(correspondencePath);
  }

  private void loadCorrespondence(Path path) throws IOException {
    List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
    if (lines.isEmpty() || !"era-correspondence 1".equals(lines.get(0))) {
      throw new IllegalArgumentException("Expected era-correspondence 1 header in " + path);
    }
    for (int i = 1; i < lines.size(); i++) {
      String line = lines.get(i);
      if (line.isEmpty()) {
        continue;
      }
      String[] parts = line.split(" ", -1);
      if ("c".equals(parts[0]) && parts.length >= 11) {
        if (!"-".equals(parts[9])) {
          corrByClass125.putIfAbsent(parts[9], parts);
        }
      } else if (("f".equals(parts[0]) || "m".equals(parts[0])) && parts.length >= 17) {
        if (!"-".equals(parts[13])) {
          corrByMember125.putIfAbsent(parts[0] + "\t" + parts[13], parts);
        }
      }
    }
  }

  BackportSurfaceModels.ClassifiedMember classify(BackportSurfaceModels.MemberCallInput input) {
    String surf = input.mc125Member();
    int hash = surf.indexOf('#');
    int colon = surf.indexOf(':');
    String cls = surf.substring(0, hash);
    String mem = surf.substring(hash + 1, colon);
    String desc = surf.substring(colon + 1);
    String kind = desc.startsWith("(") ? "m" : "f";

    String[] cr = corrByMember125.get(kind + "\t" + surf);
    if (cr == null) {
      throw new IllegalStateException("Missing era-correspondence entry for " + surf);
    }

    String check = cr[1];
    String calB173 = cr[14];
    String retroB173 = cr[15];
    String corrDetail = cr[16];
    EraDeltaModels.Classification era = eraClassifier.classifyVanillaMember(cls, kind, mem, desc);

    // Bytecode <init> calls are non-virtual; supertype correspondence mismatches the target class.
    boolean ctorMismatch = "<init>".equals(mem) && !"-".equals(cr[5]) && !cr[2].equals(cr[5]);
    // RetroMCP reused GuiMultiplayer for two unrelated screens across 1.2.5 and b1.7.3.
    boolean guiCollision = "net/minecraft/src/GuiMultiplayer".equals(cls)
        && "retromcp-only".equals(check);

    if (guiCollision || "absent".equals(check)) {
      String shifts = guiCollision ? "retromcp-screen-collision" : "-";
      String bucket = BackportFeatureBuckets.classify(surf);
      return build(input, "1.2.5-only", "-", check, shifts, bucket);
    }

    Set<String> shifts = collectSemanticShifts(cls, kind, mem, desc, era);
    boolean descChanged = "descriptor-changed".equals(corrDetail);
    boolean retroSigChanged = "retromcp-only".equals(check)
        && era.detail().contains("signature-changed");

    if (ctorMismatch || descChanged || retroSigChanged) {
      String target = resolveSignatureTarget(cls, cr, ctorMismatch);
      String shiftCol = shifts.isEmpty() ? "-" : String.join(";", shifts);
      return build(input, "signature-changed", target, check, shiftCol, "-");
    }

    String bTarget = !"retromcp-only".equals(check) ? calB173 : retroB173;
    String b173ClsOfOwner = corrByClass125.containsKey(cls) ? corrByClass125.get(cls)[10] : "-";
    boolean inherited = !"<init>".equals(mem) && !"-".equals(cr[5])
        && !cr[2].equals(cr[5]) && cls.equals(b173ClsOfOwner);
    if (inherited) {
      shifts.add("inherited-in-b1.7.3");
    }

    if (hasSemanticShift(shifts)) {
      return build(input, "behaviour-changed", bTarget, check, String.join(";", shifts), "-");
    }

    int bh = bTarget.indexOf('#');
    int bc = bTarget.indexOf(':');
    String bCls = bTarget.substring(0, bh);
    String bMem = bTarget.substring(bh + 1, bc);
    String bDesc = bTarget.substring(bc + 1);
    boolean ownerSame = bCls.equals(cls) || cls.equals(b173ClsOfOwner) || inherited;
    String category = (ownerSame && bMem.equals(mem) && bDesc.equals(desc))
        ? "same-in-b1.7.3"
        : "renamed";
    String shiftCol = shifts.isEmpty() ? "-" : String.join(";", shifts);
    return build(input, category, bTarget, check, shiftCol, "-");
  }

  private BackportSurfaceModels.ClassifiedMember build(
      BackportSurfaceModels.MemberCallInput input,
      String classification,
      String b173Target,
      String check,
      String shiftKinds,
      String bucket) {
    return new BackportSurfaceModels.ClassifiedMember(
        input.mc125Member(),
        input.canonicalKind(),
        classification,
        b173Target,
        check,
        shiftKinds,
        bucket,
        input.evidenceStatus(),
        input.localMods(),
        input.communityMods(),
        input.unionMods(),
        input.localModGroups(),
        input.communityModGroups(),
        input.unionModGroups(),
        input.archives());
  }

  private String resolveSignatureTarget(String cls, String[] cr, boolean ctorMismatch) {
    if (!ctorMismatch) {
      return !"retromcp-only".equals(cr[1]) ? cr[14] : cr[15];
    }
    String b173OwnCls = corrByClass125.containsKey(cls) ? corrByClass125.get(cls)[10] : "-";
    if (!"-".equals(b173OwnCls)) {
      List<String> directCtors = new ArrayList<>();
      for (EraDeltaModels.ClassInfo ci : jarB173.namedHierarchy(b173OwnCls)) {
        if (b173OwnCls.equals(ci.named)) {
          for (EraDeltaModels.MemberInfo m : ci.members.values()) {
            if ("m".equals(m.kind()) && "<init>".equals(m.name())) {
              directCtors.add(b173OwnCls + "#<init>:" + m.desc());
            }
          }
          break;
        }
      }
      if (!directCtors.isEmpty()) {
        return directCtors.get(0);
      }
      return b173OwnCls + "#<init>";
    }
    return cr[14];
  }

  private Set<String> collectSemanticShifts(
      String cls,
      String kind,
      String mem,
      String desc,
      EraDeltaModels.Classification era) {
    Set<String> shifts = new LinkedHashSet<>();
    if (!era.detail().isEmpty()) {
      for (String part : era.detail().split(";")) {
        if (SEMANTIC_SHIFTS.contains(part)) {
          shifts.add(part);
        }
      }
    }
    EraDeltaModels.MemberInfo m125 = findMember(jar125, cls, kind, mem, desc);
    if (m125 != null && "m".equals(kind)) {
      if (m125.touchedFields().contains("net/minecraft/src/ItemStack#stackTagCompound")) {
        shifts.add("item-nbt-semantics");
      }
      if (m125.touchedClasses().contains("net/minecraft/src/ExtendedBlockStorage")
          || m125.touchedFields().contains("net/minecraft/src/Chunk#storageArrays")
          || m125.touchedFields().contains("net/minecraft/src/Chunk#blockBiomeArray")) {
        shifts.add("anvil-vs-mcregion-semantics");
      }
      String simple = EraDeltaConcepts.simpleName(cls);
      if (EraDeltaRenames.PROTOCOL_29_CHANGED.contains(simple) && PROTOCOL_METHODS.contains(mem)) {
        shifts.add("protocol-29-vs-14");
      }
      for (String tc : m125.touchedClasses()) {
        if (SUBSYSTEM_CLASSES.contains(EraDeltaConcepts.simpleName(tc))) {
          shifts.add("1.2.5-subsystem-semantics");
        }
      }
    }
    String full = cls + "#" + mem + ":" + desc;
    if ("net/minecraft/src/Packet52MultiBlockChange#metadataArray:[B".equals(full)) {
      shifts.add("protocol-29-vs-14");
      shifts.add("block-ids-4096-vs-256");
    }
    if ("net/minecraft/src/Packet51MapChunk#chunkData:[B".equals(full)) {
      shifts.add("protocol-29-vs-14");
      shifts.add("anvil-vs-mcregion-semantics");
    }
    return shifts;
  }

  private static boolean hasSemanticShift(Set<String> shifts) {
    for (String shift : shifts) {
      if (SEMANTIC_SHIFTS.contains(shift)) {
        return true;
      }
    }
    return false;
  }

  private static EraDeltaModels.MemberInfo findMember(
      EraJarIndex index, String cls, String kind, String mem, String desc) {
    String key = kind + ":" + mem + ":" + desc;
    for (EraDeltaModels.ClassInfo ci : index.namedHierarchy(cls)) {
      EraDeltaModels.MemberInfo info = ci.members.get(key);
      if (info != null) {
        return info;
      }
    }
    return null;
  }
}
