import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.InsnList;
import jdk.internal.org.objectweb.asm.tree.InsnNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.TypeInsnNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

/** Reusable ASM bytecode rewrites for Atlas sensitivity sites (Java 8 compatible). */
final class AtlasOps {
  static final String MC = "net/minecraft/src/";
  static final String HOOKS = "AtlasHooks";
  static final String ORDER = "AtlasOrderHooks";

  static final class Site {
    final String owner, method, desc, kind, member, aux;
    final int param;
    Site(String owner, String method, String desc, String kind, String member, String aux, int param) {
      this.owner = owner; this.method = method; this.desc = desc;
      this.kind = kind; this.member = member; this.aux = aux; this.param = param;
    }
  }

  static int apply(String mutant, Site site, MethodNode method) {
    if (!method.name.equals(site.method) || !method.desc.equals(site.desc)) return 0;
    String k = site.kind;
    if (k.startsWith("lz-")) return AtlasLazuliOps.apply(mutant, site, method);
    if (k.equals("arg-int") || k.equals("arg-int-nz"))
      return wrapArgInt(mutant, site, method, k.equals("arg-int-nz"));
    if (k.equals("arg-flt")) return wrapArgFloat(mutant, site, method);
    if (k.equals("arg-dbl")) return wrapArgDouble(mutant, site, method);
    if (k.equals("swap-dbl") || k.equals("swap-int") || k.equals("swap-flt")) return swapEntry(mutant, site, method);
    if (k.equals("swap-flt-exit")) return swapBeforeReturn(mutant, site, method);
    if (k.equals("ret-int") || k.equals("ret-flt") || k.equals("ret-stack")) return wrapReturn(mutant, site, method);
    if (k.equals("nbt-byte") || k.equals("nbt-long") || k.equals("nbt-biomes"))
      return wrapNbtArg(mutant, site, method);
    if (k.equals("nbt-packet")) return insertObjArg1(mutant, method, ORDER, "mutateNbtPacket");
    if (k.equals("light-table")) return beforeVoidReturnThis(mutant, method, ORDER, "lightTable");
    if (k.equals("swap-height")) return beforeVoidReturnThis(mutant, method, ORDER, "swapHeightMap");
    if (k.equals("light-reverse-125")) return replaceLight125(mutant, method);
    if (k.equals("light-prop")) return insertObjArg1(mutant, method, ORDER, "lightProp");
    if (k.equals("light-skip-decay")) return replaceScheduleLight(mutant, method);
    if (k.equals("flush-sound")) return insertFlushSound(mutant, method);
    if (k.equals("tick-begin") || k.equals("tick-end")) return insertTickMark(method, k.equals("tick-begin"));
    return scanInsns(mutant, site, method);
  }

  private static int wrapArgInt(String mutant, Site s, MethodNode m, boolean nz) {
    InsnList c = new InsnList();
    c.add(new VarInsnNode(Opcodes.ILOAD, s.param));
    c.add(new LdcInsnNode(mutant));
    c.add(new LdcInsnNode(Integer.valueOf(Integer.parseInt(s.aux))));
    c.add(hook(HOOKS, nz ? "integerNonZero" : "integer", "(ILjava/lang/String;I)I"));
    c.add(new VarInsnNode(Opcodes.ISTORE, s.param));
    m.instructions.insert(c);
    return 1;
  }

  private static int wrapArgFloat(String mutant, Site s, MethodNode m) {
    InsnList c = new InsnList();
    c.add(new VarInsnNode(Opcodes.FLOAD, s.param));
    c.add(new LdcInsnNode(mutant));
    c.add(new LdcInsnNode(Integer.valueOf(Integer.parseInt(s.aux))));
    c.add(hook(HOOKS, "flt", "(FLjava/lang/String;I)F"));
    c.add(new VarInsnNode(Opcodes.FSTORE, s.param));
    m.instructions.insert(c);
    return 1;
  }

