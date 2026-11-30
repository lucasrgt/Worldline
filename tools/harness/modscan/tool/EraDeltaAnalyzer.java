import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Extracts every reference into vanilla Minecraft 1.2.5 and Forge/FML/ModLoader classes from
 * mod archive bytecode (field reads/writes, method invocations, superclasses, interfaces,
 * overridden methods, and base-class edits) and ranks cross-mod bridge APIs.
 */
final class EraDeltaAnalyzer {
  private static final Set<String> OBJECT_METHODS = Set.of(
      "equals", "hashCode", "toString", "getClass", "notify", "notifyAll", "wait",
      "clone", "finalize");

  private EraDeltaAnalyzer() {
  }

  static List<EraDeltaModels.ModApiRef> analyzeArchive(
      ScanModels.ArchiveUnit unit,
      EraJarIndex mc125,
      EraDeltaClassifier classifier) {
    Map<String, ClassNode> modNodes = parseModClasses(unit);
    Map<EraDeltaModels.RefKey, RefAccum> accum = new TreeMap<>();
    for (ClassNode node : modNodes.values()) {
      inspectClass(node, modNodes, mc125, classifier, accum);
    }
    List<EraDeltaModels.ModApiRef> rows = new ArrayList<>(accum.size());
    for (Map.Entry<EraDeltaModels.RefKey, RefAccum> entry : accum.entrySet()) {
      RefAccum acc = entry.getValue();
      rows.add(new EraDeltaModels.ModApiRef(
          unit.archiveId(), entry.getKey(), acc.cls, acc.hits, acc.sites));
    }
    rows.sort(Comparator.comparingInt(EraDeltaModels.ModApiRef::hits).reversed()
        .thenComparing(EraDeltaModels.ModApiRef::key));
    return rows;
  }

  static List<EraDeltaModels.AggregateApiRef> aggregate(
      Map<String, List<EraDeltaModels.ModApiRef>> perMod) {
    Map<String, AggAccum> merged = new LinkedHashMap<>();
    for (Map.Entry<String, List<EraDeltaModels.ModApiRef>> entry : perMod.entrySet()) {
      String mod = entry.getKey();
      for (EraDeltaModels.ModApiRef ref : entry.getValue()) {
        EraDeltaModels.RefKey k = ref.key();
        String aggKey = k.surface() + "|" + k.mc125Class() + "|" + k.member()
            + "|" + k.descriptor();
        AggAccum acc = merged.computeIfAbsent(aggKey, x -> new AggAccum(k, ref.classification()));
        acc.mods.add(mod);
        acc.refKinds.add(k.refKind());
        acc.totalHits += ref.hits();
      }
    }
    List<AggAccum> list = new ArrayList<>(merged.values());
    list.sort((a, b) -> {
      int c = Integer.compare(b.mods.size(), a.mods.size());
      if (c != 0) return c;
      c = Integer.compare(b.totalHits, a.totalHits);
      if (c != 0) return c;
      c = a.sample.surface().compareTo(b.sample.surface());
      if (c != 0) return c;
      c = a.sample.mc125Class().compareTo(b.sample.mc125Class());
      if (c != 0) return c;
      c = a.sample.member().compareTo(b.sample.member());
      if (c != 0) return c;
      return a.sample.descriptor().compareTo(b.sample.descriptor());
    });
    List<EraDeltaModels.AggregateApiRef> out = new ArrayList<>(list.size());
    for (int i = 0; i < list.size(); i++) {
      AggAccum a = list.get(i);
      out.add(new EraDeltaModels.AggregateApiRef(
          i + 1, a.mods.size(), a.totalHits, a.sample.surface(), a.refKinds,
          a.sample.mc125Class(), a.sample.mc125ObfClass(), a.sample.member(),
          a.sample.descriptor(), a.cls, a.mods));
    }
    return out;
  }

  private static Map<String, ClassNode> parseModClasses(ScanModels.ArchiveUnit unit) {
    Map<String, ClassNode> nodes = new TreeMap<>();
    for (byte[] raw : unit.classes().values()) {
      try {
        ClassNode node = new ClassNode();
        new ClassReader(raw).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        nodes.put(node.name, node);
      } catch (Exception ignored) {
        // Skip malformed class entry.
      }
    }
    return nodes;
  }

