import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import jdk.internal.org.objectweb.asm.Type;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.IincInsnNode;
import jdk.internal.org.objectweb.asm.tree.IntInsnNode;
import jdk.internal.org.objectweb.asm.tree.JumpInsnNode;
import jdk.internal.org.objectweb.asm.tree.LabelNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.MultiANewArrayInsnNode;
import jdk.internal.org.objectweb.asm.tree.TryCatchBlockNode;
import jdk.internal.org.objectweb.asm.tree.TypeInsnNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

/**
 * Scans obfuscated Beta 1.7.3 mod method bodies and method-diffs jar-mod vanilla class overwrites
 * against the official vanilla JAR so untouched vanilla methods do not pollute mod surfaces.
 */
final class ModSurfaceB173ObfScan {
  private ModSurfaceB173ObfScan() {
  }

  static void inspectOverwrittenVanillaClass(
      ClassNode modCn, ClassNode vanillaCn, Map<String, ClassNode> modNodes,
      boolean clientSide, ModSurfaceB173Index index, ModSurfaceB173Scanner.Sink sink) {
    Map<String, ClassNode> jar = clientSide ? index.clientJar : index.serverJar;
    Map<String, String> c2n = clientSide
        ? index.mappings.clientToNamed : index.mappings.serverToNamed;
    Map<String, String> m2n = clientSide
        ? index.mappings.clientMethodToNamed : index.mappings.serverMethodToNamed;
    String namedCls = ModSurface125Index.mapOrSelf(c2n, modCn.name);
    sink.record(namedCls, "class");

    Map<String, MethodNode> vanillaMethods = new HashMap<String, MethodNode>();
    if (vanillaCn.methods != null) {
      for (MethodNode vm : vanillaCn.methods) {
        vanillaMethods.put(vm.name + ":" + vm.desc, vm);
      }
    }
    if (modCn.methods == null) {
      return;
    }
    for (MethodNode mn : modCn.methods) {
      MethodNode vm = vanillaMethods.get(mn.name + ":" + mn.desc);
      if (vm == null) {
        inspectMethodBody(modCn, mn, modNodes, clientSide, index, sink, null);
      } else if (!methodFingerprint(mn).equals(methodFingerprint(vm))) {
        if (!"<init>".equals(mn.name) && !"<clinit>".equals(mn.name)) {
          String surf = formatMethod(modCn.name, mn.name, mn.desc, jar, c2n, m2n);
          sink.record(clientSide ? surf : index.inter.canonicalizeServerSurface(surf), "override");
        }
        inspectMethodBody(modCn, mn, modNodes, clientSide, index, sink,
            collectVanillaRefs(vm, clientSide, index));
      }
    }
  }

  static void inspectMethodBody(
      ClassNode cn, MethodNode mn, Map<String, ClassNode> modNodes, boolean clientSide,
      ModSurfaceB173Index index, ModSurfaceB173Scanner.Sink sink, Set<String> skipRefs) {
    if (mn.instructions == null) {
      return;
    }
    Map<String, ClassNode> jar = clientSide ? index.clientJar : index.serverJar;
    Map<String, String> c2n = clientSide
        ? index.mappings.clientToNamed : index.mappings.serverToNamed;
    Map<String, String> f2n = clientSide
        ? index.mappings.clientFieldToNamed : index.mappings.serverFieldToNamed;
    Map<String, String> m2n = clientSide
        ? index.mappings.clientMethodToNamed : index.mappings.serverMethodToNamed;

    for (String target : ModSurface125Reflect.extract(cn, mn, jar, c2n, f2n, m2n)) {
      String canon = clientSide ? target : index.inter.canonicalizeServerSurface(target);
      emitIfNew(canon, "reflect", "r:", skipRefs, sink);
    }
    extractMethodReflect(mn, jar, c2n, m2n, clientSide, index, sink, skipRefs);

    for (AbstractInsnNode insn = mn.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      if (insn instanceof TypeInsnNode && jar.containsKey(((TypeInsnNode) insn).desc)) {
        String named = ModSurface125Index.mapOrSelf(c2n, ((TypeInsnNode) insn).desc);
        if (skipRefs == null || !skipRefs.contains("c:" + named)) {
          sink.record(named, "class");
        }
      } else if (insn instanceof LdcInsnNode && ((LdcInsnNode) insn).cst instanceof Type) {
        String in = ((Type) ((LdcInsnNode) insn).cst).getInternalName();
        if (jar.containsKey(in)) {
          String named = ModSurface125Index.mapOrSelf(c2n, in);
          if (skipRefs == null || !skipRefs.contains("c:" + named)) {
            sink.record(named, "class");
          }
        }
      } else if (insn instanceof FieldInsnNode) {
        FieldInsnNode fi = (FieldInsnNode) insn;
        String decl = index.findObfDeclaringThroughBridge(
            fi.owner, "f:" + fi.name + ":" + fi.desc, modNodes, clientSide);
        if (decl != null) {
          String surf = formatField(decl, fi.name, fi.desc, c2n, f2n);
          emitIfNew(clientSide ? surf : index.inter.canonicalizeServerSurface(surf),
              "field", "f:", skipRefs, sink);
        }
      } else if (insn instanceof MethodInsnNode) {
        MethodInsnNode mi = (MethodInsnNode) insn;
        String decl = index.findObfDeclaringThroughBridge(
            mi.owner, "m:" + mi.name + ":" + mi.desc, modNodes, clientSide);
        if (decl != null) {
          String surf = formatMethod(decl, mi.name, mi.desc, jar, c2n, m2n);
          emitIfNew(clientSide ? surf : index.inter.canonicalizeServerSurface(surf),
              "method", "m:", skipRefs, sink);
        }
      }
    }
  }

