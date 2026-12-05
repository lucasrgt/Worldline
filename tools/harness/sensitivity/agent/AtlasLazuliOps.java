import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.Type;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.InsnList;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.TypeInsnNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

/**
 * Rewrites for the optimizer-model ("lz-") Atlas sites (Java 8 compatible). The site's param picks
 * the occurrence in the method (0-based, -1 for every occurrence); aux carries a mode or a name.
 */
final class AtlasLazuliOps {
  private static final String H = "AtlasLazuliHooks", OBJ = "Ljava/lang/Object;", STR = "Ljava/lang/String;";

  private AtlasLazuliOps() {}

  static int apply(String mutant, AtlasOps.Site s, MethodNode m) {
    String k = s.kind;
    if (k.equals("lz-swap-list")) {
      InsnList c = new InsnList();
      c.add(new VarInsnNode(Opcodes.ALOAD, 0));
      c.add(new LdcInsnNode(s.member));
      c.add(new LdcInsnNode(mutant));
      c.add(hook("swapList", "(" + OBJ + STR + STR + ")V"));
      m.instructions.insert(c);
      return 1;
    }
    if (k.equals("lz-eager-use")) {
      InsnList c = new InsnList();
      c.add(new VarInsnNode(Opcodes.ALOAD, 0));
      c.add(new LdcInsnNode(mutant));
      c.add(hook("eagerUse", "(" + OBJ + STR + ")V"));
      m.instructions.insert(c);
      return 1;
    }
    int seen = 0, hits = 0;
    for (AbstractInsnNode op : m.instructions.toArray()) {
      if (!matches(k, s, op)) continue;
      if (s.param >= 0 && seen++ != s.param) continue;
      rewrite(mutant, s, m, op);
      hits++;
      if (k.equals("lz-eager")) break;
    }
    return hits;
  }

  private static boolean matches(String k, AtlasOps.Site s, AbstractInsnNode op) {
    int code = op.getOpcode();
    if (k.equals("lz-iter")) return op instanceof MethodInsnNode && ((MethodInsnNode) op).name.equals("iterator")
        && ((MethodInsnNode) op).desc.equals("()Ljava/util/Iterator;");
    if (k.equals("lz-view") || k.equals("lz-strhash"))
      return op instanceof FieldInsnNode && ((FieldInsnNode) op).name.equals(s.member)
          && (code == Opcodes.GETFIELD || code == Opcodes.GETSTATIC);
    if (k.equals("lz-fma")) return code == Opcodes.DMUL && next(op) == Opcodes.DADD;
    if (k.equals("lz-widen")) return code == Opcodes.FMUL && next(op) == Opcodes.FADD;
    if (k.equals("lz-mul")) return code == Opcodes.IMUL;
    if (k.equals("lz-lmul")) return code == Opcodes.LMUL;
    if (k.equals("lz-stale")) return code == Opcodes.FRETURN;
    if (k.equals("lz-tie")) return code == Opcodes.IRETURN;
    if (k.equals("lz-eager"))
      return code == Opcodes.PUTSTATIC && ((FieldInsnNode) op).desc.equals("L" + s.owner + ";");
    if (!(op instanceof MethodInsnNode)) return false;
    MethodInsnNode call = (MethodInsnNode) op;
    if (k.equals("lz-cleared")) return call.name.equals("get") && call.desc.equals("()" + OBJ)
        && call.owner.startsWith("java/lang/ref/");
    if (k.equals("lz-text")) {
      String o = call.owner;
      boolean thrown = o.endsWith("Exception") || o.endsWith("Throwable") || o.endsWith("Error");
      return (thrown && call.name.equals("toString") && call.desc.equals("()" + STR))
          || (thrown && call.name.equals("printStackTrace") && call.desc.equals("(Ljava/io/PrintWriter;)V"))
          || (call.owner.equals("java/lang/StringBuilder") && call.name.equals("append")
              && call.desc.equals("(" + OBJ + ")Ljava/lang/StringBuilder;"));
    }
    return false;
  }

  private static int next(AbstractInsnNode op) {
    AbstractInsnNode n = op.getNext();
    while (n != null && n.getOpcode() < 0 && n.getType() != AbstractInsnNode.FRAME) n = n.getNext();
    return n == null ? -1 : n.getOpcode();
  }

