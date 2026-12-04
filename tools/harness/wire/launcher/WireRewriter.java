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
 * {@code WireRandom.create(owner, declaringClass, ordinal)}. Stack frames remain valid because
 * stack shapes outside the replaced instruction triple do not change. When {@code wire.compat}
 * selects 1.2.5 server or client mode, also installs {@code Comparable} on {@code ChunkCoordIntPair}
 * to prevent Java 8+ {@code HashMap} identity-hash treeification and disables the outbound HTTP
 * telemetry thread in {@code PlayerUsageSnooper}.
 */
final class WireRewriter {
  private static final String RANDOM = "java/util/Random";

  private WireRewriter() {
  }

  static byte[] rewrite(byte[] bytes) {
    ClassNode node = new ClassNode();
    new ClassReader(bytes).accept(node, 0);
    int replaced = applyCompat(node);
    for (MethodNode method : node.methods) {
      replaced += rewrite(node.name, method);
    }
    if (replaced == 0) {
      return bytes;
    }
    ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
    node.accept(writer);
    return writer.toByteArray();
  }

  private static int applyCompat(ClassNode node) {
    String compat = System.getProperty("wire.compat", "");
    boolean srv125 = "1.2.5-server".equals(compat);
    boolean cli125 = "1.2.5-client".equals(compat);
    if (!srv125 && !cli125) {
      return 0;
    }
    boolean mapped = srv125 && Boolean.getBoolean("wire.mappedServer");
    int changes = 0;
    if ((srv125 && "abl".equals(node.name)) || (cli125 && "sj".equals(node.name))) {
      installChunkPairComparable(node, "a", "b");
      changes++;
    } else if (mapped && "net/minecraft/src/ChunkCoordIntPair".equals(node.name)) {
      installChunkPairComparable(node, "chunkXPos", "chunkZPos");
      changes++;
    }
    String noopOwner = mapped ? "net/minecraft/src/PlayerUsageSnooper" : srv125 ? "abn" : "vt";
    String noopMethod = mapped ? "func_52012_a" : "a";
    if (noopOwner.equals(node.name)) {
      for (MethodNode method : node.methods) {
        if (noopMethod.equals(method.name) && "()V".equals(method.desc)) {
          method.instructions.clear();
          if (method.tryCatchBlocks != null) {
            method.tryCatchBlocks.clear();
          }
          if (method.localVariables != null) {
            method.localVariables.clear();
          }
          method.instructions.add(new InsnNode(Opcodes.RETURN));
          changes++;
        }
      }
    }
    return changes;
  }

  private static void installChunkPairComparable(ClassNode node, String fx, String fz) {
    if (!node.interfaces.contains("java/lang/Comparable")) {
      node.interfaces.add("java/lang/Comparable");
    }
    node.signature = "Ljava/lang/Object;Ljava/lang/Comparable<L" + node.name + ";>;";
    MethodNode cmp = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC,
        "compareTo", "(Ljava/lang/Object;)I", null, null);
    InsnList ins = cmp.instructions;
    ins.add(new VarInsnNode(Opcodes.ALOAD, 1));
    ins.add(new TypeInsnNode(Opcodes.CHECKCAST, node.name));
    ins.add(new VarInsnNode(Opcodes.ASTORE, 2));
    emitPackedCoords(ins, node.name, 0, fx, fz);
    emitPackedCoords(ins, node.name, 2, fx, fz);
    ins.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Long", "compare", "(JJ)I", false));
    ins.add(new InsnNode(Opcodes.IRETURN));
    node.methods.add(cmp);
  }

  private static void emitPackedCoords(InsnList ins, String owner, int localSlot, String fx, String fz) {
    ins.add(new VarInsnNode(Opcodes.ALOAD, localSlot));
    ins.add(new FieldInsnNode(Opcodes.GETFIELD, owner, fx, "I"));
    ins.add(new InsnNode(Opcodes.I2L));
    ins.add(new IntInsnNode(Opcodes.BIPUSH, 32));
    ins.add(new InsnNode(Opcodes.LSHL));
    ins.add(new VarInsnNode(Opcodes.ALOAD, localSlot));
    ins.add(new FieldInsnNode(Opcodes.GETFIELD, owner, fz, "I"));
    ins.add(new LdcInsnNode(Integer.valueOf(Integer.MIN_VALUE)));
    ins.add(new InsnNode(Opcodes.IXOR));
    ins.add(new InsnNode(Opcodes.I2L));
    ins.add(new LdcInsnNode(Long.valueOf(0xFFFFFFFFL)));
    ins.add(new InsnNode(Opcodes.LAND));
    ins.add(new InsnNode(Opcodes.LOR));
  }

  private static int rewrite(String owner, MethodNode method) {
    boolean ready = (method.access & Opcodes.ACC_STATIC) == 0 && !method.name.equals("<init>");
    int pendingNew = 0;
    int ordinal = 0;
    InsnList code = method.instructions;
    for (AbstractInsnNode insn = code.getFirst(); insn != null; insn = insn.getNext()) {
      if (isRandomSite(insn)) {
        AbstractInsnNode dup = insn.getNext();
        AbstractInsnNode init = dup.getNext();
        InsnList call = new InsnList();
        call.add(ready ? new VarInsnNode(Opcodes.ALOAD, 0) : new InsnNode(Opcodes.ACONST_NULL));
        call.add(new LdcInsnNode(owner));
        call.add(new LdcInsnNode(Integer.valueOf(ordinal++)));
        call.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "WireRandom", "create",
            "(Ljava/lang/Object;Ljava/lang/String;I)Ljava/util/Random;", false));
        AbstractInsnNode last = call.getLast();
        code.insert(init, call);
        code.remove(insn);
        code.remove(dup);
        code.remove(init);
        insn = last;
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
    return ordinal;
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
    return init instanceof MethodInsnNode
        && init.getOpcode() == Opcodes.INVOKESPECIAL
        && RANDOM.equals(((MethodInsnNode) init).owner)
        && ((MethodInsnNode) init).name.equals("<init>")
        && ((MethodInsnNode) init).desc.equals("()V");
  }
}
