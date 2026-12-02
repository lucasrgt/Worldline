import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

/** Hand the Beta client's scheduled close to the clock attached to that connection. */
final class WireCloseTimerSite {
  static byte[] rewrite(byte[] bytes) {
    ClassNode owner = new ClassNode();
    new ClassReader(bytes).accept(owner, 0);
    for (var method : owner.methods) {
      if ((method.access & Opcodes.ACC_STATIC) != 0) continue;
      for (var insn : method.instructions) {
        if (insn instanceof MethodInsnNode start && start.getOpcode() == Opcodes.INVOKEVIRTUAL
            && start.owner.equals("xh") && start.name.equals("start") && start.desc.equals("()V")
            && start.getPrevious() instanceof MethodInsnNode init && init.name.equals("<init>")
            && init.owner.equals(start.owner) && init.desc.equals("(Lpf;)V")) {
          method.instructions.insertBefore(start, new VarInsnNode(Opcodes.ALOAD, 0));
          method.instructions.set(start, new MethodInsnNode(Opcodes.INVOKESTATIC, "WireCloseClock",
              "start", "(Ljava/lang/Thread;Ljava/lang/Object;)V", false));
          ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
          owner.accept(writer);
          return writer.toByteArray();
        }
      }
    }
    return bytes;
  }

  private WireCloseTimerSite() {}
}
