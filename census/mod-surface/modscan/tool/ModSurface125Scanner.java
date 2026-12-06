import java.util.ArrayList;
import java.util.HashMap;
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
 * Extracts every vanilla Minecraft 1.2.5 class, field, method, override, and reflective or
 * Mixin/Calamus target touched by client and server 1.2.5 mod archives, keyed by RetroMCP 1.2.5
 * names.
 */
final class ModSurface125Scanner {
  private final ModSurface125Index index;

  ModSurface125Scanner(ModSurface125Index index) {
    this.index = index;
  }

  private static final class Ctx {
    final Map<String, ClassNode> modNodes;
    final Map<String, ClassNode> jar;
    final Map<String, Set<String>> mems;
    final Map<String, String> c2n;
    final Map<String, String> f2n;
    final Map<String, String> m2n;
    final String modGroupId;
    final String archiveId;
    final Map<String, Set<String>> surfaceToMods;
    final Map<String, Set<String>> surfaceToArchives;

    Ctx(Map<String, ClassNode> modNodes, Map<String, ClassNode> jar,
        Map<String, Set<String>> mems, Map<String, String> c2n, Map<String, String> f2n,
        Map<String, String> m2n, String modGroupId, String archiveId,
        Map<String, Set<String>> surfaceToMods, Map<String, Set<String>> surfaceToArchives) {
      this.modNodes = modNodes;
      this.jar = jar;
      this.mems = mems;
      this.c2n = c2n;
      this.f2n = f2n;
      this.m2n = m2n;
      this.modGroupId = modGroupId;
      this.archiveId = archiveId;
      this.surfaceToMods = surfaceToMods;
      this.surfaceToArchives = surfaceToArchives;
    }

    void emit(String surface, String kind) {
      String key = surface + "\t" + kind;
      addToSet(surfaceToMods, key, modGroupId);
      addToSet(surfaceToArchives, key, archiveId);
    }

    void emitMember(String surf, String kind) {
      int hash = surf.indexOf('#');
      if (hash > 0) {
        emit(surf.substring(0, hash), "class");
      }
      emit(surf, kind);
    }

    String resolveVanilla(String owner, String rawKey) {
      String target = ModSurface125Index.resolveTarget(owner, rawKey, modNodes, jar);
      return target == null ? null : ModSurface125Index.findDeclaring(target, rawKey, jar, mems);
    }
  }

  void scanArchive(
      ScanModels.ArchiveUnit unit, boolean clientSide, String modGroupId,
      Map<String, Set<String>> surfaceToMods, Map<String, Set<String>> surfaceToArchives) {
    Map<String, ClassNode> modNodes = ModSurface125Index.parseModClasses(unit);
    Ctx ctx = new Ctx(modNodes,
        clientSide ? index.clientJar : index.serverJar,
        clientSide ? index.clientMembers : index.serverMembers,
        clientSide ? index.mappings.clientToNamed : index.mappings.serverToNamed,
        clientSide ? index.mappings.clientFieldToNamed : index.mappings.serverFieldToNamed,
        clientSide ? index.mappings.clientMethodToNamed : index.mappings.serverMethodToNamed,
        modGroupId, unit.archiveId(), surfaceToMods, surfaceToArchives);
    for (ClassNode cn : modNodes.values()) {
      if (ctx.jar.containsKey(cn.name)) {
        inspectOverwritten(cn, ctx.jar.get(cn.name), ctx);
      } else {
        inspectClass(cn, ctx);
      }
    }
  }

  void scanIntermediaryArchive(
      ScanModels.ArchiveUnit unit, final String modGroupId,
      final Map<String, Set<String>> surfaceToMods,
      final Map<String, Set<String>> surfaceToArchives) {
    if (index.inter == null) {
      return;
    }
    final String archiveId = unit.archiveId();
    Map<String, ClassNode> modNodes = ModSurface125Index.parseModClasses(unit);
    for (ClassNode cn : modNodes.values()) {
      if (!index.inter.interToNamed.containsKey(cn.name)) {
        List<String> parents = new ArrayList<String>();
        if (cn.superName != null) {
          parents.add(cn.superName);
        }
        if (cn.interfaces != null) {
          parents.addAll(cn.interfaces);
        }
        index.inter.bridgeSupers.put(cn.name, parents);
      }
    }
    ModSurfaceB173Scanner.Sink sink = new ModSurfaceB173Scanner.Sink() {
      @Override
      public void record(String surface, String kind) {
        String key = surface + "\t" + kind;
        addToSet(surfaceToMods, key, modGroupId);
        addToSet(surfaceToArchives, key, archiveId);
      }

      @Override
      public void recordMember(String memberSurface, String kind) {
        int hash = memberSurface.indexOf('#');
        if (hash > 0) {
          record(memberSurface.substring(0, hash), "class");
        }
        record(memberSurface, kind);
      }
    };
    ModSurfaceB173Scanner.scanIntermediary(modNodes, index.inter, sink);
  }