  private static void emitIfNew(
      String surf, String kind, String prefix, Set<String> skip, ModSurfaceB173Scanner.Sink sink) {
    if (skip == null || !skip.contains(prefix + surf)) {
      sink.recordMember(surf, kind);
    }
  }

  static Set<String> collectVanillaRefs(
      MethodNode vm, boolean clientSide, ModSurfaceB173Index index) {
    Map<String, ClassNode> jar = clientSide ? index.clientJar : index.serverJar;
    Map<String, Set<String>> mems = clientSide ? index.clientMembers : index.serverMembers;
    Map<String, String> c2n = clientSide
        ? index.mappings.clientToNamed : index.mappings.serverToNamed;
    Map<String, String> f2n = clientSide
        ? index.mappings.clientFieldToNamed : index.mappings.serverFieldToNamed;
    Map<String, String> m2n = clientSide
        ? index.mappings.clientMethodToNamed : index.mappings.serverMethodToNamed;
    return collectVanillaRefs(vm, jar, mems, c2n, f2n, m2n);
  }

  static Set<String> collectVanillaRefs(
      MethodNode vm, Map<String, ClassNode> jar, Map<String, Set<String>> mems,
      Map<String, String> c2n, Map<String, String> f2n, Map<String, String> m2n) {
    Set<String> refs = new HashSet<String>();
    if (vm.instructions == null) {
      return refs;
    }
    for (AbstractInsnNode insn = vm.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      if (insn instanceof TypeInsnNode && jar.containsKey(((TypeInsnNode) insn).desc)) {
        refs.add("c:" + ModSurface125Index.mapOrSelf(c2n, ((TypeInsnNode) insn).desc));
      } else if (insn instanceof LdcInsnNode && ((LdcInsnNode) insn).cst instanceof Type) {
        String in = ((Type) ((LdcInsnNode) insn).cst).getInternalName();
        if (jar.containsKey(in)) {
          refs.add("c:" + ModSurface125Index.mapOrSelf(c2n, in));
        }
      } else if (insn instanceof FieldInsnNode && jar.containsKey(((FieldInsnNode) insn).owner)) {
        FieldInsnNode fi = (FieldInsnNode) insn;
        String d = ModSurface125Index.findDeclaring(fi.owner, "f:" + fi.name + ":" + fi.desc, jar, mems);
        if (d != null) {
          refs.add("f:" + formatField(d, fi.name, fi.desc, c2n, f2n));
        }
      } else if (insn instanceof MethodInsnNode && jar.containsKey(((MethodInsnNode) insn).owner)) {
        MethodInsnNode mi = (MethodInsnNode) insn;
        String d = ModSurface125Index.findDeclaring(mi.owner, "m:" + mi.name + ":" + mi.desc, jar, mems);
        if (d != null) {
          refs.add("m:" + formatMethod(d, mi.name, mi.desc, jar, c2n, m2n));
        }
      }
    }
    return refs;
  }

