import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.JumpInsnNode;
import jdk.internal.org.objectweb.asm.tree.LabelNode;
import jdk.internal.org.objectweb.asm.tree.LookupSwitchInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.TableSwitchInsnNode;
import jdk.internal.org.objectweb.asm.tree.TryCatchBlockNode;

/**
 * Propagates executed JaCoCo coverage to compiler-synthetic accessors and enum {@code values} /
 * {@code valueOf} methods omitted from JaCoCo XML when called unconditionally in a covered
 * method's entry basic block.
 */
final class ModSurfaceB173JacocoSynth {
  private ModSurfaceB173JacocoSynth() {
  }

  static void propagateEntrySynthCalls(
      Set<String> executedObf,
      TinyMappings mappings,
      Map<String, ClassNode> clientJar,
      Set<String> coveredClasses,
      Set<String> coveredMethods) {
    for (String key : executedObf) {
      int hash = key.indexOf('#');
      int paren = key.indexOf('(', hash + 1);
      if (hash < 0 || paren < 0) {
        continue;
      }
      ClassNode ownerNode = clientJar.get(key.substring(0, hash));
      MethodNode mn = findMethod(ownerNode, key.substring(hash + 1, paren), key.substring(paren));
      if (mn == null || mn.instructions == null) {
        continue;
      }
      Set<LabelNode> targets = branchTargets(mn);
      for (AbstractInsnNode insn = mn.instructions.getFirst();
          insn != null; insn = insn.getNext()) {
        if (insn instanceof LabelNode && targets.contains(insn)) {
          break;
        }
        if (insn instanceof JumpInsnNode || insn instanceof TableSwitchInsnNode
            || insn instanceof LookupSwitchInsnNode) {
          break;
        }
        int op = insn.getOpcode();
        if ((op >= Opcodes.IRETURN && op <= Opcodes.RETURN) || op == Opcodes.ATHROW) {
          break;
        }
        if (!(insn instanceof MethodInsnNode)) {
          continue;
        }
        MethodInsnNode mi = (MethodInsnNode) insn;
        ClassNode targetOwner = clientJar.get(mi.owner);
        if (targetOwner == null || !isSynthTarget(targetOwner, mi.name, mi.desc)) {
          continue;
        }
        String tNamed = ModSurface125Index.mapOrSelf(mappings.clientToNamed, mi.owner);
        String tMethod = EraJarIndex.resolveMethodName(
            mi.owner, mi.name, mi.desc, clientJar, mappings.clientMethodToNamed);
        String tDesc = TinyMappings.remapDescriptor(mi.desc, mappings.clientToNamed);
        ModSurfaceB173Jacoco.markHierarchy(mi.owner, mappings, clientJar, coveredClasses);
        coveredMethods.add(tNamed + "#" + tMethod + ":" + tDesc);
        if (ModSurfaceB173Jacoco.isOverridable(targetOwner, mi.name, mi.desc)) {
          Set<String> seen = new HashSet<String>();
          seen.add(mi.owner);
          ModSurfaceB173Jacoco.markSupers(mi.owner, mi.name, mi.desc, tDesc,
              mappings, clientJar, seen, coveredMethods);
        }
      }
    }
  }

  private static boolean isSynthTarget(ClassNode owner, String name, String desc) {
    MethodNode mn = findMethod(owner, name, desc);
    if (mn == null) {
      return false;
    }
    if ((mn.access & Opcodes.ACC_SYNTHETIC) != 0) {
      return true;
    }
    return (owner.access & Opcodes.ACC_ENUM) != 0
        && (("values".equals(name) && ("()[L" + owner.name + ";").equals(desc))
            || ("valueOf".equals(name)
                && ("(Ljava/lang/String;)L" + owner.name + ";").equals(desc)));
  }

  private static MethodNode findMethod(ClassNode owner, String name, String desc) {
    if (owner == null || owner.methods == null) {
      return null;
    }
    for (MethodNode mn : owner.methods) {
      if (name.equals(mn.name) && desc.equals(mn.desc)) {
        return mn;
      }
    }
    return null;
  }

  private static Set<LabelNode> branchTargets(MethodNode mn) {
    Set<LabelNode> targets = new HashSet<LabelNode>();
    for (AbstractInsnNode insn = mn.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      if (insn instanceof JumpInsnNode) {
        targets.add(((JumpInsnNode) insn).label);
      } else if (insn instanceof TableSwitchInsnNode) {
        TableSwitchInsnNode ts = (TableSwitchInsnNode) insn;
        targets.add(ts.dflt);
        targets.addAll(ts.labels);
      } else if (insn instanceof LookupSwitchInsnNode) {
        LookupSwitchInsnNode ls = (LookupSwitchInsnNode) insn;
        targets.add(ls.dflt);
        targets.addAll(ls.labels);
      }
    }
    if (mn.tryCatchBlocks != null) {
      for (TryCatchBlockNode tcb : mn.tryCatchBlocks) {
        targets.add(tcb.handler);
      }
    }
    return targets;
  }
}