  private static void inspectClass(
      ClassNode node,
      Map<String, ClassNode> modNodes,
      EraJarIndex mc125,
      EraDeltaClassifier classifier,
      Map<EraDeltaModels.RefKey, RefAccum> out) {
    if (mc125.clientRawMembers.containsKey(node.name)) {
      String named = mc125.mappings.clientToNamed.getOrDefault(node.name, node.name);
      record(out, new EraDeltaModels.RefKey(
              "vanilla", "base-class-edit", named, node.name, "<class>", "-"),
          classifier.classifyVanillaClass(named), node.name);
    }
    if (node.superName != null && !modNodes.containsKey(node.superName)) {
      recordTypeRef("extends", node.superName, node.name, mc125, classifier, out);
    }
    if (node.interfaces != null) {
      for (String iface : node.interfaces) {
        if (!modNodes.containsKey(iface)) {
          recordTypeRef("implements", iface, node.name, mc125, classifier, out);
        }
      }
    }
    if (node.methods == null) return;
    Set<String> loaderParents = EraDeltaHierarchy.collectLoaderParents(node, modNodes);
    String nearestVanilla = EraDeltaHierarchy.findNearestVanillaSuper(node, modNodes, mc125);
    for (MethodNode mn : node.methods) {
      inspectOverride(node, mn, modNodes, loaderParents, nearestVanilla, mc125, classifier, out);
      inspectBody(node, mn, modNodes, mc125, classifier, out);
    }
  }

  private static void recordTypeRef(
      String refKind,
      String targetObf,
      String site,
      EraJarIndex mc125,
      EraDeltaClassifier classifier,
      Map<EraDeltaModels.RefKey, RefAccum> out) {
    if (mc125.clientRawMembers.containsKey(targetObf)) {
      String named = mc125.mappings.clientToNamed.getOrDefault(targetObf, targetObf);
      record(out, new EraDeltaModels.RefKey("vanilla", refKind, named, targetObf, "<class>", "-"),
          classifier.classifyVanillaClass(named), site);
      return;
    }
    String loader = EraDeltaLoaderHooks.loaderSurfaceOf(targetObf);
    if (loader != null) {
      record(out, new EraDeltaModels.RefKey(loader, refKind, targetObf, "-", "<class>", "-"),
          classifier.classifyNonVanilla(loader, targetObf, "<class>", "-"), site);
    }
  }