  private static void extractMethodReflect(
      MethodNode mn, Map<String, ClassNode> jar, Map<String, String> c2n, Map<String, String> m2n,
      boolean clientSide, ModSurfaceB173Index index,
      ModSurfaceB173Scanner.Sink sink, Set<String> skipRefs) {
    for (AbstractInsnNode insn = mn.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      if (!(insn instanceof MethodInsnNode)) {
        continue;
      }
      MethodInsnNode mi = (MethodInsnNode) insn;
      if (!"java/lang/Class".equals(mi.owner)
          || (!"getDeclaredMethod".equals(mi.name) && !"getMethod".equals(mi.name))) {
        continue;
      }
      String targetObf = null;
      String methodName = null;
      AbstractInsnNode p = insn.getPrevious();
      for (int s = 0; s < 16 && p != null; s++, p = p.getPrevious()) {
        if (p instanceof LdcInsnNode) {
          Object cst = ((LdcInsnNode) p).cst;
          if (cst instanceof String && methodName == null) {
            methodName = (String) cst;
          } else if (cst instanceof Type && targetObf == null
              && jar.containsKey(((Type) cst).getInternalName())) {
            targetObf = ((Type) cst).getInternalName();
          }
        }
      }
      ClassNode targetCn = targetObf == null || methodName == null ? null : jar.get(targetObf);
      if (targetCn == null || targetCn.methods == null) {
        continue;
      }
      for (MethodNode tm : targetCn.methods) {
        String mapped = EraJarIndex.resolveMethodName(targetObf, tm.name, tm.desc, jar, m2n);
        if (methodName.equals(tm.name) || methodName.equals(mapped)) {
          String surf = ModSurface125Index.mapOrSelf(c2n, targetObf) + "#" + mapped + ":"
              + TinyMappings.remapDescriptor(tm.desc, c2n);
          emitIfNew(clientSide ? surf : index.inter.canonicalizeServerSurface(surf),
              "reflect", "r:", skipRefs, sink);
          break;
        }
      }
    }
  }

  static String formatField(
      String decl, String name, String desc, Map<String, String> c2n, Map<String, String> f2n) {
    String nc = ModSurface125Index.mapOrSelf(c2n, decl);
    String nf = ModSurface125Index.mapOrSelf(f2n, decl + "#" + name + ":" + desc, name);
    return nc + "#" + nf + ":" + TinyMappings.remapDescriptor(desc, c2n);
  }

  static String formatMethod(
      String decl, String name, String desc,
      Map<String, ClassNode> jar, Map<String, String> c2n, Map<String, String> m2n) {
    String nc = ModSurface125Index.mapOrSelf(c2n, decl);
    String nm = EraJarIndex.resolveMethodName(decl, name, desc, jar, m2n);
    return nc + "#" + nm + ":" + TinyMappings.remapDescriptor(desc, c2n);
  }

  static String methodFingerprint(MethodNode mn) {
    if (mn.instructions == null) {
      return "";
    }
    Map<LabelNode, Integer> labels = new HashMap<LabelNode, Integer>();
    int next = 0;
    for (AbstractInsnNode n = mn.instructions.getFirst(); n != null; n = n.getNext()) {
      if (n instanceof LabelNode) {
        labels.put((LabelNode) n, Integer.valueOf(next++));
      }
    }
    StringBuilder sb = new StringBuilder();
    for (AbstractInsnNode n = mn.instructions.getFirst(); n != null; n = n.getNext()) {
      int op = n.getOpcode();
      if (op < 0) {
        continue;
      }
      sb.append(op);
      if (n instanceof FieldInsnNode) {
        FieldInsnNode fi = (FieldInsnNode) n;
        sb.append('[').append(fi.owner).append('.').append(fi.name).append(':').append(fi.desc).append(']');
      } else if (n instanceof MethodInsnNode) {
        MethodInsnNode mi = (MethodInsnNode) n;
        sb.append('[').append(mi.owner).append('#').append(mi.name).append(mi.desc).append(']');
      } else if (n instanceof TypeInsnNode) {
        sb.append('[').append(((TypeInsnNode) n).desc).append(']');
      } else if (n instanceof IntInsnNode) {
        sb.append('[').append(((IntInsnNode) n).operand).append(']');
      } else if (n instanceof VarInsnNode) {
        sb.append('[').append(((VarInsnNode) n).var).append(']');
      } else if (n instanceof IincInsnNode) {
        sb.append('[').append(((IincInsnNode) n).var).append(',').append(((IincInsnNode) n).incr).append(']');
      } else if (n instanceof LdcInsnNode) {
        sb.append('[').append(((LdcInsnNode) n).cst).append(']');
      } else if (n instanceof JumpInsnNode) {
        sb.append('[').append(labels.get(((JumpInsnNode) n).label)).append(']');
      } else if (n instanceof MultiANewArrayInsnNode) {
        sb.append('[').append(((MultiANewArrayInsnNode) n).desc).append(',')
            .append(((MultiANewArrayInsnNode) n).dims).append(']');
      }
      sb.append(';');
    }
    if (mn.tryCatchBlocks != null) {
      for (TryCatchBlockNode tc : mn.tryCatchBlocks) {
        sb.append("TC:").append(tc.type).append(';');
      }
    }
    return sb.toString();
  }
}
