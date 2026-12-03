import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.InsnList;
import jdk.internal.org.objectweb.asm.tree.InsnNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.TypeInsnNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

/**
 * Rewrites nondeterministic time and RNG sites in Beta 1.7.3 client game classes:
 * <ul>
 *   <li>{@code new Random()} -> {@code RenderRandom.create(owner, declaringClass, ordinal)}</li>
 *   <li>{@code Math.random()} -> {@code RenderRandom.mathRandom()}</li>
 *   <li>{@code System.currentTimeMillis()} -> {@code RenderClock.currentTimeMillis()}</li>
 *   <li>{@code System.nanoTime()} -> {@code RenderClock.nanoTime()}</li>
 *   <li>{@code new Date()} -> {@code RenderClock.newDate()}</li>
 *   <li>{@code Runtime.maxMemory/totalMemory/freeMemory} -> fixed {@code RenderClock} values
 *       (only the F3 HUD reads them)</li>
 *   <li>{@code Thread.start()} in the {@code GuiConnecting} constructor (RetroMCP and official
 *       names) -> {@code RenderDeferred.start}</li>
 * </ul>
 */
final class RenderRewriter {
  private static final String RANDOM = "java/util/Random";
  private static final String DATE = "java/util/Date";
  private static final java.util.Set<String> DEFERRED_STARTS =
      java.util.Set.of("net/minecraft/src/GuiConnecting", "vx",
          "net/minecraft/src/ThreadDownloadImageData", "ek");

  private RenderRewriter() {
  }

  static byte[] rewrite(byte[] bytes) {
    ClassNode node = new ClassNode();
    new ClassReader(bytes).accept(node, 0);
    int replaced = 0;
    for (MethodNode method : node.methods) {
      replaced += rewriteMethod(node.name, method);
      if (DEFERRED_STARTS.contains(node.name) && method.name.equals("<init>")) {
        replaced += deferStarts(method);
      }
    }
    if (replaced == 0) {
      return bytes;
    }
    ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
    node.accept(writer);
    return writer.toByteArray();
  }

  private static int rewriteMethod(String owner, MethodNode method) {
    boolean ready = (method.access & Opcodes.ACC_STATIC) == 0 && !method.name.equals("<init>");
    int pendingNew = 0;
    int randomOrdinal = 0;
    int replaced = 0;
    InsnList code = method.instructions;
    for (AbstractInsnNode insn = code.getFirst(); insn != null; insn = insn.getNext()) {
      if (isNoArgNew(insn, RANDOM)) {
        AbstractInsnNode dup = insn.getNext();
        AbstractInsnNode init = dup.getNext();
        InsnList call = new InsnList();
        call.add(ready ? new VarInsnNode(Opcodes.ALOAD, 0) : new InsnNode(Opcodes.ACONST_NULL));
        call.add(new LdcInsnNode(owner));
        call.add(new LdcInsnNode(Integer.valueOf(randomOrdinal++)));
        call.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "RenderRandom", "create",
            "(Ljava/lang/Object;Ljava/lang/String;I)Ljava/util/Random;", false));
        AbstractInsnNode last = call.getLast();
        code.insert(init, call);
        code.remove(insn);
        code.remove(dup);
        code.remove(init);
        insn = last;
        replaced++;
        continue;
      }
      if (isNoArgNew(insn, DATE)) {
        AbstractInsnNode dup = insn.getNext();
        AbstractInsnNode init = dup.getNext();
        MethodInsnNode call = new MethodInsnNode(
            Opcodes.INVOKESTATIC, "RenderClock", "newDate", "()Ljava/util/Date;", false);
        code.insert(init, call);
        code.remove(insn);
        code.remove(dup);
        code.remove(init);
        insn = call;
        replaced++;
        continue;
      }
      if (insn.getOpcode() == Opcodes.INVOKEVIRTUAL && insn instanceof MethodInsnNode call
          && "java/lang/Runtime".equals(call.owner) && call.name.endsWith("Memory")
          && "()J".equals(call.desc)) {
        MethodInsnNode memory = new MethodInsnNode(Opcodes.INVOKESTATIC, "RenderClock",
            call.name, "(Ljava/lang/Runtime;)J", false);
        code.set(insn, memory);
        insn = memory;
        replaced++;
        continue;
      }
      if (insn.getOpcode() == Opcodes.INVOKESTATIC && insn instanceof MethodInsnNode call) {
        MethodInsnNode replacement = staticReplacement(call);
        if (replacement != null) {
          code.set(insn, replacement);
          insn = replacement;
          replaced++;
          continue;
        }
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
    return replaced;
  }

  private static int deferStarts(MethodNode method) {
    int replaced = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (insn instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEVIRTUAL
          && "start".equals(call.name) && "()V".equals(call.desc)) {
        method.instructions.set(insn, new MethodInsnNode(Opcodes.INVOKESTATIC, "RenderDeferred",
            "start", "(Ljava/lang/Thread;)V", false));
        replaced++;
      }
    }
    return replaced;
  }

  private static MethodInsnNode staticReplacement(MethodInsnNode call) {
    if ("java/lang/System".equals(call.owner) && "currentTimeMillis".equals(call.name)
        && "()J".equals(call.desc)) {
      return new MethodInsnNode(
          Opcodes.INVOKESTATIC, "RenderClock", "currentTimeMillis", "()J", false);
    }
    if ("java/lang/System".equals(call.owner) && "nanoTime".equals(call.name)
        && "()J".equals(call.desc)) {
      return new MethodInsnNode(Opcodes.INVOKESTATIC, "RenderClock", "nanoTime", "()J", false);
    }
    if ("java/lang/Math".equals(call.owner) && "random".equals(call.name)
        && "()D".equals(call.desc)) {
      return new MethodInsnNode(
          Opcodes.INVOKESTATIC, "RenderRandom", "mathRandom", "()D", false);
    }
    return null;
  }

  private static boolean isNoArgNew(AbstractInsnNode insn, String internalName) {
    if (insn.getOpcode() != Opcodes.NEW || !internalName.equals(((TypeInsnNode) insn).desc)) {
      return false;
    }
    AbstractInsnNode dup = insn.getNext();
    if (dup == null || dup.getOpcode() != Opcodes.DUP) {
      return false;
    }
    AbstractInsnNode init = dup.getNext();
    return init instanceof MethodInsnNode call
        && call.getOpcode() == Opcodes.INVOKESPECIAL
        && internalName.equals(call.owner)
        && "<init>".equals(call.name)
        && "()V".equals(call.desc);
  }
}
