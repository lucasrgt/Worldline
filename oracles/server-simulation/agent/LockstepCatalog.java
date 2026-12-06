import java.util.Map;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.InsnList;
import jdk.internal.org.objectweb.asm.tree.InsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

/** Additional first-party interventions for the named, recompiled Beta server. */
final class LockstepCatalog {
  private static final String MC = "net/minecraft/src/";
  private static final Map<String, String> CLASSES = classes();

  private static Map<String, String> classes() { // Java 8 API: the agent also runs in Temurin 8 twins
    String[] pairs = {"entity-id", "Entity", "light-order", "World", "skip-chunk-save", "ChunkProviderServer",
        "rounded-nbt", "NBTTagFloat", "writer-order", "NetworkManager", "chunk-nibble", "Packet51MapChunk",
        "scheduled-delay", "World", "spawn-math", "World"};
    Map<String, String> classes = new java.util.HashMap<String, String>();
    for (int index = 0; index < pairs.length; index += 2)
      classes.put(pairs[index], pairs[index + 1]);
    return classes;
  }

  static boolean supports(String mutant) {
    return CLASSES.containsKey(mutant) || DomainMutation.supports(mutant);
  }

  static boolean targets(String mutant, String owner) {
    if (DomainMutation.supports(mutant)) return DomainMutation.targets(mutant, owner);
    return (MC + CLASSES.get(mutant)).equals(owner);
  }

  static int change(String mutant, MethodNode method) {
    if (DomainMutation.supports(mutant)) return DomainMutation.change(mutant, method);
    if ("light-order".equals(mutant) && method.desc.equals("()V")
        && (method.name.equals("tick") || method.name.equals("updateEntities"))) {
      InsnList start = new InsnList();
      start.add(new VarInsnNode(Opcodes.ALOAD, 0));
      // The server runs World.tick, drains the lighting queue, then updates the entities.
      start.add(hook(method.name.equals("tick") ? "beginTick" : "endLighting", "(Ljava/lang/Object;)V"));
      method.instructions.insert(start);
      return 1;
    }
    int sites = 0;
    for (AbstractInsnNode op : method.instructions.toArray()) {
      if ("entity-id".equals(mutant) && method.name.equals("<init>")
          && op instanceof FieldInsnNode && op.getOpcode() == Opcodes.GETSTATIC
          && ((FieldInsnNode) op).owner.equals(MC + "Entity") && ((FieldInsnNode) op).name.equals("nextEntityID")) {
        method.instructions.insert(op, hook("entityId", "(I)I"));
        sites++;
      }
      if ("spawn-math".equals(mutant) && method.name.equals("entityJoinedWorld")
          && op.getOpcode() == Opcodes.IRETURN && lastReturn(op)) {
        InsnList args = new InsnList();
        args.add(new VarInsnNode(Opcodes.ALOAD, 1));
        args.add(hook("spawned", "(ZLjava/lang/Object;)Z"));
        method.instructions.insertBefore(op, args);
        sites++;
      }
      if (op instanceof MethodInsnNode && changeCall(mutant, method, (MethodInsnNode) op))
        sites++;
    }
    return sites;
  }

  private static boolean changeCall(String mutant, MethodNode method, MethodInsnNode call) {
    InsnList code = method.instructions;
    if ("light-order".equals(mutant) && method.name.equals("func_6156_d") && call.owner.equals("java/util/List")
        && call.name.equals("remove") && call.desc.equals("(I)Ljava/lang/Object;")) {
      code.insertBefore(call, new VarInsnNode(Opcodes.ALOAD, 0));
      code.set(call, hook("light", "(Ljava/util/List;ILjava/lang/Object;)Ljava/lang/Object;"));
    } else if ("skip-chunk-save".equals(mutant) && call.owner.equals(MC + "IChunkLoader")
        && call.name.equals("saveChunk") && call.desc.equals("(L" + MC + "World;L" + MC + "Chunk;)V")) {
      code.set(call, hook("save", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V"));
    } else if ("rounded-nbt".equals(mutant) && call.owner.equals("java/io/DataOutput")
        && call.name.equals("writeFloat") && call.desc.equals("(F)V")) {
      code.insertBefore(call, hook("rounded", "(F)F"));
    } else if ("scheduled-delay".equals(mutant) && method.name.equals("scheduleUpdateTick")
        && call.name.equals("add") && fieldBeforeArgument(call, "scheduledTickTreeSet")) {
      InsnList args = new InsnList();
      args.add(new InsnNode(Opcodes.DUP));
      args.add(hook("delay", "(Ljava/lang/Object;)V"));
      code.insertBefore(call, args);
    } else if ("writer-order".equals(mutant) && call.owner.equals("java/util/List")
        && call.name.equals("add") && fieldBeforeArgument(call, "dataPackets")) {
      code.set(call, hook("enqueue", "(Ljava/util/List;Ljava/lang/Object;)Z"));
    } else if ("chunk-nibble".equals(mutant) && method.name.equals("<init>")
        && call.owner.equals(MC + "World") && call.name.equals("getChunkData") && call.desc.equals("(IIIIII)[B")) {
      InsnList args = new InsnList();
      for (String field : new String[]{"xSize", "ySize", "zSize"}) {
        args.add(new VarInsnNode(Opcodes.ALOAD, 0));
        args.add(new FieldInsnNode(Opcodes.GETFIELD, MC + "Packet51MapChunk", field, "I"));
      }
      args.add(hook("chunkNibble", "([BIII)[B"));
      code.insert(call, args);
    } else {
      return false;
    }
    return true;
  }

  private static boolean fieldBeforeArgument(MethodInsnNode call, String name) {
    AbstractInsnNode arg = call.getPrevious();
    return arg instanceof VarInsnNode && arg.getPrevious() instanceof FieldInsnNode
        && arg.getPrevious().getOpcode() == Opcodes.GETFIELD && ((FieldInsnNode) arg.getPrevious()).name.equals(name);
  }

  private static boolean lastReturn(AbstractInsnNode op) {
    for (op = op.getNext(); op != null; op = op.getNext())
      if (op.getOpcode() == Opcodes.IRETURN) return false;
    return true;
  }

  private static MethodInsnNode hook(String method, String desc) {
    return new MethodInsnNode(Opcodes.INVOKESTATIC, "CatalogHooks", method, desc, false);
  }

  private LockstepCatalog() {}
}
