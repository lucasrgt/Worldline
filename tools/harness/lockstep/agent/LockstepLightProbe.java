import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.InsnList;
import jdk.internal.org.objectweb.asm.tree.InsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

/** Observe the normal Beta light drain in either namespace while preserving its calls and operands. */
final class LockstepLightProbe {
  private static final String WORLD = "net/minecraft/src/World";
  private static final String OBJECT = "(Ljava/lang/Object;)V";

  static int install(ClassNode node) {
    boolean named = node.name.equals(WORLD);
    if (!named && !node.name.equals("dj")) return 0;
    int sites = 0;
    for (MethodNode method : node.methods) {
      boolean tick = method.name.equals(named ? "tick" : "h");
      if ((tick || method.name.equals(named ? "updateEntities" : "e")) && method.desc.equals("()V")) {
        InsnList args = new InsnList();
        args.add(new VarInsnNode(Opcodes.ALOAD, 0));
        args.add(hook(tick ? "tick" : "entities", OBJECT));
        method.instructions.insert(args);
        sites++;
      }
      if (!method.name.equals(named ? "func_6156_d" : "f") || !method.desc.equals("()Z")) continue;
      for (AbstractInsnNode op : method.instructions.toArray()) {
        if (!(op instanceof MethodInsnNode)) continue;
        MethodInsnNode call = (MethodInsnNode) op;
        if (call.owner.equals("java/util/List") && call.name.equals("remove")
            && call.desc.equals("(I)Ljava/lang/Object;")) {
          InsnList args = new InsnList();
          args.add(new InsnNode(Opcodes.DUP2));
          args.add(new VarInsnNode(Opcodes.ALOAD, 0));
          args.add(hook("pair", "(Ljava/util/List;ILjava/lang/Object;)V"));
          method.instructions.insertBefore(op, args);
          sites++;
        } else if (call.owner.equals(named ? "net/minecraft/src/MetadataChunkBlock" : "lv")
            && call.name.equals(named ? "func_4107_a" : "a") && call.desc.equals("(L" + node.name + ";)V")) {
          method.instructions.insertBefore(op, new InsnNode(Opcodes.DUP2));
          method.instructions.insert(op, hook("after", "(Ljava/lang/Object;Ljava/lang/Object;)V"));
          sites++;
        }
      }
    }
    if (sites != 4)
      throw new IllegalStateException("unrecognized Beta lighting sites in " + node.name + ": " + sites);
    return sites;
  }

  private static MethodInsnNode hook(String name, String desc) {
    return new MethodInsnNode(Opcodes.INVOKESTATIC, "LockstepLightSteps", name, desc, false);
  }

  private LockstepLightProbe() {}
}
