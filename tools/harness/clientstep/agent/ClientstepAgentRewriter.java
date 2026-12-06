import java.util.Map;
import java.util.Set;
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
 * Bytecode rewriter used by ClientstepAgent: seeds no-arg {@code new Random()}, routes virtual
 * clock calls to {@code ClientstepClock}, restores Java 8 reflection semantics in jar-mod loader
 * and mod classes via {@code ClientstepJava8Reflect}, and redirects Knot's entry point.
 */
final class ClientstepAgentRewriter {
  private static final String RANDOM = "java/util/Random";
  private static final String FIELD = "java/lang/reflect/Field";
  private static final String FLATTENED_STORAGE =
      "net/modificationstation/stationapi/impl/world/storage/FlattenedWorldStorage";

  private ClientstepAgentRewriter() {
  }

  static ClassNode read(byte[] bytes) {
    ClassNode node = new ClassNode();
    new ClassReader(bytes).accept(node, 0);
    return node;
  }

  static byte[] replaceMain(ClassNode node, String main) {
    int replaced = 0;
    for (int i = 0; i < node.methods.size(); i++) {
      MethodNode method = node.methods.get(i);
      if (method.name.equals("main") && method.desc.equals("([Ljava/lang/String;)V")) {
        clearMethod(method);
        method.instructions.add(new LdcInsnNode(main));
        method.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "ClientstepAgent",
            "launchMain", "(Ljava/lang/String;[Ljava/lang/String;)V", false));
        method.instructions.add(new InsnNode(Opcodes.RETURN));
        replaced++;
      }
    }
    if (replaced == 0)
      throw new IllegalStateException("entry class has no main: " + node.name);
    ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
    node.accept(writer);
    return writer.toByteArray();
  }

  static int countRandomSites(MethodNode method) {
    int count = 0;
    for (AbstractInsnNode insn = method.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      if (site(insn))
        count++;
    }
    return count;
  }

  static byte[] rewrite(ClassNode node, String prefix, String factory, boolean rewriteClock,
      boolean reflection, Map<String, Integer> vanillaSites, Set<String> noops,
      String[] comparable) {
    int replaced = 0;
    if (comparable != null)
      replaced += comparable(node, comparable[0], comparable[1]);
    for (int i = 0; i < node.methods.size(); i++) {
      MethodNode method = node.methods.get(i);
      if (noops.contains(method.name + method.desc)) {
        clearMethod(method);
        method.instructions.add(new InsnNode(Opcodes.RETURN));
        replaced++;
        continue;
      }
      int vanillaLimit = -1;
      if (vanillaSites != null) {
        Integer known = vanillaSites.get(method.name + method.desc);
        vanillaLimit = known == null ? 0 : known.intValue();
      }
      replaced += rewriteMethod(node.name, method, prefix, factory, vanillaLimit, rewriteClock);
      if (reflection)
        replaced += reflection(method, prefix);
      if (node.name.equals(FLATTENED_STORAGE) // Babric or Calamus gen2 (the Lazuli loader bridge) names
          && (method.name.equals("method_1009")
              && method.desc.equals("(Ljava/lang/String;Z)Lnet/minecraft/class_52;")
          || method.name.equals("m_46878601")
              && method.desc.equals("(Ljava/lang/String;Z)Lnet/minecraft/unmapped/C_08489468;")))
        replaced += wrapSaveHandler(method, prefix);
    }
    if (replaced == 0)
      return null;
    ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
    node.accept(writer);
    return writer.toByteArray();
  }

  private static int rewriteMethod(String owner, MethodNode method, String prefix, String factory,
      int vanillaLimit, boolean rewriteClock) {
    boolean ready = (method.access & Opcodes.ACC_STATIC) == 0 && !method.name.equals("<init>");
    int pendingNew = 0, ordinal = 0, replaced = 0;
    InsnList code = method.instructions;
    for (AbstractInsnNode insn = code.getFirst(); insn != null; insn = insn.getNext()) {
      if (rewriteClock && clock(insn)) {
        MethodInsnNode call = (MethodInsnNode) insn;
        call.owner = prefix + "ClientstepClock";
        call.name = call.name.equals("nanoTime") ? "nanos" : "millis";
        replaced++;
        continue;
      }
      if (rewriteClock && date(insn)) {
        MethodInsnNode init = (MethodInsnNode) insn;
        code.insertBefore(init, new MethodInsnNode(Opcodes.INVOKESTATIC, prefix + "ClientstepClock",
            "millis", "()J", false));
        init.desc = "(J)V";
        replaced++;
      }
      if (rewriteClock && calendar(insn)) {
        MethodInsnNode call = (MethodInsnNode) insn;
        call.owner = prefix + "ClientstepClock";
        call.name = "calendar";
        replaced++;
        continue;
      }
      if (shuffle(insn)) {
        MethodInsnNode call = (MethodInsnNode) insn;
        code.insertBefore(call,
            randomCall(ready, owner, method.name, ordinal++, vanillaLimit, factory, prefix));
        call.desc = "(Ljava/util/List;Ljava/util/Random;)V";
        replaced++;
        continue;
      }
      if (site(insn)) {
        AbstractInsnNode dup = insn.getNext(), init = dup.getNext();
        InsnList call =
            randomCall(ready, owner, method.name, ordinal++, vanillaLimit, factory, prefix);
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
      if (insn.getOpcode() == Opcodes.INVOKESPECIAL
          && ((MethodInsnNode) insn).name.equals("<init>")) {
        if (pendingNew > 0)
          pendingNew--;
        else
          ready = (method.access & Opcodes.ACC_STATIC) == 0;
      }
    }
    return replaced;
  }

  private static InsnList randomCall(boolean ready, String owner, String method, int siteIndex,
      int vanillaLimit, String factory, String prefix) {
    String target = (vanillaLimit >= 0 && siteIndex >= vanillaLimit) ? "createMod" : factory;
    InsnList call = new InsnList();
    call.add(ready ? new VarInsnNode(Opcodes.ALOAD, 0) : new InsnNode(Opcodes.ACONST_NULL));
    call.add(new LdcInsnNode(owner));
    call.add(new LdcInsnNode(method));
    call.add(new LdcInsnNode(Integer.valueOf(siteIndex)));
    call.add(new MethodInsnNode(Opcodes.INVOKESTATIC, prefix + "ClientstepRandom", target,
        "(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;I)Ljava/util/Random;", false));
    return call;
  }

  private static int reflection(MethodNode method, String prefix) {
    int replaced = 0;
    for (AbstractInsnNode insn = method.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      int opcode = insn.getOpcode();
      if (opcode == Opcodes.INVOKESTATIC) {
        MethodInsnNode call = (MethodInsnNode) insn;
        if (call.owner.equals("java/lang/Class") && call.name.equals("forName")
            && call.desc.equals("(Ljava/lang/String;)Ljava/lang/Class;")) {
          MethodInsnNode shim = new MethodInsnNode(Opcodes.INVOKESTATIC,
              prefix + "ClientstepJava8Reflect", "forName", call.desc, false);
          method.instructions.set(call, shim);
          insn = shim;
          replaced++;
        }
        continue;
      }
      if (opcode != Opcodes.INVOKEVIRTUAL)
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
      MethodInsnNode shim = new MethodInsnNode(Opcodes.INVOKESTATIC,
          prefix + "ClientstepJava8Reflect", call.name, desc, false);
      method.instructions.set(call, shim);
      insn = shim;
      replaced++;
    }
    return replaced;
  }

  private static int wrapSaveHandler(MethodNode method, String prefix) {
    int replaced = 0;
    String returned = method.desc.substring(method.desc.indexOf(')') + 1);
    for (AbstractInsnNode insn = method.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      if (insn.getOpcode() == Opcodes.ARETURN) {
        method.instructions.insertBefore(insn, new MethodInsnNode(Opcodes.INVOKESTATIC,
            prefix + "ClientstepLoaderHooks", "wrapSaveHandler", "(" + returned + ")" + returned, false));
        replaced++;
      }
    }
    return replaced;
  }

  private static void clearMethod(MethodNode method) {
    method.instructions.clear();
    if (method.tryCatchBlocks != null) method.tryCatchBlocks.clear();
    if (method.localVariables != null) method.localVariables.clear();
  }

  private static boolean clock(AbstractInsnNode insn) {
    if (insn.getOpcode() != Opcodes.INVOKESTATIC) return false;
    MethodInsnNode call = (MethodInsnNode) insn;
    return call.owner.equals("java/lang/System") && call.desc.equals("()J")
        && (call.name.equals("currentTimeMillis") || call.name.equals("nanoTime"));
  }

  private static boolean date(AbstractInsnNode insn) {
    if (insn.getOpcode() != Opcodes.INVOKESPECIAL) return false;
    MethodInsnNode call = (MethodInsnNode) insn;
    return call.owner.equals("java/util/Date") && call.name.equals("<init>") && call.desc.equals("()V");
  }

  private static boolean calendar(AbstractInsnNode insn) {
    if (insn.getOpcode() != Opcodes.INVOKESTATIC) return false;
    MethodInsnNode call = (MethodInsnNode) insn;
    return call.owner.equals("java/util/Calendar") && call.name.equals("getInstance")
        && call.desc.equals("()Ljava/util/Calendar;");
  }

  private static boolean shuffle(AbstractInsnNode insn) {
    if (insn.getOpcode() != Opcodes.INVOKESTATIC) return false;
    MethodInsnNode call = (MethodInsnNode) insn;
    return call.owner.equals("java/util/Collections") && call.name.equals("shuffle")
        && call.desc.equals("(Ljava/util/List;)V");
  }

  private static boolean site(AbstractInsnNode insn) {
    if (insn.getOpcode() != Opcodes.NEW || !RANDOM.equals(((TypeInsnNode) insn).desc)) return false;
    AbstractInsnNode dup = insn.getNext();
    if (dup == null || dup.getOpcode() != Opcodes.DUP) return false;
    AbstractInsnNode init = dup.getNext();
    return init instanceof MethodInsnNode && init.getOpcode() == Opcodes.INVOKESPECIAL
        && RANDOM.equals(((MethodInsnNode) init).owner) && ((MethodInsnNode) init).name.equals("<init>")
        && ((MethodInsnNode) init).desc.equals("()V");
  }

  /** Orders ChunkCoordIntPair by packed (x, z) so treeified HashMap bins match vanilla 1.2.5. */
  private static int comparable(ClassNode node, String x, String z) {
    if (!node.interfaces.contains("java/lang/Comparable"))
      node.interfaces.add("java/lang/Comparable");
    node.signature = "Ljava/lang/Object;Ljava/lang/Comparable<L" + node.name + ";>;";
    int flags = Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC;
    MethodNode compare = new MethodNode(flags, "compareTo", "(Ljava/lang/Object;)I", null, null);
    InsnList code = compare.instructions;
    code.add(new VarInsnNode(Opcodes.ALOAD, 1));
    code.add(new TypeInsnNode(Opcodes.CHECKCAST, node.name));
    code.add(new VarInsnNode(Opcodes.ASTORE, 2));
    packed(code, node.name, 0, x, z);
    packed(code, node.name, 2, x, z);
    code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Long", "compare", "(JJ)I", false));
    code.add(new InsnNode(Opcodes.IRETURN));
    node.methods.add(compare);
    return 1;
  }

  private static void packed(InsnList code, String owner, int slot, String x, String z) {
    code.add(new VarInsnNode(Opcodes.ALOAD, slot));
    code.add(new FieldInsnNode(Opcodes.GETFIELD, owner, x, "I"));
    code.add(new InsnNode(Opcodes.I2L));
    code.add(new IntInsnNode(Opcodes.BIPUSH, 32));
    code.add(new InsnNode(Opcodes.LSHL));
    code.add(new VarInsnNode(Opcodes.ALOAD, slot));
    code.add(new FieldInsnNode(Opcodes.GETFIELD, owner, z, "I"));
    code.add(new LdcInsnNode(Integer.valueOf(Integer.MIN_VALUE)));
    code.add(new InsnNode(Opcodes.IXOR));
    code.add(new InsnNode(Opcodes.I2L));
    code.add(new LdcInsnNode(Long.valueOf(0xFFFFFFFFL)));
    code.add(new InsnNode(Opcodes.LAND));
    code.add(new InsnNode(Opcodes.LOR));
  }
}
