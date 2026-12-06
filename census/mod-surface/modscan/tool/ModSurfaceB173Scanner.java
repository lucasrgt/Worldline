import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import jdk.internal.org.objectweb.asm.ClassReader;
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
 * Extracts every vanilla Beta 1.7.3 class, field, method, override, and reflection/Mixin target
 * touched by obfuscated client/server mods, jar-mods, and Babric/StationAPI mods.
 */
final class ModSurfaceB173Scanner {
  interface Sink {
    void record(String surface, String kind);
    void recordMember(String memberSurface, String kind);
  }

  private final ModSurfaceB173Index index;

  ModSurfaceB173Scanner(ModSurfaceB173Index index) {
    this.index = index;
  }

  ModSurfaceB173Telemetry scanArchive(
      final ModSurfaceB173Corpus.ArchiveEntry entry,
      final Map<String, Set<String>> surfaceToMods,
      final Map<String, Set<String>> surfaceToDisplay) {
    final ModSurfaceB173Telemetry tel = new ModSurfaceB173Telemetry(entry);
    Sink sink = new Sink() {
      @Override
      public void record(String surface, String kind) {
        String key = surface + "\t" + kind;
        addToSet(surfaceToMods, key, entry.modId);
        addToSet(surfaceToDisplay, key, entry.displayName);
        tel.surfaces.add(key);
        if ("class".equals(kind)) {
          tel.classifyClass(surface, index);
        }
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

    Map<String, ClassNode> modNodes = parseClasses(entry.classes);
    tel.inspectLoadersAndLwjgl(modNodes);
    if (ModSurfaceB173Corpus.NS_INTERMEDIARY.equals(entry.namespace)) {
      scanIntermediary(modNodes, index.inter, sink);
    } else {
      scanObfuscated(modNodes, ModSurfaceB173Corpus.NS_CLIENT.equals(entry.namespace), tel, sink);
    }
    return tel;
  }

  private void scanObfuscated(
      Map<String, ClassNode> modNodes,
      boolean clientSide,
      ModSurfaceB173Telemetry tel,
      Sink sink) {
    Map<String, ClassNode> jar = clientSide ? index.clientJar : index.serverJar;
    Map<String, String> c2n = clientSide
        ? index.mappings.clientToNamed : index.mappings.serverToNamed;
    Map<String, String> m2n = clientSide
        ? index.mappings.clientMethodToNamed : index.mappings.serverMethodToNamed;
    for (ClassNode cn : modNodes.values()) {
      if (jar.containsKey(cn.name)) {
        tel.vanillaOverwrites++;
        ModSurfaceB173ObfScan.inspectOverwrittenVanillaClass(
            cn, jar.get(cn.name), modNodes, clientSide, index, sink);
        continue;
      }
      if (cn.superName != null && jar.containsKey(cn.superName)) {
        sink.record(ModSurface125Index.mapOrSelf(c2n, cn.superName), "class");
      }
      if (cn.interfaces != null) {
        for (String iface : cn.interfaces) {
          if (jar.containsKey(iface)) {
            sink.record(ModSurface125Index.mapOrSelf(c2n, iface), "class");
          }
        }
      }
      if (cn.methods == null) {
        continue;
      }
      for (MethodNode mn : cn.methods) {
        inspectObfOverride(cn, mn, modNodes, clientSide, jar, c2n, m2n, sink);
        ModSurfaceB173ObfScan.inspectMethodBody(cn, mn, modNodes, clientSide, index, sink, null);
      }
    }
  }

  private void inspectObfOverride(
      ClassNode cn, MethodNode mn, Map<String, ClassNode> modNodes, boolean clientSide,
      Map<String, ClassNode> jar, Map<String, String> c2n, Map<String, String> m2n, Sink sink) {
    if ("<init>".equals(mn.name) || "<clinit>".equals(mn.name)
        || (mn.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != 0) {
      return;
    }
    String decl = index.findObfOverrideThroughBridge(
        cn, "m:" + mn.name + ":" + mn.desc, modNodes, clientSide);
    if (decl == null) {
      return;
    }
    String namedCls = ModSurface125Index.mapOrSelf(c2n, decl);
    String namedMethod = EraJarIndex.resolveMethodName(decl, mn.name, mn.desc, jar, m2n);
    String surf = namedCls + "#" + namedMethod + ":" + TinyMappings.remapDescriptor(mn.desc, c2n);
    sink.recordMember(clientSide ? surf : index.inter.canonicalizeServerSurface(surf), "override");
  }

  static void scanIntermediary(
      Map<String, ClassNode> modNodes, ModSurfaceB173Intermediary inter, Sink sink) {
    for (ClassNode cn : modNodes.values()) {
      List<String> mixinTargets = ModSurfaceB173Mixin.extractTargets(cn);
      if (!mixinTargets.isEmpty()) {
        ModSurfaceB173Mixin.inspectMixinMembers(cn, mixinTargets, inter, sink);
      }
      recordInterClass(cn.superName, inter, sink);
      if (cn.interfaces != null) {
        for (String iface : cn.interfaces) {
          recordInterClass(iface, inter, sink);
        }
      }
      if (cn.methods == null) {
        continue;
      }
      for (MethodNode mn : cn.methods) {
        inspectInterOverride(cn, mn, mixinTargets, inter, sink);
        inspectInterBody(cn, mn, mixinTargets, modNodes, inter, sink);
      }
    }
  }

  private static void inspectInterOverride(
      ClassNode cn, MethodNode mn, List<String> mixinTargets,
      ModSurfaceB173Intermediary inter, Sink sink) {
    if ("<init>".equals(mn.name) || "<clinit>".equals(mn.name)
        || (mn.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != 0
        || !mixinTargets.isEmpty()) {
      return;
    }
    String rawKey = "m:" + mn.name + ":" + mn.desc;
    String surf = cn.superName != null ? inter.findDeclaringSurface(cn.superName, rawKey) : null;
    if (surf == null && cn.interfaces != null) {
      for (String iface : cn.interfaces) {
        surf = inter.findDeclaringSurface(iface, rawKey);
        if (surf != null) {
          break;
        }
      }
    }
    if (surf != null) {
      sink.recordMember(surf, "override");
    }
  }

  private static void inspectInterBody(
      ClassNode cn, MethodNode mn, List<String> mixinTargets,
      Map<String, ClassNode> modNodes, ModSurfaceB173Intermediary inter, Sink sink) {
    if (mn.instructions == null) {
      return;
    }
    for (AbstractInsnNode insn = mn.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      if (insn instanceof TypeInsnNode) {
        recordInterClass(((TypeInsnNode) insn).desc, inter, sink);
      } else if (insn instanceof LdcInsnNode && ((LdcInsnNode) insn).cst instanceof Type) {
        recordInterClass(((Type) ((LdcInsnNode) insn).cst).getInternalName(), inter, sink);
      } else if (insn instanceof FieldInsnNode) {
        FieldInsnNode fi = (FieldInsnNode) insn;
        String surf = resolveInterOwner(
            fi.owner, cn.name, mixinTargets, "f:" + fi.name + ":" + fi.desc, modNodes, inter);
        if (surf != null) {
          sink.recordMember(surf, "field");
        }
      } else if (insn instanceof MethodInsnNode) {
        MethodInsnNode mi = (MethodInsnNode) insn;
        String surf = resolveInterOwner(
            mi.owner, cn.name, mixinTargets, "m:" + mi.name + ":" + mi.desc, modNodes, inter);
        if (surf != null) {
          sink.recordMember(surf, "method");
        }
      }
    }
  }

  private static String resolveInterOwner(
      String owner, String selfName, List<String> mixinTargets, String rawKey,
      Map<String, ClassNode> modNodes, ModSurfaceB173Intermediary inter) {
    if (owner == null || owner.startsWith("[")) {
      return null;
    }
    if (owner.equals(selfName) && !mixinTargets.isEmpty()) {
      for (String target : mixinTargets) {
        String s = inter.findDeclaringSurface(target, rawKey);
        if (s != null) {
          return s;
        }
      }
    }
    ClassNode local = modNodes.get(owner);
    if (local != null && ModSurfaceB173Index.hasRawMember(local, rawKey)) {
      return null;
    }
    return inter.findDeclaringSurface(owner, rawKey);
  }

  private static void recordInterClass(
      String interCls, ModSurfaceB173Intermediary inter, Sink sink) {
    String named = interCls == null ? null : inter.interToNamed.get(interCls);
    if (named != null) {
      sink.record(named, "class");
    }
  }

  private static Map<String, ClassNode> parseClasses(Map<String, byte[]> classes) {
    Map<String, ClassNode> nodes = new TreeMap<String, ClassNode>();
    for (byte[] raw : classes.values()) {
      try {
        ClassNode node = new ClassNode();
        new ClassReader(raw).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        nodes.put(node.name, node);
      } catch (Exception ignored) {
        // Ignore malformed entries.
      }
    }
    return nodes;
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