  private static void inspectOverride(
      ClassNode node,
      MethodNode mn,
      Map<String, ClassNode> modNodes,
      Set<String> loaderParents,
      String nearestVanilla,
      EraJarIndex mc125,
      EraDeltaClassifier classifier,
      Map<EraDeltaModels.RefKey, RefAccum> out) {
    if ("<init>".equals(mn.name) || "<clinit>".equals(mn.name)) return;
    if ((mn.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != 0) return;
    String site = node.name + "#" + mn.name;
    String rawKey = "m:" + mn.name + ":" + mn.desc;
    String vanDecl = EraDeltaHierarchy.findDeclaringVanillaSuper(node, modNodes, mc125, rawKey);
    if (vanDecl != null) {
      String namedCls = mc125.mappings.clientToNamed.getOrDefault(vanDecl, vanDecl);
      String namedMethod = mc125.resolveClientMethodName(vanDecl, mn.name, mn.desc);
      String namedDesc = TinyMappings.remapDescriptor(mn.desc, mc125.mappings.clientToNamed);
      record(out, new EraDeltaModels.RefKey(
              "vanilla", "override", namedCls, vanDecl, namedMethod, namedDesc),
          classifier.classifyVanillaMember(namedCls, "m", namedMethod, namedDesc), site);
      return;
    }
    String loaderOwner = EraDeltaLoaderHooks.resolveLoaderCallbackOwner(mn.name, loaderParents);
    if (loaderOwner != null) {
      String surf = EraDeltaLoaderHooks.loaderSurfaceOf(loaderOwner);
      String namedDesc = TinyMappings.remapDescriptor(mn.desc, mc125.mappings.clientToNamed);
      record(out, new EraDeltaModels.RefKey(surf, "override", loaderOwner, "-", mn.name, namedDesc),
          classifier.classifyNonVanilla(surf, loaderOwner, mn.name, namedDesc), site);
      return;
    }
    if (nearestVanilla != null && EraDeltaLoaderHooks.isForgeVanillaHookOverride(mn.name)) {
      String rawNamed = mc125.mappings.clientToNamed.getOrDefault(nearestVanilla, nearestVanilla);
      String canonCls = EraDeltaLoaderHooks.canonicalHookOwner(rawNamed, mn.name, mc125);
      String canonObf = mc125.mappings.namedToClient.getOrDefault(canonCls, nearestVanilla);
      String namedDesc = TinyMappings.remapDescriptor(mn.desc, mc125.mappings.clientToNamed);
      record(out, new EraDeltaModels.RefKey(
              "forge-hook", "override", canonCls, canonObf, mn.name, namedDesc),
          classifier.classifyNonVanilla("forge-hook", canonCls, mn.name, namedDesc), site);
    }
  }

  private static void inspectBody(
      ClassNode node,
      MethodNode mn,
      Map<String, ClassNode> modNodes,
      EraJarIndex mc125,
      EraDeltaClassifier classifier,
      Map<EraDeltaModels.RefKey, RefAccum> out) {
    if (mn.instructions == null) return;
    String site = node.name + "#" + mn.name;
    for (AbstractInsnNode insn = mn.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      if (insn instanceof FieldInsnNode fi) {
        String kind = (fi.getOpcode() == Opcodes.GETFIELD || fi.getOpcode() == Opcodes.GETSTATIC)
            ? "field-read" : "field-write";
        recordMemberInsn(kind, "f", fi.owner, fi.name, fi.desc, site, modNodes, mc125,
            classifier, out);
      } else if (insn instanceof MethodInsnNode mi) {
        recordMemberInsn("method-call", "m", mi.owner, mi.name, mi.desc, site, modNodes, mc125,
            classifier, out);
      }
    }
  }

  private static void recordMemberInsn(
      String refKind,
      String memKind,
      String owner,
      String name,
      String desc,
      String site,
      Map<String, ClassNode> modNodes,
      EraJarIndex mc125,
      EraDeltaClassifier classifier,
      Map<EraDeltaModels.RefKey, RefAccum> out) {
    if (owner.startsWith("[")) return;
    String targetObf = owner;
    String rawKey = memKind + ":" + name + ":" + desc;
    if (modNodes.containsKey(owner)) {
      if (EraDeltaHierarchy.declaresInMod(owner, modNodes, rawKey)) return;
      targetObf = EraDeltaHierarchy.findExternalSuper(owner, modNodes, mc125);
      if (targetObf == null) return;
    }
    if (mc125.clientRawMembers.containsKey(targetObf)) {
      String decl = mc125.findClientDeclaringClass(targetObf, rawKey);
      if (decl != null) {
        String namedCls = mc125.mappings.clientToNamed.getOrDefault(decl, decl);
        String namedMem = "f".equals(memKind)
            ? mc125.mappings.clientFieldToNamed.getOrDefault(decl + "#" + name + ":" + desc, name)
            : mc125.resolveClientMethodName(decl, name, desc);
        String namedDesc = TinyMappings.remapDescriptor(desc, mc125.mappings.clientToNamed);
        record(out, new EraDeltaModels.RefKey("vanilla", refKind, namedCls, decl, namedMem,
                namedDesc),
            classifier.classifyVanillaMember(namedCls, memKind, namedMem, namedDesc), site);
      } else if (!("m".equals(memKind) && OBJECT_METHODS.contains(name))) {
        String rawNamed = mc125.mappings.clientToNamed.getOrDefault(targetObf, targetObf);
        String canonCls = EraDeltaLoaderHooks.canonicalHookOwner(rawNamed, name, mc125);
        String canonObf = mc125.mappings.namedToClient.getOrDefault(canonCls, targetObf);
        String namedDesc = TinyMappings.remapDescriptor(desc, mc125.mappings.clientToNamed);
        record(out, new EraDeltaModels.RefKey("forge-hook", refKind, canonCls, canonObf, name,
                namedDesc),
            classifier.classifyNonVanilla("forge-hook", canonCls, name, namedDesc), site);
      }
      return;
    }
    String loader = EraDeltaLoaderHooks.loaderSurfaceOf(targetObf);
    if (loader != null) {
      String namedDesc = TinyMappings.remapDescriptor(desc, mc125.mappings.clientToNamed);
      record(out, new EraDeltaModels.RefKey(loader, refKind, targetObf, "-", name, namedDesc),
          classifier.classifyNonVanilla(loader, targetObf, name, namedDesc), site);
    }
  }

  private static void record(
      Map<EraDeltaModels.RefKey, RefAccum> out,
      EraDeltaModels.RefKey key,
      EraDeltaModels.Classification cls,
      String site) {
    RefAccum acc = out.computeIfAbsent(key, k -> new RefAccum(cls));
    acc.hits++;
    acc.sites.add(site);
  }

  private static final class RefAccum {
    final EraDeltaModels.Classification cls;
    int hits;
    final Set<String> sites = new TreeSet<>();

    RefAccum(EraDeltaModels.Classification cls) {
      this.cls = cls;
    }
  }

  private static final class AggAccum {
    final EraDeltaModels.RefKey sample;
    final EraDeltaModels.Classification cls;
    final Set<String> mods = new TreeSet<>();
    final Set<String> refKinds = new TreeSet<>();
    int totalHits;

    AggAccum(EraDeltaModels.RefKey sample, EraDeltaModels.Classification cls) {
      this.sample = sample;
      this.cls = cls;
    }
  }
}