  private static AbstractInsnNode nextReal(AbstractInsnNode op) {
    AbstractInsnNode n = op.getNext();
    while (n.getOpcode() < 0) n = n.getNext();
    return n;
  }

  private static void rewrite(String mutant, AtlasOps.Site s, MethodNode m, AbstractInsnNode op) {
    String k = s.kind;
    InsnList c = new InsnList();
    if (k.equals("lz-iter")) {
      c.add(new LdcInsnNode(mutant));
      c.add(new LdcInsnNode(Integer.valueOf(Integer.parseInt(s.aux))));
      c.add(hook("iter", "(" + OBJ + STR + "I)Ljava/util/Iterator;"));
      m.instructions.insertBefore(op, c);
      m.instructions.remove(op);
    } else if (k.equals("lz-view") || k.equals("lz-strhash")) {
      c.add(new LdcInsnNode(mutant));
      if (k.equals("lz-view")) {
        c.add(new LdcInsnNode(Integer.valueOf(Integer.parseInt(s.aux))));
        c.add(hook("view", "(" + OBJ + STR + "I)" + OBJ));
      } else {
        c.add(hook("stringHash", "(" + OBJ + STR + ")" + OBJ));
      }
      c.add(new TypeInsnNode(Opcodes.CHECKCAST, Type.getType(((FieldInsnNode) op).desc).getInternalName()));
      m.instructions.insert(op, c);
    } else if (k.equals("lz-fma") || k.equals("lz-widen")) {
      boolean d = k.equals("lz-fma");
      AbstractInsnNode add = nextReal(op);
      c.add(new LdcInsnNode(mutant));
      c.add(hook(d ? "fma" : "widen", d ? "(DDD" + STR + ")D" : "(FFF" + STR + ")F"));
      m.instructions.insertBefore(op, c);
      m.instructions.remove(add);
      m.instructions.remove(op);
    } else if (k.equals("lz-mul") || k.equals("lz-lmul")) {
      boolean i = k.equals("lz-mul");
      c.add(new LdcInsnNode(mutant));
      c.add(hook(i ? "mul" : "lmul", i ? "(II" + STR + ")I" : "(JJ" + STR + ")J"));
      m.instructions.insertBefore(op, c);
      m.instructions.remove(op);
    } else if (k.equals("lz-stale")) {
      c.add(new LdcInsnNode(mutant));
      c.add(hook("stale", "(F" + STR + ")F"));
      m.instructions.insertBefore(op, c);
    } else if (k.equals("lz-cleared")) {
      c.add(new LdcInsnNode(mutant));
      c.add(hook("cleared", "(" + OBJ + STR + ")" + OBJ));
      m.instructions.insert(op, c);
    } else if (k.equals("lz-tie")) {
      String[] fields = {"scheduledTime", "scheduledTime", "tickEntryID", "tickEntryID"};
      for (int i = 0; i < 4; i++) {
        c.add(new VarInsnNode(Opcodes.ALOAD, i % 2));
        c.add(new FieldInsnNode(Opcodes.GETFIELD, s.owner, fields[i], "J"));
      }
      c.add(new LdcInsnNode(mutant));
      c.add(hook("tie", "(IJJJJ" + STR + ")I"));
      m.instructions.insertBefore(op, c);
    } else if (k.equals("lz-eager")) {
      c.add(new LdcInsnNode(Type.getObjectType(s.owner)));
      c.add(new LdcInsnNode(s.member));
      c.add(new LdcInsnNode(s.aux));
      c.add(hook("eagerInit", "(Ljava/lang/Class;" + STR + STR + ")V"));
      m.instructions.insert(op, c);
    } else {
      MethodInsnNode call = (MethodInsnNode) op;
      c.add(new LdcInsnNode(mutant));
      if (call.name.equals("toString")) c.add(hook("text", "(" + OBJ + STR + ")" + STR));
      else if (call.name.equals("append"))
        c.add(hook("append", "(Ljava/lang/StringBuilder;" + OBJ + STR + ")Ljava/lang/StringBuilder;"));
      else c.add(hook("trace", "(Ljava/lang/Throwable;Ljava/io/PrintWriter;" + STR + ")V"));
      m.instructions.insertBefore(op, c);
      m.instructions.remove(op);
    }
  }

  private static MethodInsnNode hook(String name, String desc) {
    return AtlasOps.hook(H, name, desc);
  }
}
