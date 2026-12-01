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
 * Rewrites three kinds of call site in a game class and nothing else:
 * <ul>
 * <li>{@code NEW java/util/Random; DUP; INVOKESPECIAL <init>()V} becomes
 * {@code ClientstepRandom.create(owner, declaringClass, method, ordinal)}, where owner is
 * {@code this} once initialized and null otherwise, and ordinal counts sites within the method;
 * <li>{@code INVOKESTATIC java/lang/System.currentTimeMillis()J} and {@code nanoTime()J} become
 * {@code ClientstepClock.millis()J} and {@code nanos()J}, and {@code new Date()} becomes
 * {@code new Date(ClientstepClock.millis())} (screenshot names);
 * </ul>
 * Stack shapes at every boundary outside the replaced instructions are unchanged, so existing
 * stack map frames stay valid.
 */
final class ClientstepRewriter {
  private static final String RANDOM = "java/util/Random";

  private ClientstepRewriter() {
  }

  static byte[] rewrite(byte[] bytes, String prefix) {
    ClassNode node = new ClassNode();
    new ClassReader(bytes).accept(node, 0);
    int replaced = 0;
    for (MethodNode method : node.methods)
      replaced += rewrite(node.name, method, prefix);
    if (replaced == 0)
      return bytes;
    ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
    node.accept(writer);
    return writer.toByteArray();
  }

  private static int rewrite(String owner, MethodNode method, String prefix) {
    boolean ready = (method.access & Opcodes.ACC_STATIC) == 0 && !method.name.equals("<init>");
    int pendingNew = 0, ordinal = 0, replaced = 0;
    InsnList code = method.instructions;
    for (AbstractInsnNode insn = code.getFirst(); insn != null; insn = insn.getNext()) {
      if (clock(insn)) {
        MethodInsnNode call = (MethodInsnNode) insn;
        call.owner = prefix + "ClientstepClock";
        call.name = call.name.equals("nanoTime") ? "nanos" : "millis";
        replaced++;
        continue;
      }
      if (date(insn)) { // new Date(): the virtual clock's instant, as currentTimeMillis gives
        MethodInsnNode init = (MethodInsnNode) insn;
        code.insertBefore(init, new MethodInsnNode(Opcodes.INVOKESTATIC, prefix + "ClientstepClock", "millis",
            "()J", false));
        init.desc = "(J)V";
        replaced++;
      }
      if (site(insn)) {
        AbstractInsnNode dup = insn.getNext(), init = dup.getNext();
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
      if (insn.getOpcode() == Opcodes.NEW)
        pendingNew++;
      if (insn.getOpcode() == Opcodes.INVOKESPECIAL && ((MethodInsnNode) insn).name.equals("<init>")) {
        if (pendingNew > 0)
          pendingNew--;
        else
          ready = (method.access & Opcodes.ACC_STATIC) == 0;
      }
    }
    return replaced;
  }

  private static boolean clock(AbstractInsnNode insn) {
    if (insn.getOpcode() != Opcodes.INVOKESTATIC)
      return false;
    MethodInsnNode call = (MethodInsnNode) insn;
    return call.owner.equals("java/lang/System") && call.desc.equals("()J")
        && (call.name.equals("currentTimeMillis") || call.name.equals("nanoTime"));
  }

  private static boolean date(AbstractInsnNode insn) {
    if (insn.getOpcode() != Opcodes.INVOKESPECIAL)
      return false;
    MethodInsnNode call = (MethodInsnNode) insn;
    return call.owner.equals("java/util/Date") && call.name.equals("<init>") && call.desc.equals("()V");
  }

  private static boolean site(AbstractInsnNode insn) {
    if (insn.getOpcode() != Opcodes.NEW || !RANDOM.equals(((TypeInsnNode) insn).desc))
      return false;
    AbstractInsnNode dup = insn.getNext();
    if (dup == null || dup.getOpcode() != Opcodes.DUP)
      return false;
    AbstractInsnNode init = dup.getNext();
    return init instanceof MethodInsnNode && init.getOpcode() == Opcodes.INVOKESPECIAL
        && RANDOM.equals(((MethodInsnNode) init).owner) && ((MethodInsnNode) init).name.equals("<init>")
        && ((MethodInsnNode) init).desc.equals("()V");
  }
}
