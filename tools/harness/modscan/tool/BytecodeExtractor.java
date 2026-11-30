import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Extracts class-level mod metadata (entry classes, Block/Item/Entity/TileEntity/Packet
 * subclasses resolved against version-appropriate vanilla hierarchies) and delegates annotations
 * to {@link AnnotationExtractor} and method call extraction to {@link BytecodeCallExtractor}.
 */
final class BytecodeExtractor {
  private static final Set<String> BLOCK_ROOTS = Set.of(
      "uu", "pb", "net/minecraft/class_17",
      "net/modificationstation/stationapi/api/template/block/TemplateBlock",
      "net/modificationstation/stationapi/api/template/block/TemplateBlockWithEntity",
      "net/modificationstation/stationapi/api/template/block/TemplatePlantBlock",
      "net/modificationstation/stationapi/api/template/block/TemplateSlabBlock",
      "net/modificationstation/stationapi/api/template/block/TemplateStairsBlock",
      "net/modificationstation/stationapi/api/template/block/TemplateDoorBlock",
      "net/modificationstation/stationapi/api/template/block/TemplateTranslucentBlock");
  private static final Set<String> ITEM_ROOTS = Set.of(
      "gm", "yr", "net/minecraft/class_124",
      "net/modificationstation/stationapi/api/template/item/TemplateItem",
      "net/modificationstation/stationapi/api/template/item/TemplateBlockItem",
      "net/modificationstation/stationapi/api/template/item/TemplateFoodItem",
      "net/modificationstation/stationapi/api/template/item/TemplateToolItem");
  private static final Set<String> ENTITY_ROOTS = Set.of(
      "sn", "nn", "net/minecraft/class_57", "net/minecraft/class_127");
  private static final Set<String> TILE_ROOTS = Set.of(
      "ow", "kw", "net/minecraft/class_55");

  private BytecodeExtractor() {
  }

  static ScanModels.BytecodeInventory extract(
      ScanModels.ArchiveUnit unit, VanillaBaseline baseline) {
    Set<String> modClasses = new TreeSet<>();
    Set<String> blocks = new TreeSet<>();
    Set<String> items = new TreeSet<>();
    Set<String> entities = new TreeSet<>();
    Set<String> tileEntities = new TreeSet<>();
    Set<String> packets = new TreeSet<>();
    Set<String> deps = new TreeSet<>();
    Set<String> mixinTargets = new TreeSet<>();
    Set<String> loaderHints = new TreeSet<>();
    List<ScanModels.IdClaim> claims = new ArrayList<>();
    String versionHint = "";

    List<ClassNode> nodes = new ArrayList<>();
    boolean looks125 = unit.textEntries().containsKey("mcmod.info");
    boolean looksFabric = unit.textEntries().containsKey("fabric.mod.json");
    Map<String, String> modSupers = new HashMap<>();
    for (byte[] raw : unit.classes().values()) {
      ClassNode node = new ClassNode();
      try {
        new ClassReader(raw).accept(node, ClassReader.SKIP_DEBUG);
        nodes.add(node);
        if (node.superName != null) {
          modSupers.put(node.name, node.superName);
          if ("forge/NetworkMod".equals(node.superName) || "agy".equals(node.superName)) {
            looks125 = true;
          }
        }
        if (node.interfaces != null && (node.interfaces.contains("forge/IPacketHandler")
            || node.interfaces.contains("forge/IConnectionHandler"))) {
          looks125 = true;
        }
        if (!looks125 && hasMc125Calls(node)) {
          looks125 = true;
        }
      } catch (Exception ignored) {
        // Malformed class file entry.
      }
    }
    Map<String, String> superMap = new HashMap<>(
        looksFabric ? Map.of() : (looks125 ? baseline.mc125SuperMap : baseline.b173SuperMap));
    superMap.putAll(modSupers);

    for (ClassNode node : nodes) {
      inspectClassHeader(node, superMap, modClasses, blocks, items, entities, tileEntities,
          packets, deps, mixinTargets, loaderHints);
    }
    String ownerMod = modClasses.isEmpty() ? unit.displayName() : modClasses.iterator().next();
    BytecodeCallExtractor.Sink sink = new BytecodeCallExtractor.Sink(
        unit, ownerMod, blocks, items, entities, tileEntities, packets, deps, loaderHints, claims);
    for (ClassNode node : nodes) {
      AnnotationExtractor.extractMlProps(unit, ownerMod, node, claims);
      if (node.methods == null) continue;
      for (MethodNode method : node.methods) {
        if (method.instructions == null) continue;
        if (versionHint.isEmpty()
            && ("Version".equals(method.name) || "getVersion".equals(method.name))
            && "()Ljava/lang/String;".equals(method.desc)) {
          String ver = singleReturnString(method);
          if (ver != null) versionHint = ver;
        }
        BytecodeCallExtractor.scanMethod(node, method, sink);
      }
    }
    return new ScanModels.BytecodeInventory(modClasses, blocks, items, entities, tileEntities,
        packets, deps, mixinTargets, loaderHints, claims, versionHint);
  }

