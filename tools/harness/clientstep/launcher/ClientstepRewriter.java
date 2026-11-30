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
 * Rewrites no-arg {@code new Random()} and {@code System.currentTimeMillis()}/{@code nanoTime()}
 * in client game classes. In Minecraft 1.2.5 mode it also no-ops {@code PlayerUsageSnooper}'s
 * outbound HTTP reporter starter and adds {@code Comparable} to {@code ChunkCoordIntPair}.
 */
final class ClientstepRewriter {
  private static final String RANDOM = "java/util/Random";

  private ClientstepRewriter() {
  }

  static byte[] rewrite(byte[] bytes, String prefix) {
    return rewrite(bytes, prefix, false);
  }

  static byte[] rewrite(byte[] bytes, String prefix, boolean mc125) {
    ClassNode node = new ClassNode();
    new ClassReader(bytes).accept(node, 0);
    int replaced = 0;
    if (mc125) {
      replaced += apply125Neutralizations(node, prefix);
    }
    for (MethodNode method : node.methods) {
      replaced += rewriteMethod(node.name, method, prefix);
    }
    if (replaced == 0) {
      return bytes;
    }
    ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
    node.accept(writer);
    return writer.toByteArray();
  }

  private static int apply125Neutralizations(ClassNode node, String prefix) {
    boolean mapped = !prefix.isEmpty();
    if (mapped && "net/minecraft/src/PlayerUsageSnooper".equals(node.name)) {
      return noopMethod(node, "func_52021_a", "()V");
    }
    if (!mapped && "vt".equals(node.name)) {
      return noopMethod(node, "a", "()V");
    }
    if (mapped && "net/minecraft/src/ChunkCoordIntPair".equals(node.name)) {
      return addPairComparable(node, "chunkXPos", "chunkZPos");
    }
    if (!mapped && "sj".equals(node.name)) {
      return addPairComparable(node, "a", "b");
    }
    return 0;
  }

  private static int noopMethod(ClassNode node, String name, String desc) {
    for (MethodNode m : node.methods) {
      if (name.equals(m.name) && desc.equals(m.desc)) {
        m.instructions.clear();
        if (m.tryCatchBlocks != null) {
          m.tryCatchBlocks.clear();
        }
        if (m.localVariables != null) {
          m.localVariables.clear();
        }
        m.instructions.add(new InsnNode(Opcodes.RETURN));
        return 1;
      }
    }
    return 0;
  }

  /** Gives ChunkCoordIntPair a branchless Comparable order for Java 8+ HashMap treeification. */
  private static int addPairComparable(ClassNode node, String xField, String zField) {
    if (!node.interfaces.contains("java/lang/Comparable")) {
      node.interfaces.add("java/lang/Comparable");
    }
    node.signature = "Ljava/lang/Object;Ljava/lang/Comparable<L" + node.name + ";>;";
    MethodNode cmp = new MethodNode(
        Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, "compareTo", "(Ljava/lang/Object;)I", null, null);
    InsnList ins = cmp.instructions;
    ins.add(new VarInsnNode(Opcodes.ALOAD, 1));
    ins.add(new TypeInsnNode(Opcodes.CHECKCAST, node.name));
    ins.add(new VarInsnNode(Opcodes.ASTORE, 2));
    emitPackedCoords(ins, node.name, 0, xField, zField);
    emitPackedCoords(ins, node.name, 2, xField, zField);
    ins.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Long", "compare", "(JJ)I", false));
    ins.add(new InsnNode(Opcodes.IRETURN));
    node.methods.add(cmp);
    return 1;
  }

