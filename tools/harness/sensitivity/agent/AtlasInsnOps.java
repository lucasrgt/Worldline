import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.InsnList;
import jdk.internal.org.objectweb.asm.tree.InsnNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.TypeInsnNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

/** Instruction-scanning bytecode rewrites for Atlas sensitivity sites (Java 8 compatible). */
final class AtlasInsnOps {
  private static final String MC = AtlasOps.MC;
  private static final String HOOKS = AtlasOps.HOOKS;
  private static final String ORDER = AtlasOps.ORDER;

  static int scan(String mutant, AtlasOps.Site s, MethodNode m) {
    int hits = 0;
    for (AbstractInsnNode op : m.instructions.toArray()) {
      if (op instanceof FieldInsnNode) {
        int added = fieldOp(mutant, s, m, (FieldInsnNode) op);
        hits += added;
        if (added > 0 && !s.kind.equals("entity-id")) return hits;
      } else if (op instanceof MethodInsnNode) {
        int added = callOp(mutant, s, m, (MethodInsnNode) op);
        hits += added;
        if (added > 0 && !s.kind.equals("extra-rng") && !s.kind.equals("deco-swap")
            && !s.kind.equals("ore-swap-125") && !s.kind.equals("queue-sound")) return hits;
      }
    }
    return hits;
  }

  private static int fieldOp(String mutant, AtlasOps.Site s, MethodNode m, FieldInsnNode f) {
    String k = s.kind;
    if (k.equals("entity-id") && f.getOpcode() == Opcodes.GETSTATIC
        && f.owner.equals(MC + "Entity") && f.name.equals("nextEntityID")) {
      m.instructions.insert(f, intCall(mutant, 0, false));
      return 1;
    }
    if (!f.name.equals(s.member)) return 0;
    if ((k.equals("get-int") || k.equals("get-int-nz")) && f.getOpcode() == Opcodes.GETFIELD) {
      m.instructions.insert(f, intCall(mutant, s.param, k.equals("get-int-nz")));
      return 1;
    }
    if (k.equals("get-long") && f.getOpcode() == Opcodes.GETFIELD) {
      InsnList c = new InsnList();
      c.add(new LdcInsnNode(mutant));
      c.add(new LdcInsnNode(Integer.valueOf(s.param)));
      c.add(AtlasOps.hook(HOOKS, "wide", "(JLjava/lang/String;I)J"));
      m.instructions.insert(f, c);
      return 1;
    }
    if (k.equals("get-bool") && f.getOpcode() == Opcodes.GETFIELD) {
      InsnList c = new InsnList();
      c.add(new LdcInsnNode(mutant));
      c.add(AtlasOps.hook(HOOKS, "flip", "(ZLjava/lang/String;)Z"));
      m.instructions.insert(f, c);
      return 1;
    }
    if (k.equals("get-sign") && f.getOpcode() == Opcodes.GETFIELD) {
      InsnList c = new InsnList();
      c.add(new LdcInsnNode(mutant));
      c.add(AtlasOps.hook(ORDER, "mutateSign", "([Ljava/lang/String;Ljava/lang/String;)[Ljava/lang/String;"));
      m.instructions.insert(f, c);
      return 1;
    }
    if (k.equals("get-payload") && f.getOpcode() == Opcodes.GETFIELD) {
      InsnList c = new InsnList();
      c.add(new LdcInsnNode(mutant));
      c.add(AtlasOps.hook(ORDER, "mutatePayload", "([BLjava/lang/String;)[B"));
      m.instructions.insert(f, c);
      return 1;
    }
    if (k.equals("get-stack") && f.getOpcode() == Opcodes.GETFIELD) {
      InsnList c = new InsnList();
      c.add(new LdcInsnNode(mutant));
      c.add(AtlasOps.hook(ORDER, "mutateStackCount", "(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;"));
      c.add(new TypeInsnNode(Opcodes.CHECKCAST, MC + "ItemStack"));
      m.instructions.insert(f, c);
      return 1;
    }
    if (k.equals("put-int") && f.getOpcode() == Opcodes.PUTFIELD) {
      m.instructions.insertBefore(f, intCall(mutant, s.param, false));
      return 1;
    }
    if (k.equals("put-dbl") && f.getOpcode() == Opcodes.PUTFIELD) {
      InsnList c = new InsnList();
      c.add(new LdcInsnNode(mutant));
      c.add(new LdcInsnNode(Integer.valueOf(s.param)));
      c.add(AtlasOps.hook(HOOKS, "dbl", "(DLjava/lang/String;I)D"));
      m.instructions.insertBefore(f, c);
      return 1;
    }
    return 0;
  }

