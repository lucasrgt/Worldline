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
 * Replaces each {@code NEW java/util/Random; DUP; INVOKESPECIAL <init>()V} in a game class with
 * {@code TerrainRandom.create(owner, declaringClass, ordinal)}. Optionally applies game-version
 * determinism patches (e.g., 1.2.5 ChunkCoordIntPair Comparable and PlayerUsageSnooper no-op).
 */
final class TerrainRewriter {
  private static final String RANDOM = "java/util/Random";

  private TerrainRewriter() {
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
        clearToReturn(method);
        replaced++;
        continue;
      }
      replaced += rewrite(node.name, method);
    }
    if (replaced == 0)
      return bytes;
    ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
    node.accept(writer);
    return writer.toByteArray();
  }

  private static void clearToReturn(MethodNode method) {
    method.instructions.clear();
    if (method.tryCatchBlocks != null)
      method.tryCatchBlocks.clear();
    if (method.localVariables != null)
      method.localVariables.clear();
    method.instructions.add(new InsnNode(Opcodes.RETURN));
  }

  private static void attachComparable(ClassNode node, String fieldA, String fieldB) {
    if (!node.interfaces.contains("java/lang/Comparable"))
      node.interfaces.add("java/lang/Comparable");
    node.signature = "Ljava/lang/Object;Ljava/lang/Comparable<L" + node.name + ";>;";
    int flags = Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC;
    MethodNode cmp = new MethodNode(flags, "compareTo", "(Ljava/lang/Object;)I", null, null);
    InsnList code = cmp.instructions;
    code.add(new VarInsnNode(Opcodes.ALOAD, 1));
    code.add(new TypeInsnNode(Opcodes.CHECKCAST, node.name));
    code.add(new VarInsnNode(Opcodes.ASTORE, 2));
    emitKeyPack(code, node.name, 0, fieldA, fieldB);
    emitKeyPack(code, node.name, 2, fieldA, fieldB);
    code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Long", "compare", "(JJ)I",
        false));
    code.add(new InsnNode(Opcodes.IRETURN));
    node.methods.add(cmp);
  }

  private static void emitKeyPack(InsnList code, String owner, int slot, String fa, String fb) {
    code.add(new VarInsnNode(Opcodes.ALOAD, slot));
    code.add(new FieldInsnNode(Opcodes.GETFIELD, owner, fa, "I"));
    code.add(new InsnNode(Opcodes.I2L));
    code.add(new IntInsnNode(Opcodes.BIPUSH, 32));
    code.add(new InsnNode(Opcodes.LSHL));
    code.add(new VarInsnNode(Opcodes.ALOAD, slot));
    code.add(new FieldInsnNode(Opcodes.GETFIELD, owner, fb, "I"));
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
    InsnList code = method.instructions;
    for (AbstractInsnNode insn = code.getFirst(); insn != null; insn = insn.getNext()) {
      if (site(insn)) {
        AbstractInsnNode dup = insn.getNext();
        AbstractInsnNode init = dup.getNext();
        InsnList call = new InsnList();
        call.add(ready ? new VarInsnNode(Opcodes.ALOAD, 0) : new InsnNode(Opcodes.ACONST_NULL));
        call.add(new LdcInsnNode(owner));
        call.add(new LdcInsnNode(Integer.valueOf(ordinal++)));
        call.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "TerrainRandom", "create",
            "(Ljava/lang/Object;Ljava/lang/String;I)Ljava/util/Random;", false));
        AbstractInsnNode last = call.getLast();
        code.insert(init, call);
        code.remove(insn);
        code.remove(dup);
        code.remove(init);
        insn = last;
        continue;
      }
      if (insn.getOpcode() == Opcodes.NEW)
        pendingNew++;
      if (insn.getOpcode() == Opcodes.INVOKESPECIAL
          && ((MethodInsnNode) insn).name.equals("<init>")) {
        if (pendingNew > 0)
          pendingNew--;
        else
          ready = (method.access & Opcodes.ACC_STATIC) == 0;
      }
    }
    return ordinal;
  }

  private static boolean site(AbstractInsnNode insn) {
    if (insn.getOpcode() != Opcodes.NEW || !RANDOM.equals(((TypeInsnNode) insn).desc))
      return false;
    AbstractInsnNode dup = insn.getNext();
    if (dup == null || dup.getOpcode() != Opcodes.DUP)
      return false;
    AbstractInsnNode init = dup.getNext();
    return init instanceof MethodInsnNode && init.getOpcode() == Opcodes.INVOKESPECIAL
        && RANDOM.equals(((MethodInsnNode) init).owner)
        && ((MethodInsnNode) init).name.equals("<init>")
        && ((MethodInsnNode) init).desc.equals("()V");
  }
}