  private static int wrapArgDouble(String mutant, Site s, MethodNode m) {
    InsnList c = new InsnList();
    c.add(new VarInsnNode(Opcodes.DLOAD, s.param));
    c.add(new LdcInsnNode(mutant));
    c.add(new LdcInsnNode(Integer.valueOf(Integer.parseInt(s.aux))));
    c.add(hook(HOOKS, "dbl", "(DLjava/lang/String;I)D"));
    c.add(new VarInsnNode(Opcodes.DSTORE, s.param));
    m.instructions.insert(c);
    return 1;
  }

  private static int swapEntry(String mutant, Site s, MethodNode m) {
    String fn = s.kind.equals("swap-dbl") ? "swapDoubleFields"
        : s.kind.equals("swap-int") ? "swapIntFields" : "swapFloatFields";
    m.instructions.insert(swapCall(mutant, s, fn));
    return 1;
  }

  private static int swapBeforeReturn(String mutant, Site s, MethodNode m) {
    int hits = 0;
    for (AbstractInsnNode op : m.instructions.toArray()) {
      if (op.getOpcode() == Opcodes.RETURN) {
        m.instructions.insertBefore(op, swapCall(mutant, s, "swapFloatFields"));
        hits++;
      }
    }
    return hits;
  }

  private static InsnList swapCall(String mutant, Site s, String fn) {
    InsnList c = new InsnList();
    c.add(new VarInsnNode(Opcodes.ALOAD, 0));
    c.add(new LdcInsnNode(s.member));
    c.add(new LdcInsnNode(s.aux));
    c.add(new LdcInsnNode(mutant));
    c.add(hook(HOOKS, fn, "(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V"));
    return c;
  }

  private static int wrapReturn(String mutant, Site s, MethodNode m) {
    int hits = 0;
    for (AbstractInsnNode op : m.instructions.toArray()) {
      if (s.kind.equals("ret-int") && op.getOpcode() == Opcodes.IRETURN) {
        InsnList c = new InsnList();
        c.add(new LdcInsnNode(mutant));
        c.add(new LdcInsnNode(Integer.valueOf(s.param)));
        c.add(hook(HOOKS, "integer", "(ILjava/lang/String;I)I"));
        m.instructions.insertBefore(op, c);
        hits++;
      } else if (s.kind.equals("ret-flt") && op.getOpcode() == Opcodes.FRETURN) {
        InsnList c = new InsnList();
        c.add(new LdcInsnNode(mutant));
        c.add(new LdcInsnNode(Integer.valueOf(s.param)));
        c.add(hook(HOOKS, "flt", "(FLjava/lang/String;I)F"));
        m.instructions.insertBefore(op, c);
        hits++;
      } else if (s.kind.equals("ret-stack") && op.getOpcode() == Opcodes.ARETURN) {
        InsnList c = new InsnList();
        c.add(new LdcInsnNode(mutant));
        c.add(hook(ORDER, "mutateStackCount", "(Ljava/lang/Object;Ljava/lang/String;)Ljava/lang/Object;"));
        c.add(new TypeInsnNode(Opcodes.CHECKCAST, MC + "ItemStack"));
        m.instructions.insertBefore(op, c);
        hits++;
      }
    }
    return hits;
  }

  private static int wrapNbtArg(String mutant, Site s, MethodNode m) {
    InsnList c = new InsnList();
    if (s.kind.equals("nbt-byte")) {
      c.add(new VarInsnNode(Opcodes.ILOAD, 2));
      c.add(new VarInsnNode(Opcodes.ALOAD, 1));
      c.add(new LdcInsnNode(s.member));
      c.add(new LdcInsnNode(mutant));
      c.add(hook(HOOKS, "nbtByte", "(BLjava/lang/String;Ljava/lang/String;Ljava/lang/String;)B"));
      c.add(new VarInsnNode(Opcodes.ISTORE, 2));
    } else if (s.kind.equals("nbt-long")) {
      c.add(new VarInsnNode(Opcodes.LLOAD, 2));
      c.add(new VarInsnNode(Opcodes.ALOAD, 1));
      c.add(new LdcInsnNode(s.member));
      c.add(new LdcInsnNode(mutant));
      c.add(hook(HOOKS, "nbtLong", "(JLjava/lang/String;Ljava/lang/String;Ljava/lang/String;)J"));
      c.add(new VarInsnNode(Opcodes.LSTORE, 2));
    } else {
      c.add(new VarInsnNode(Opcodes.ALOAD, 2));
      c.add(new VarInsnNode(Opcodes.ALOAD, 1));
      c.add(new LdcInsnNode(mutant));
      c.add(hook(HOOKS, "anvilBiomes", "([BLjava/lang/String;Ljava/lang/String;)[B"));
      c.add(new VarInsnNode(Opcodes.ASTORE, 2));
    }
    m.instructions.insert(c);
    return 1;
  }