  private void inspectOverwritten(ClassNode cn, ClassNode vanillaCn, Ctx ctx) {
    ctx.emit(ModSurface125Index.mapOrSelf(ctx.c2n, cn.name), "class");
    Map<String, MethodNode> vanillaMethods = new HashMap<String, MethodNode>();
    if (vanillaCn.methods != null) {
      for (MethodNode vm : vanillaCn.methods) {
        vanillaMethods.put(vm.name + ":" + vm.desc, vm);
      }
    }
    if (cn.methods == null) {
      return;
    }
    for (MethodNode mn : cn.methods) {
      MethodNode vm = vanillaMethods.get(mn.name + ":" + mn.desc);
      if (vm == null) {
        inspectOverride(cn, mn, ctx);
        inspectBody(cn, mn, null, ctx);
      } else if (!ModSurfaceB173ObfScan.methodFingerprint(mn)
          .equals(ModSurfaceB173ObfScan.methodFingerprint(vm))) {
        if (!"<init>".equals(mn.name) && !"<clinit>".equals(mn.name)) {
          ctx.emitMember(ModSurfaceB173ObfScan.formatMethod(
              cn.name, mn.name, mn.desc, ctx.jar, ctx.c2n, ctx.m2n), "override");
        }
        inspectBody(cn, mn, ModSurfaceB173ObfScan.collectVanillaRefs(
            vm, ctx.jar, ctx.mems, ctx.c2n, ctx.f2n, ctx.m2n), ctx);
      }
    }
  }

  private void inspectClass(ClassNode cn, Ctx ctx) {
    if (cn.superName != null && ctx.jar.containsKey(cn.superName)) {
      ctx.emit(ModSurface125Index.mapOrSelf(ctx.c2n, cn.superName), "class");
    }
    if (cn.interfaces != null) {
      for (String iface : cn.interfaces) {
        if (ctx.jar.containsKey(iface)) {
          ctx.emit(ModSurface125Index.mapOrSelf(ctx.c2n, iface), "class");
        }
      }
    }
    if (cn.methods == null) {
      return;
    }
    for (MethodNode mn : cn.methods) {
      inspectOverride(cn, mn, ctx);
      inspectBody(cn, mn, null, ctx);
    }
  }

  private void inspectOverride(ClassNode cn, MethodNode mn, Ctx ctx) {
    if ("<init>".equals(mn.name) || "<clinit>".equals(mn.name)
        || (mn.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != 0) {
      return;
    }
    String rawKey = "m:" + mn.name + ":" + mn.desc;
    String decl = ModSurface125Index.findDeclaringVanillaSuper(
        cn, ctx.modNodes, ctx.jar, ctx.mems, rawKey);
    if (decl != null) {
      ctx.emitMember(ModSurfaceB173ObfScan.formatMethod(
          decl, mn.name, mn.desc, ctx.jar, ctx.c2n, ctx.m2n), "override");
    }
  }

  private void inspectBody(ClassNode cn, MethodNode mn, Set<String> skipRefs, Ctx ctx) {
    if (mn.instructions == null) {
      return;
    }
    for (String target : ModSurface125Reflect.extract(
        cn, mn, ctx.jar, ctx.c2n, ctx.f2n, ctx.m2n)) {
      if (skipRefs == null || !skipRefs.contains("r:" + target)) {
        ctx.emitMember(target, "reflect");
      }
    }
    for (AbstractInsnNode insn = mn.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      if (insn instanceof TypeInsnNode) {
        emitClassIfNew(((TypeInsnNode) insn).desc, skipRefs, ctx);
      } else if (insn instanceof LdcInsnNode && ((LdcInsnNode) insn).cst instanceof Type) {
        emitClassIfNew(((Type) ((LdcInsnNode) insn).cst).getInternalName(), skipRefs, ctx);
      } else if (insn instanceof FieldInsnNode) {
        FieldInsnNode fi = (FieldInsnNode) insn;
        String decl = ctx.resolveVanilla(fi.owner, "f:" + fi.name + ":" + fi.desc);
        if (decl != null) {
          String surf = ModSurfaceB173ObfScan.formatField(
              decl, fi.name, fi.desc, ctx.c2n, ctx.f2n);
          if (skipRefs == null || !skipRefs.contains("f:" + surf)) {
            ctx.emitMember(surf, "field");
          }
        }
      } else if (insn instanceof MethodInsnNode) {
        MethodInsnNode mi = (MethodInsnNode) insn;
        String decl = ctx.resolveVanilla(mi.owner, "m:" + mi.name + ":" + mi.desc);
        if (decl != null) {
          String surf = ModSurfaceB173ObfScan.formatMethod(
              decl, mi.name, mi.desc, ctx.jar, ctx.c2n, ctx.m2n);
          if (skipRefs == null || !skipRefs.contains("m:" + surf)) {
            ctx.emitMember(surf, "method");
          }
        }
      }
    }
  }

  private static void emitClassIfNew(String internal, Set<String> skipRefs, Ctx ctx) {
    if (ctx.jar.containsKey(internal)) {
      String named = ModSurface125Index.mapOrSelf(ctx.c2n, internal);
      if (skipRefs == null || !skipRefs.contains("c:" + named)) {
        ctx.emit(named, "class");
      }
    }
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
