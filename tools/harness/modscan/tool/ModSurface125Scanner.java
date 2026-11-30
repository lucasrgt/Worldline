import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.Type;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.TypeInsnNode;

/**
 * Extracts every vanilla Minecraft 1.2.5 class, field, method, override, and reflective target
 * touched by client and server 1.2.5 mod archives, keyed by canonical RetroMCP 1.2.5 names.
 */
final class ModSurface125Scanner {
  private final ModSurface125Index index;

  ModSurface125Scanner(ModSurface125Index index) {
    this.index = index;
  }

  void scanArchive(
      ScanModels.ArchiveUnit unit,
      boolean clientSide,
      String modGroupId,
      Map<String, Set<String>> surfaceToMods,
      Map<String, Set<String>> surfaceToArchives) {
    Map<String, ClassNode> jar = clientSide ? index.clientJar : index.serverJar;
    Map<String, Set<String>> mems = clientSide ? index.clientMembers : index.serverMembers;
    Map<String, String> c2n = clientSide
        ? index.mappings.clientToNamed : index.mappings.serverToNamed;
    Map<String, String> f2n = clientSide
        ? index.mappings.clientFieldToNamed : index.mappings.serverFieldToNamed;
    Map<String, String> m2n = clientSide
        ? index.mappings.clientMethodToNamed : index.mappings.serverMethodToNamed;
    Map<String, ClassNode> modNodes = ModSurface125Index.parseModClasses(unit);

    for (ClassNode cn : modNodes.values()) {
      inspectClass(cn, modNodes, jar, mems, c2n, f2n, m2n, modGroupId,
          unit.archiveId(), surfaceToMods, surfaceToArchives);
    }
  }

  private void inspectClass(
      ClassNode cn,
      Map<String, ClassNode> modNodes,
      Map<String, ClassNode> jar,
      Map<String, Set<String>> mems,
      Map<String, String> c2n,
      Map<String, String> f2n,
      Map<String, String> m2n,
      String modGroupId,
      String archiveId,
      Map<String, Set<String>> surfaceToMods,
      Map<String, Set<String>> surfaceToArchives) {
    if (cn.superName != null && jar.containsKey(cn.superName)) {
      record(ModSurface125Index.mapOrSelf(c2n, cn.superName), "class", modGroupId, archiveId,
          surfaceToMods, surfaceToArchives);
    }
    if (cn.interfaces != null) {
      for (String iface : cn.interfaces) {
        if (jar.containsKey(iface)) {
          record(ModSurface125Index.mapOrSelf(c2n, iface), "class", modGroupId, archiveId,
              surfaceToMods, surfaceToArchives);
        }
      }
    }
    if (cn.methods == null) {
      return;
    }
    for (MethodNode mn : cn.methods) {
      inspectOverride(cn, mn, modNodes, jar, mems, c2n, m2n, modGroupId, archiveId,
          surfaceToMods, surfaceToArchives);
      inspectBody(cn, mn, modNodes, jar, mems, c2n, f2n, m2n, modGroupId, archiveId,
          surfaceToMods, surfaceToArchives);
    }
  }