  private static void emitPackedCoords(
      InsnList ins, String owner, int varSlot, String xField, String zField) {
    ins.add(new VarInsnNode(Opcodes.ALOAD, varSlot));
    ins.add(new FieldInsnNode(Opcodes.GETFIELD, owner, xField, "I"));
    ins.add(new InsnNode(Opcodes.I2L));
    ins.add(new IntInsnNode(Opcodes.BIPUSH, 32));
    ins.add(new InsnNode(Opcodes.LSHL));
    ins.add(new VarInsnNode(Opcodes.ALOAD, varSlot));
    ins.add(new FieldInsnNode(Opcodes.GETFIELD, owner, zField, "I"));
    ins.add(new LdcInsnNode(Integer.valueOf(Integer.MIN_VALUE)));
    ins.add(new InsnNode(Opcodes.IXOR));
    ins.add(new InsnNode(Opcodes.I2L));
    ins.add(new LdcInsnNode(Long.valueOf(0xFFFFFFFFL)));
    ins.add(new InsnNode(Opcodes.LAND));
    ins.add(new InsnNode(Opcodes.LOR));
  }

  private static int rewriteMethod(String owner, MethodNode method, String prefix) {
    boolean ready = (method.access & Opcodes.ACC_STATIC) == 0 && !method.name.equals("<init>");
    int pendingNew = 0;
    int ordinal = 0;
    int replaced = 0;
    InsnList code = method.instructions;
    for (AbstractInsnNode insn = code.getFirst(); insn != null; insn = insn.getNext()) {
      if (clock(insn)) {
        MethodInsnNode call = (MethodInsnNode) insn;
        call.owner = prefix + "ClientstepClock";
        call.name = call.name.equals("nanoTime") ? "nanos" : "millis";
        replaced++;
        continue;
      }
      if (site(insn)) {
        AbstractInsnNode dup = insn.getNext();
        AbstractInsnNode init = dup.getNext();
        InsnList call = new InsnList();
        call.add(ready ? new VarInsnNode(Opcodes.ALOAD, 0) : new InsnNode(Opcodes.ACONST_NULL));
        call.add(new LdcInsnNode(owner));
        call.add(new LdcInsnNode(method.name));
        call.add(new LdcInsnNode(Integer.valueOf(ordinal++)));
        call.add(new MethodInsnNode(Opcodes.INVOKESTATIC, prefix + "ClientstepRandom", "create",
            "(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;I)Ljava/util/Random;", false));
        AbstractInsnNode last = call.getLast();
        code.insert(init, call);
        code.remove(insn);
        code.remove(dup);
        code.remove(init);
        insn = last;
        replaced++;
        continue;
      }
      if (insn.getOpcode() == Opcodes.NEW) {
        pendingNew++;
      }
      if (insn.getOpcode() == Opcodes.INVOKESPECIAL && ((MethodInsnNode) insn).name.equals("<init>")) {
        if (pendingNew > 0) {
          pendingNew--;
        } else {
          ready = (method.access & Opcodes.ACC_STATIC) == 0;
        }
      }
    }
    return replaced;
  }

  private static boolean clock(AbstractInsnNode insn) {
    if (insn.getOpcode() != Opcodes.INVOKESTATIC) {
      return false;
    }
    MethodInsnNode call = (MethodInsnNode) insn;
    return call.owner.equals("java/lang/System") && call.desc.equals("()J")
        && (call.name.equals("currentTimeMillis") || call.name.equals("nanoTime"));
  }

  private static boolean site(AbstractInsnNode insn) {
    if (insn.getOpcode() != Opcodes.NEW || !RANDOM.equals(((TypeInsnNode) insn).desc)) {
      return false;
    }
    AbstractInsnNode dup = insn.getNext();
    if (dup == null || dup.getOpcode() != Opcodes.DUP) {
      return false;
    }
    AbstractInsnNode init = dup.getNext();
    return init instanceof MethodInsnNode && init.getOpcode() == Opcodes.INVOKESPECIAL
        && RANDOM.equals(((MethodInsnNode) init).owner) && ((MethodInsnNode) init).name.equals("<init>")
        && ((MethodInsnNode) init).desc.equals("()V");
  }
}
