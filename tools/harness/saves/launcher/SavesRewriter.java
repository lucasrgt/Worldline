import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.InsnList;
import jdk.internal.org.objectweb.asm.tree.InsnNode;
import jdk.internal.org.objectweb.asm.tree.IntInsnNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.TypeInsnNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

/**
 * Replaces every no-arg {@code new java.util.Random()} in game classes with
 * {@code SavesRandom.create(owner, declaringClass, ordinal)}. Optionally applies 1.2.5
 * determinism patches (ChunkCoordIntPair Comparable and PlayerUsageSnooper no-op).
 */
final class SavesRewriter {
  private static final String RANDOM = "java/util/Random";

  private SavesRewriter() {
  }

  static byte[] rewrite(byte[] bytes, String comparableSpec, String noopSpec) {
    ClassNode node = new ClassNode();
    new ClassReader(bytes).accept(node, 0);
    int replaced = 0;
    if (comparableSpec != null && !comparableSpec.isEmpty()) {
      String[] parts = comparableSpec.split(":");
      if (parts.length == 3 && parts[0].equals(node.name)) {
        attachComparable(node, parts[1], parts[2]);
        replaced++;
      }
    }
    for (MethodNode method : node.methods) {
      if (noopSpec != null && !noopSpec.isEmpty()
          && noopSpec.equals(node.name + "#" + method.name + method.desc)) {
        method.instructions.clear();
        if (method.tryCatchBlocks != null)
          method.tryCatchBlocks.clear();
        if (method.localVariables != null)
          method.localVariables.clear();
        method.instructions.add(new InsnNode(Opcodes.RETURN));
        replaced++;
        continue;
      }
      replaced += rewrite(node.name, method);
    }
    if (replaced == 0) {
      return bytes;
    }
    ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
    node.accept(writer);
    return writer.toByteArray();
  }

  private static void attachComparable(ClassNode node, String f1, String f2) {
    if (!node.interfaces.contains("java/lang/Comparable"))
      node.interfaces.add("java/lang/Comparable");
    node.signature = "Ljava/lang/Object;Ljava/lang/Comparable<L" + node.name + ";>;";
    int flags = Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC;
    MethodNode compare = new MethodNode(flags, "compareTo", "(Ljava/lang/Object;)I", null, null);
    InsnList code = compare.instructions;
    code.add(new VarInsnNode(Opcodes.ALOAD, 1));
    code.add(new TypeInsnNode(Opcodes.CHECKCAST, node.name));
    code.add(new VarInsnNode(Opcodes.ASTORE, 2));
    packPair(code, node.name, 0, f1, f2);
    packPair(code, node.name, 2, f1, f2);
    code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Long", "compare", "(JJ)I",
        false));
    code.add(new InsnNode(Opcodes.IRETURN));
    node.methods.add(compare);
  }

  private static void packPair(InsnList code, String owner, int slot, String f1, String f2) {
    code.add(new VarInsnNode(Opcodes.ALOAD, slot));
    code.add(new FieldInsnNode(Opcodes.GETFIELD, owner, f1, "I"));
    code.add(new InsnNode(Opcodes.I2L));
    code.add(new IntInsnNode(Opcodes.BIPUSH, 32));
    code.add(new InsnNode(Opcodes.LSHL));
    code.add(new VarInsnNode(Opcodes.ALOAD, slot));
    code.add(new FieldInsnNode(Opcodes.GETFIELD, owner, f2, "I"));
    code.add(new LdcInsnNode(Integer.valueOf(Integer.MIN_VALUE)));
    code.add(new InsnNode(Opcodes.IXOR));
    code.add(new InsnNode(Opcodes.I2L));
    code.add(new LdcInsnNode(Long.valueOf(0xFFFFFFFFL)));
    code.add(new InsnNode(Opcodes.LAND));
    code.add(new InsnNode(Opcodes.LOR));
  }

  private static int rewrite(String owner, MethodNode method) {
    boolean ready = (method.access & Opcodes.ACC_STATIC) == 0 && !method.name.equals("<init>");
    int pendingNew = 0;
    int ordinal = 0;
    int renames = 0;
    InsnList code = method.instructions;
    for (AbstractInsnNode insn = code.getFirst(); insn != null; insn = insn.getNext()) {
      if (isRandomSite(insn)) {
        AbstractInsnNode dup = insn.getNext();
        AbstractInsnNode init = dup.getNext();
        InsnList call = new InsnList();
        call.add(ready ? new VarInsnNode(Opcodes.ALOAD, 0) : new InsnNode(Opcodes.ACONST_NULL));
        call.add(new LdcInsnNode(owner));
        call.add(new LdcInsnNode(Integer.valueOf(ordinal++)));
        call.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "SavesRandom", "create",
            "(Ljava/lang/Object;Ljava/lang/String;I)Ljava/util/Random;", false));
        AbstractInsnNode last = call.getLast();
        code.insert(init, call);
        code.remove(insn);
        code.remove(dup);
        code.remove(init);
        insn = last;
        continue;
      }
      if (isRenameSite(insn)) {
        MethodInsnNode call = new MethodInsnNode(Opcodes.INVOKESTATIC, "SavesRenameProbe",
            "renameTo", "(Ljava/io/File;Ljava/io/File;)Z", false);
        code.insert(insn, call);
        code.remove(insn);
        insn = call;
        renames++;
        continue;
      }
      if (insn.getOpcode() == Opcodes.NEW) {
        pendingNew++;
      }
      if (insn.getOpcode() == Opcodes.INVOKESPECIAL
          && ((MethodInsnNode) insn).name.equals("<init>")) {
        if (pendingNew > 0) {
          pendingNew--;
        } else {
          ready = (method.access & Opcodes.ACC_STATIC) == 0;
        }
      }
    }
    return ordinal + renames;
  }

  private static boolean isRenameSite(AbstractInsnNode insn) {
    if (insn.getOpcode() != Opcodes.INVOKEVIRTUAL || !(insn instanceof MethodInsnNode)) {
      return false;
    }
    MethodInsnNode m = (MethodInsnNode) insn;
    return "java/io/File".equals(m.owner) && "renameTo".equals(m.name)
        && "(Ljava/io/File;)Z".equals(m.desc);
  }

  private static boolean isRandomSite(AbstractInsnNode insn) {
    if (insn.getOpcode() != Opcodes.NEW || !RANDOM.equals(((TypeInsnNode) insn).desc)) {
      return false;
    }
    AbstractInsnNode dup = insn.getNext();
    if (dup == null || dup.getOpcode() != Opcodes.DUP) {
      return false;
    }
    AbstractInsnNode init = dup.getNext();
    return init instanceof MethodInsnNode && init.getOpcode() == Opcodes.INVOKESPECIAL
        && RANDOM.equals(((MethodInsnNode) init).owner)
        && ((MethodInsnNode) init).name.equals("<init>")
        && ((MethodInsnNode) init).desc.equals("()V");
  }
}