  private void inspectOverride(
      ClassNode cn,
      MethodNode mn,
      Map<String, ClassNode> modNodes,
      Map<String, ClassNode> jar,
      Map<String, Set<String>> mems,
      Map<String, String> c2n,
      Map<String, String> m2n,
      String modGroupId,
      String archiveId,
      Map<String, Set<String>> surfaceToMods,
      Map<String, Set<String>> surfaceToArchives) {
    if ("<init>".equals(mn.name) || "<clinit>".equals(mn.name)) {
      return;
    }
    if ((mn.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != 0) {
      return;
    }
    String rawKey = "m:" + mn.name + ":" + mn.desc;
    String decl = ModSurface125Index.findDeclaringVanillaSuper(cn, modNodes, jar, mems, rawKey);
    if (decl == null) {
      return;
    }
    String namedCls = ModSurface125Index.mapOrSelf(c2n, decl);
    String namedMethod = EraJarIndex.resolveMethodName(decl, mn.name, mn.desc, jar, m2n);
    String namedDesc = TinyMappings.remapDescriptor(mn.desc, c2n);
    record(namedCls, "class", modGroupId, archiveId, surfaceToMods, surfaceToArchives);
    record(namedCls + "#" + namedMethod + ":" + namedDesc, "override", modGroupId, archiveId,
        surfaceToMods, surfaceToArchives);
  }

  private void inspectBody(
      ClassNode cn,
      MethodNode mn,
      Map<String, ClassNode> modNodes,
      Map<String, ClassNode> jar,
      Map<String, Set<String>> mems,
      Map<String, String> c2n,
      Map<String, String> f2n,
      Map<String, String> m2n,
      String modGroupId,
      String archiveId,
      Map<String, Set<String>> surfaceToMods,
      Map<String, Set<String>> surfaceToArchives) {
    if (mn.instructions == null) {
      return;
    }
    List<String> reflected = ModSurface125Reflect.extract(cn, mn, jar, c2n, f2n, m2n);
    for (String target : reflected) {
      String cls = target.substring(0, target.indexOf('#'));
      record(cls, "class", modGroupId, archiveId, surfaceToMods, surfaceToArchives);
      record(target, "reflect", modGroupId, archiveId, surfaceToMods, surfaceToArchives);
    }
    for (AbstractInsnNode insn = mn.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      if (insn instanceof TypeInsnNode) {
        String desc = ((TypeInsnNode) insn).desc;
        if (jar.containsKey(desc)) {
          record(ModSurface125Index.mapOrSelf(c2n, desc), "class", modGroupId, archiveId,
              surfaceToMods, surfaceToArchives);
        }
      } else if (insn instanceof LdcInsnNode && ((LdcInsnNode) insn).cst instanceof Type) {
        String internal = ((Type) ((LdcInsnNode) insn).cst).getInternalName();
        if (jar.containsKey(internal)) {
          record(ModSurface125Index.mapOrSelf(c2n, internal), "class", modGroupId, archiveId,
              surfaceToMods, surfaceToArchives);
        }
      } else if (insn instanceof FieldInsnNode) {
        recordField((FieldInsnNode) insn, modNodes, jar, mems, c2n, f2n, modGroupId, archiveId,
            surfaceToMods, surfaceToArchives);
      } else if (insn instanceof MethodInsnNode) {
        recordMethod((MethodInsnNode) insn, modNodes, jar, mems, c2n, m2n, modGroupId, archiveId,
            surfaceToMods, surfaceToArchives);
      }
    }
  }

  private void recordField(
      FieldInsnNode fi,
      Map<String, ClassNode> modNodes,
      Map<String, ClassNode> jar,
      Map<String, Set<String>> mems,
      Map<String, String> c2n,
      Map<String, String> f2n,
      String modGroupId,
      String archiveId,
      Map<String, Set<String>> surfaceToMods,
      Map<String, Set<String>> surfaceToArchives) {
    String rawKey = "f:" + fi.name + ":" + fi.desc;
    String target = ModSurface125Index.resolveTarget(fi.owner, rawKey, modNodes, jar);
    if (target == null) {
      return;
    }
    String decl = ModSurface125Index.findDeclaring(target, rawKey, jar, mems);
    if (decl == null) {
      return;
    }
    String namedCls = ModSurface125Index.mapOrSelf(c2n, decl);
    String namedField = ModSurface125Index.mapOrSelf(
        f2n, decl + "#" + fi.name + ":" + fi.desc, fi.name);
    String namedDesc = TinyMappings.remapDescriptor(fi.desc, c2n);
    record(namedCls, "class", modGroupId, archiveId, surfaceToMods, surfaceToArchives);
    record(namedCls + "#" + namedField + ":" + namedDesc, "field", modGroupId, archiveId,
        surfaceToMods, surfaceToArchives);
  }

  private void recordMethod(
      MethodInsnNode mi,
      Map<String, ClassNode> modNodes,
      Map<String, ClassNode> jar,
      Map<String, Set<String>> mems,
      Map<String, String> c2n,
      Map<String, String> m2n,
      String modGroupId,
      String archiveId,
      Map<String, Set<String>> surfaceToMods,
      Map<String, Set<String>> surfaceToArchives) {
    String rawKey = "m:" + mi.name + ":" + mi.desc;
    String target = ModSurface125Index.resolveTarget(mi.owner, rawKey, modNodes, jar);
    if (target == null) {
      return;
    }
    String decl = ModSurface125Index.findDeclaring(target, rawKey, jar, mems);
    if (decl == null) {
      return;
    }
    String namedCls = ModSurface125Index.mapOrSelf(c2n, decl);
    String namedMethod = EraJarIndex.resolveMethodName(decl, mi.name, mi.desc, jar, m2n);
    String namedDesc = TinyMappings.remapDescriptor(mi.desc, c2n);
    record(namedCls, "class", modGroupId, archiveId, surfaceToMods, surfaceToArchives);
    record(namedCls + "#" + namedMethod + ":" + namedDesc, "method", modGroupId, archiveId,
        surfaceToMods, surfaceToArchives);
  }

  private static void record(
      String surface,
      String kind,
      String modGroupId,
      String archiveId,
      Map<String, Set<String>> surfaceToMods,
      Map<String, Set<String>> surfaceToArchives) {
    String key = surface + "\t" + kind;
    addToSet(surfaceToMods, key, modGroupId);
    addToSet(surfaceToArchives, key, archiveId);
  }

  private static void addToSet(Map<String, Set<String>> map, String key, String value) {
    Set<String> set = map.get(key);
    if (set == null) {
      set = new TreeSet<String>();
      map.put(key, set);
    }
    set.add(value);
  }
}