  private static int callOp(String mutant, AtlasOps.Site s, MethodNode m, MethodInsnNode call) {
    String k = s.kind;
    InsnList code = m.instructions;
    if (k.equals("extra-rng") && call.owner.equals("java/util/Random")
        && call.name.equals("nextInt") && call.desc.equals("(I)I")) {
      code.insertBefore(call, new LdcInsnNode(mutant));
      code.set(call, AtlasOps.hook(HOOKS, "extraRng", "(Ljava/util/Random;ILjava/lang/String;)I"));
      return 1;
    }
    if (k.equals("extra-rng") && call.owner.equals("java/util/Random")
        && call.name.equals("nextFloat") && call.desc.equals("()F")) {
      code.insertBefore(call, new LdcInsnNode(mutant));
      code.set(call, AtlasOps.hook(HOOKS, "extraRngF", "(Ljava/util/Random;Ljava/lang/String;)F"));
      return 1;
    }
    if (k.equals("light-delay") && call.owner.equals("java/util/List") && call.name.equals("size")
        && call.desc.equals("()I") && call.getNext() != null
        && (call.getNext().getOpcode() == Opcodes.IFLE || call.getNext().getOpcode() == Opcodes.IFGT)) {
      code.insertBefore(call, new LdcInsnNode(mutant));
      code.set(call, AtlasOps.hook(ORDER, "lightDelaySize", "(Ljava/util/List;Ljava/lang/String;)I"));
      return 1;
    }
    if (k.equals("call-int") && call.name.equals(s.member) && call.desc.equals(s.aux)) {
      code.insert(call, intCall(mutant, s.param, false));
      return 1;
    }
    if (k.equals("call-long") && call.name.equals(s.member) && call.desc.equals(s.aux)) {
      InsnList c = new InsnList();
      c.add(new LdcInsnNode(mutant));
      c.add(new LdcInsnNode(Integer.valueOf(s.param)));
      c.add(AtlasOps.hook(HOOKS, "wide", "(JLjava/lang/String;I)J"));
      code.insert(call, c);
      return 1;
    }
    if (k.equals("nbt-keys") && call.owner.equals("java/util/Collection")
        && call.name.equals("iterator") && call.desc.equals("()Ljava/util/Iterator;")) {
      code.insertBefore(call, new LdcInsnNode(mutant));
      code.set(call, AtlasOps.hook(HOOKS, "nbtKeys",
          "(Ljava/util/Collection;Ljava/lang/String;)Ljava/util/Iterator;"));
      return 1;
    }
    if (k.equals("round-float") && call.owner.equals("java/io/DataOutput")
        && call.name.equals("writeFloat") && call.desc.equals("(F)V")) {
      InsnList c = new InsnList();
      c.add(new LdcInsnNode(mutant));
      c.add(AtlasOps.hook(HOOKS, "roundedFloat", "(FLjava/lang/String;)F"));
      code.insertBefore(call, c);
      return 1;
    }
    if (k.equals("skip-save") && call.owner.equals(MC + "IChunkLoader") && call.name.equals("saveChunk")) {
      code.insertBefore(call, new LdcInsnNode(mutant));
      code.set(call, AtlasOps.hook(ORDER, "skipSave",
          "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;)V"));
      return 1;
    }
    if (k.equals("skip-spawn") && call.owner.equals(MC + "World") && call.name.equals("spawnEntityInWorld")) {
      code.insertBefore(call, new LdcInsnNode(mutant));
      code.set(call, AtlasOps.hook(ORDER, "skipSpawn", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;)Z"));
      return 1;
    }
    if (k.equals("light-list") && call.owner.equals("java/util/List") && call.name.equals("remove")
        && call.desc.equals("(I)Ljava/lang/Object;")) {
      code.insertBefore(call, new LdcInsnNode(mutant));
      code.set(call, AtlasOps.hook(ORDER, "lightOrderList",
          "(Ljava/util/List;ILjava/lang/String;)Ljava/lang/Object;"));
      return 1;
    }
    if (k.equals("deco-swap") && call.name.equals("generate")
        && call.desc.equals("(L" + MC + "World;Ljava/util/Random;III)Z")
        && call.owner.equals(MC + s.member)) {
      code.insertBefore(call, new LdcInsnNode(mutant));
      code.set(call, AtlasOps.hook(ORDER, "decoSwap",
          "(Ljava/lang/Object;Ljava/lang/Object;Ljava/util/Random;IIILjava/lang/String;)Z"));
      return 1;
    }
    if (k.equals("ore-swap-125") && call.name.equals("genStandardOre1")) {
      code.insertBefore(call, new LdcInsnNode(mutant));
      code.set(call, AtlasOps.hook(ORDER, "oreSwap125",
          "(Ljava/lang/Object;ILjava/lang/Object;IILjava/lang/String;)V"));
      return 1;
    }
    if (k.equals("queue-sound") && call.owner.equals(MC + "IWorldAccess")
        && call.name.equals("playSound") && call.desc.equals("(Ljava/lang/String;DDDFF)V")) {
      code.insertBefore(call, new LdcInsnNode(mutant));
      code.set(call, AtlasOps.hook(ORDER, "queueSound",
          "(Ljava/lang/Object;Ljava/lang/String;DDDFFLjava/lang/String;)V"));
      return 1;
    }
    if (k.equals("chunk-nibble") && call.owner.equals(MC + "World") && call.name.equals("getChunkData")) {
      InsnList args = new InsnList();
      for (String fld : new String[] {"xSize", "ySize", "zSize"}) {
        args.add(new VarInsnNode(Opcodes.ALOAD, 0));
        args.add(new FieldInsnNode(Opcodes.GETFIELD, MC + "Packet51MapChunk", fld, "I"));
      }
      args.add(new LdcInsnNode(mutant));
      args.add(AtlasOps.hook(ORDER, "chunkNibble", "([BIIILjava/lang/String;)[B"));
      code.insert(call, args);
      return 1;
    }
    if (k.equals("enqueue-swap") && call.owner.equals("java/util/List") && call.name.equals("add")
        && prevField(call, "dataPackets")) {
      code.insertBefore(call, new LdcInsnNode(mutant));
      code.set(call, AtlasOps.hook(HOOKS, "enqueueSwap", "(Ljava/util/List;Ljava/lang/Object;Ljava/lang/String;)Z"));
      return 1;
    }
    if (k.equals("next-tick-125") && call.name.equals("first") && call.desc.equals("()Ljava/lang/Object;")
        && call.getPrevious() instanceof FieldInsnNode
        && ((FieldInsnNode) call.getPrevious()).name.equals("scheduledTickTreeSet")) {
      code.insertBefore(call, new InsnNode(Opcodes.DUP));
      InsnList args = new InsnList();
      args.add(new VarInsnNode(Opcodes.ALOAD, 0));
      args.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, MC + "World", "getWorldTime", "()J", false));
      args.add(new LdcInsnNode(mutant));
      args.add(AtlasOps.hook(HOOKS, "nextTick",
          "(Ljava/util/SortedSet;Ljava/lang/Object;JLjava/lang/String;)Ljava/lang/Object;"));
      code.insert(call, args);
      return 1;
    }
    if (k.equals("delay-tick-125") && call.name.equals("add") && prevField(call, "scheduledTickTreeSet")) {
      InsnList args = new InsnList();
      args.add(new InsnNode(Opcodes.DUP));
      args.add(new LdcInsnNode(mutant));
      args.add(AtlasOps.hook(HOOKS, "delayTick", "(Ljava/lang/Object;Ljava/lang/String;)V"));
      code.insertBefore(call, args);
      return 1;
    }
    return 0;
  }

  private static boolean prevField(MethodInsnNode call, String name) {
    AbstractInsnNode arg = call.getPrevious();
    return arg instanceof VarInsnNode && arg.getPrevious() instanceof FieldInsnNode
        && arg.getPrevious().getOpcode() == Opcodes.GETFIELD
        && ((FieldInsnNode) arg.getPrevious()).name.equals(name);
  }

  private static InsnList intCall(String mutant, int mode, boolean nz) {
    InsnList c = new InsnList();
    c.add(new LdcInsnNode(mutant));
    c.add(new LdcInsnNode(Integer.valueOf(mode)));
    c.add(AtlasOps.hook(HOOKS, nz ? "integerNonZero" : "integer", "(ILjava/lang/String;I)I"));
    return c;
  }

  private AtlasInsnOps() {}
}
