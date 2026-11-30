import java.util.Set;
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
 * Replaces each {@code NEW java/util/Random; DUP; INVOKESPECIAL <init>()V} in a game class with
 * {@code LockstepRandom.create(owner, declaringClass, ordinal)}, or {@code createMod} in a loader or
 * mod class. The owner is {@code this} once it is initialized (instance methods, constructors after
 * super()/this()), otherwise null. Nothing else in a game class changes; existing stack map frames
 * stay valid because the stack shape at every instruction boundary outside the replaced triple is
 * unchanged.
 *
 * <p>In loader and mod classes {@link #reflection} also routes {@code Class.getPackage},
 * {@code Class.getDeclaredField}, {@code Field.getInt}, {@code Field.setInt} and {@code Field.set}
 * through LockstepReflection, which restores the Java 8 behavior Java 8 loaders rely on (a harness
 * deviation, see docs/SERVER_LOCKSTEP.md). The receiver becomes the first argument, so the stack is unchanged.
 */
final class LockstepRewriter {
  private static final String RANDOM = "java/util/Random", FIELD = "java/lang/reflect/Field";

  private LockstepRewriter() {
  }

  static ClassNode read(byte[] bytes) {
    ClassNode node = new ClassNode();
    new ClassReader(bytes).accept(node, 0);
    return node;
  }

  /** The rewritten class, or null when nothing changed. */
  static byte[] rewrite(ClassNode node, String factory, boolean reflection) {
    return rewrite(node, factory, reflection, null, null);
  }

  /**
   * As {@link #rewrite(ClassNode, String, boolean)} for a game class a loader transformed: a method
   * that is not in {@code vanilla} (name and descriptor, null for none) was merged in by a mixin and
   * gets the {@code createMod} role; with {@code main} the body of {@code main([Ljava/lang/String;)V}
   * becomes a call to that class's main (the twin, launched by Knot in place of the game).
   */
  static byte[] rewrite(ClassNode node, String factory, boolean reflection, Set<String> vanilla, String main) {
    int replaced = 0;
    for (MethodNode method : node.methods) {
      boolean merged = vanilla != null && !vanilla.contains(method.name + method.desc);
      replaced += rewrite(node.name, method, merged ? "createMod" : factory);
      if (reflection)
        replaced += reflection(method);
      if (main != null && method.name.equals("main") && method.desc.equals("([Ljava/lang/String;)V")) {
        method.instructions.clear();
        method.tryCatchBlocks.clear();
        if (method.localVariables != null)
          method.localVariables.clear();
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, main, "main", method.desc, false));
        method.instructions.add(new InsnNode(Opcodes.RETURN));
        replaced++;
      }
    }
    if (replaced == 0)
      return null;
    ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS); // the new main body has no branch
    node.accept(writer);
    return writer.toByteArray();
  }

  private static int rewrite(String owner, MethodNode method, String factory) {
    boolean ready = (method.access & Opcodes.ACC_STATIC) == 0 && !method.name.equals("<init>");
    int pendingNew = 0, ordinal = 0;
    InsnList code = method.instructions;
    for (AbstractInsnNode insn = code.getFirst(); insn != null; insn = insn.getNext()) {
      if (site(insn)) {
        AbstractInsnNode dup = insn.getNext(), init = dup.getNext();
        InsnList call = new InsnList();
        call.add(ready ? new VarInsnNode(Opcodes.ALOAD, 0) : new InsnNode(Opcodes.ACONST_NULL));
        call.add(new LdcInsnNode(owner));
        call.add(new LdcInsnNode(Integer.valueOf(ordinal++)));
        call.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "LockstepRandom", factory,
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
      if (insn.getOpcode() == Opcodes.INVOKESPECIAL && ((MethodInsnNode) insn).name.equals("<init>")) {
        if (pendingNew > 0)
          pendingNew--;
        else
          ready = (method.access & Opcodes.ACC_STATIC) == 0;
      }
    }
    return ordinal;
  }

  private static int reflection(MethodNode method) {
    int replaced = 0;
    for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
      if (insn.getOpcode() != Opcodes.INVOKEVIRTUAL)
        continue;
      MethodInsnNode call = (MethodInsnNode) insn;
      String desc = null;
      if (call.owner.equals("java/lang/Class") && call.name.equals("getPackage"))
        desc = "(Ljava/lang/Class;)Ljava/lang/Package;";
      else if (call.owner.equals("java/lang/Class") && call.name.equals("getDeclaredField"))
        desc = "(Ljava/lang/Class;Ljava/lang/String;)Ljava/lang/reflect/Field;";
      else if (call.owner.equals(FIELD) && call.name.equals("getInt"))
        desc = "(Ljava/lang/reflect/Field;Ljava/lang/Object;)I";
      else if (call.owner.equals(FIELD) && call.name.equals("setInt"))
        desc = "(Ljava/lang/reflect/Field;Ljava/lang/Object;I)V";
      else if (call.owner.equals(FIELD) && call.name.equals("set"))
        desc = "(Ljava/lang/reflect/Field;Ljava/lang/Object;Ljava/lang/Object;)V";
      if (desc == null)
        continue;
      MethodInsnNode shim = new MethodInsnNode(Opcodes.INVOKESTATIC, "LockstepReflection", call.name, desc, false);
      method.instructions.set(call, shim);
      insn = shim;
      replaced++;
    }
    return replaced;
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