  private static void inspectClassHeader(
      ClassNode node,
      Map<String, String> superMap,
      Set<String> modClasses,
      Set<String> blocks,
      Set<String> items,
      Set<String> entities,
      Set<String> tileEntities,
      Set<String> packets,
      Set<String> deps,
      Set<String> mixinTargets,
      Set<String> loaderHints) {
    boolean isMixin = AnnotationExtractor.isMixin(node);
    if (isMixin) {
      AnnotationExtractor.extractMixinTargets(node, mixinTargets);
    }
    String simple = simpleName(node.name);
    if (simple.startsWith("mod_") || "BaseMod".equals(node.superName)
        || "BaseModMp".equals(node.superName) || "forge/NetworkMod".equals(node.superName)) {
      modClasses.add(node.name);
    }
    if ("BaseMod".equals(node.superName)) loaderHints.add("ModLoader");
    if ("BaseModMp".equals(node.superName)) {
      loaderHints.add("ModLoaderMp");
      deps.add("ModLoaderMp");
      packets.add("0xE6:Packet230ModLoader");
    }
    if ("forge/NetworkMod".equals(node.superName)) {
      loaderHints.add("Forge-1.2.5");
      deps.add("Forge");
    }
    if (!isMixin) {
      if (inherits(node.name, superMap, BLOCK_ROOTS)) blocks.add(node.name);
      if (inherits(node.name, superMap, ITEM_ROOTS)) items.add(node.name);
      if (inherits(node.name, superMap, ENTITY_ROOTS)) entities.add(node.name);
      if (inherits(node.name, superMap, TILE_ROOTS)) tileEntities.add(node.name);
      if ("ki".equals(node.superName) || "net/minecraft/class_169".equals(node.superName)) {
        packets.add("packet:" + node.name);
      }
    }
    if (node.interfaces != null) {
      for (String iface : node.interfaces) {
        if (iface.startsWith("forge/")) {
          loaderHints.add("Forge");
          deps.add("Forge");
        }
        if (iface.equals("forge/IPacketHandler") || iface.equals("forge/IConnectionHandler")) {
          packets.add("0xFA:Packet250CustomPayload");
        }
        if (iface.contains("stationapi/api/network/packet/ManagedPacket")) {
          packets.add("stapi:" + node.name);
        }
        if (iface.startsWith("codechicken/core/")) deps.add("CodeChickenCore");
      }
    }
  }

  private static boolean inherits(String cls, Map<String, String> superMap, Set<String> roots) {
    String cur = superMap.get(cls);
    for (int depth = 0; cur != null && depth < 14; depth++) {
      if (roots.contains(cur)) return true;
      cur = superMap.get(cur);
    }
    return false;
  }

  private static boolean hasMc125Calls(ClassNode node) {
    if (node.methods == null) return false;
    for (MethodNode m : node.methods) {
      if (m.instructions == null) continue;
      for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) {
        if (i instanceof MethodInsnNode call && "ModLoader".equals(call.owner)
            && ("registerBlock".equals(call.name) || "registerTileEntity".equals(call.name)
                || "registerEntityID".equals(call.name) || "addName".equals(call.name)
                || "addRecipe".equals(call.name))) {
          return true;
        }
      }
    }
    return false;
  }

  private static String singleReturnString(MethodNode method) {
    String found = null;
    for (AbstractInsnNode insn = method.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof String s) found = s;
    }
    return found;
  }

  private static String simpleName(String internal) {
    int idx = internal.lastIndexOf('/');
    return idx >= 0 ? internal.substring(idx + 1) : internal;
  }
}