  private static int insertObjArg1(String mutant, MethodNode m, String cls, String fn) {
    InsnList c = new InsnList();
    c.add(new VarInsnNode(Opcodes.ALOAD, 1));
    c.add(new LdcInsnNode(mutant));
    c.add(hook(cls, fn, "(Ljava/lang/Object;Ljava/lang/String;)V"));
    m.instructions.insert(c);
    return 1;
  }

  private static int beforeVoidReturnThis(String mutant, MethodNode m, String cls, String fn) {
    int hits = 0;
    for (AbstractInsnNode op : m.instructions.toArray()) {
      if (op.getOpcode() == Opcodes.RETURN) {
        InsnList c = new InsnList();
        c.add(new VarInsnNode(Opcodes.ALOAD, 0));
        c.add(new LdcInsnNode(mutant));
        c.add(hook(cls, fn, "(Ljava/lang/Object;Ljava/lang/String;)V"));
        m.instructions.insertBefore(op, c);
        hits++;
      }
    }
    return hits;
  }

  private static int replaceLight125(String mutant, MethodNode m) {
    m.instructions.clear();
    m.tryCatchBlocks.clear();
    m.localVariables = null;
    InsnList c = new InsnList();
    c.add(new VarInsnNode(Opcodes.ALOAD, 0));
    c.add(new VarInsnNode(Opcodes.ILOAD, 1));
    c.add(new VarInsnNode(Opcodes.ILOAD, 2));
    c.add(new VarInsnNode(Opcodes.ILOAD, 3));
    c.add(new LdcInsnNode(mutant));
    c.add(hook(ORDER, "updateLightReverse", "(Ljava/lang/Object;IIILjava/lang/String;)V"));
    c.add(new InsnNode(Opcodes.RETURN));
    m.instructions.add(c);
    return 1;
  }

  private static int replaceScheduleLight(String mutant, MethodNode m) {
    m.instructions.clear();
    m.tryCatchBlocks.clear();
    m.localVariables = null;
    InsnList c = new InsnList();
    c.add(new VarInsnNode(Opcodes.ALOAD, 0));
    c.add(new VarInsnNode(Opcodes.ALOAD, 1));
    for (int i = 2; i <= 7; i++) c.add(new VarInsnNode(Opcodes.ILOAD, i));
    c.add(new LdcInsnNode(mutant));
    c.add(hook(ORDER, "scheduleLightUpdate",
        "(Ljava/lang/Object;Ljava/lang/Object;IIIIIILjava/lang/String;)V"));
    c.add(new InsnNode(Opcodes.RETURN));
    m.instructions.add(c);
    return 1;
  }

  private static int insertFlushSound(String mutant, MethodNode m) {
    InsnList c = new InsnList();
    c.add(new LdcInsnNode(mutant));
    c.add(hook(ORDER, "flushSound", "(Ljava/lang/String;)V"));
    m.instructions.insert(c);
    return 1;
  }

  private static int insertTickMark(MethodNode m, boolean begin) {
    m.instructions.insert(hook(HOOKS, begin ? "beginTick" : "endTick", "()V"));
    return 1;
  }

  private static int scanInsns(String mutant, Site s, MethodNode m) {
    return AtlasInsnOps.scan(mutant, s, m);
  }

  static MethodInsnNode hook(String owner, String name, String desc) {
    return new MethodInsnNode(Opcodes.INVOKESTATIC, owner, name, desc, false);
  }

  private AtlasOps() {}
}
