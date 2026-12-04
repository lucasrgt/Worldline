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
 * Rewrites three kinds of call site in a game class and nothing else:
 * <ul>
 * <li>{@code NEW java/util/Random; DUP; INVOKESPECIAL <init>()V} becomes
 * {@code ClientstepRandom.create(owner, declaringClass, method, ordinal)}, where owner is
 * {@code this} once initialized and null otherwise, and ordinal counts sites within the method;
 * <li>{@code INVOKESTATIC java/lang/System.currentTimeMillis()J} and {@code nanoTime()J} become
 * {@code ClientstepClock.millis()J} and {@code nanos()J}, and {@code new Date()} becomes
 * {@code new Date(ClientstepClock.millis())} (screenshot names);
 * <li>with {@code -Dclientstep.window=1} (the real-window driver), in {@code Minecraft.run()} the
 * first {@code Display.update()} and the {@code Thread.yield()} become
 * {@code ClientstepWindowHooks.poll()} and {@code frameYield()}, which make those calls themselves;
 * <li>with {@code -Dclientstep.connect=GUICONNECTING,NETWORKMANAGER} (connect mode, the classes'
 * internal names in the twin), the {@code Thread.start()} of {@code GuiConnecting.<init>} becomes
 * {@code run()}, so ThreadConnectToServer connects on the main thread before the next tick, and
 * every return of {@code NetworkManager.<init>} first calls {@code ClientstepConnect.created(this)};
 * the two timer threads NetworkManager starts later, ThreadCloseConnection (quit) and
 * NetworkMasterThread (shutdown), go to {@code ClientstepConnect.closeTimer} and {@code masterTimer}
 * instead of {@code start()};
 * <li>for Minecraft 1.2.5 ({@code -Dclientstep.game=1.2.5}) the hazard the 1.2.5 server, wire and
 * saves twins declare: {@code ChunkCoordIntPair} ({@code sj}) gets a synthetic {@code Comparable}
 * over {@code (x, z)} as {@code LockstepRewriter.addComparable} writes it, so its treeified HashMap
 * bins never fall back to {@code System.identityHashCode}; {@code hashCode} and {@code equals} are
 * untouched. (The client's PlayerUsageSnooper is only started by Minecraft.startGame's
 * {@code func_52004_D}, which the headless boot does not make, so it needs no hook.)
 * </ul>
 * Stack shapes at every boundary outside the replaced instructions are unchanged, so existing
 * stack map frames stay valid.
 */
final class ClientstepRewriter {
  private static final String RANDOM = "java/util/Random";
  private static final boolean WINDOW = "1".equals(System.getProperty("clientstep.window"));
  private static final String[] CONNECT = System.getProperty("clientstep.connect", ",").split(",", -1);

  private ClientstepRewriter() {
  }

  static byte[] rewrite(byte[] bytes, String prefix) {
    return rewrite(bytes, prefix, false);
  }

  static byte[] rewrite(byte[] bytes, String prefix, boolean mc125) {
    ClassNode node = new ClassNode();
    new ClassReader(bytes).accept(node, 0);
    int replaced = 0;
    if (mc125)
      replaced += hazards125(node, prefix);
    for (MethodNode method : node.methods)
      replaced += rewrite(node.name, method, prefix);
    if (WINDOW && node.name.equals("net/minecraft/client/Minecraft"))
      replaced += windowHooks(node, prefix);
    if (node.name.equals(CONNECT[0]))
      replaced += connectInline(node);
    if (node.name.equals(CONNECT[1]))
      replaced += connectHook(node, prefix);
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
    return replaced + (WINDOW ? 0 : ClientstepAwtRewriter.rewrite(method, prefix));
  }

  /** Minecraft.run: the first Display.update and the Thread.yield go to ClientstepWindowHooks. */
  private static int windowHooks(ClassNode node, String prefix) {
    int poll = 0, yield = 0;
    for (MethodNode method : node.methods) {
      if (!method.name.equals("run") || !method.desc.equals("()V"))
        continue;
      for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
        if (insn.getOpcode() != Opcodes.INVOKESTATIC)
          continue;
        MethodInsnNode call = (MethodInsnNode) insn;
        boolean update = call.owner.equals("org/lwjgl/opengl/Display") && call.name.equals("update");
        boolean yielding = call.owner.equals("java/lang/Thread") && call.name.equals("yield");
        if (update && poll++ == 0 || yielding && yield++ == 0) {
          call.owner = prefix + "ClientstepWindowHooks";
          call.name = update ? "poll" : "frameYield";
        }
      }
    }
    if (poll != 2 || yield != 1)
      throw new IllegalStateException("Minecraft.run has " + poll + " Display.update and " + yield
          + " Thread.yield sites");
    return 2;
  }

  /** GuiConnecting.<init>: the ThreadConnectToServer start becomes a call of its run(). */
  private static int connectInline(ClassNode node) {
    int starts = 0;
    for (MethodNode method : node.methods)
      if (method.name.equals("<init>"))
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext())
          if (insn.getOpcode() == Opcodes.INVOKEVIRTUAL && ((MethodInsnNode) insn).name.equals("start")
              && ((MethodInsnNode) insn).desc.equals("()V")) {
            ((MethodInsnNode) insn).name = "run";
            starts++;
          }
    if (starts != 1)
      throw new IllegalStateException("GuiConnecting.<init> has " + starts + " Thread.start sites");
    return 1;
  }

  /** NetworkManager.<init>: ClientstepConnect.created(this) before every return. */
  private static int connectHook(ClassNode node, String prefix) {
    int returns = 0;
    for (MethodNode method : node.methods)
      if (method.name.equals("<init>"))
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext())
          if (insn.getOpcode() == Opcodes.RETURN) {
            InsnList call = new InsnList();
            call.add(new VarInsnNode(Opcodes.ALOAD, 0));
            call.add(new MethodInsnNode(Opcodes.INVOKESTATIC, prefix + "ClientstepConnect", "created",
                "(Ljava/lang/Object;)V", false));
            method.instructions.insertBefore(insn, call);
            returns++;
          }
    if (returns == 0)
      throw new IllegalStateException("NetworkManager.<init> has no return");
    int timers = 0;
    for (MethodNode method : node.methods) {
      boolean quit = method.desc.equals("()V");
      boolean shutdown = method.desc.equals("(Ljava/lang/String;[Ljava/lang/Object;)V");
      if (method.name.equals("<init>") || !quit && !shutdown)
        continue;
      for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext())
        if (insn.getOpcode() == Opcodes.INVOKEVIRTUAL && ((MethodInsnNode) insn).name.equals("start")
            && ((MethodInsnNode) insn).desc.equals("()V")) {
          method.instructions.set(insn, insn = new MethodInsnNode(Opcodes.INVOKESTATIC, prefix + "ClientstepConnect",
              quit ? "closeTimer" : "masterTimer", "(Ljava/lang/Thread;)V", false));
          timers++;
        }
    }
    if (timers != 2)
      throw new IllegalStateException("NetworkManager starts " + timers + " timer threads, not 2");
    return returns + timers;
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

  /** The 1.2.5 hazard: ChunkCoordIntPair is Comparable. */
  private static int hazards125(ClassNode node, String prefix) {
    boolean mapped = !prefix.isEmpty();
    if (node.name.equals(mapped ? "net/minecraft/src/ChunkCoordIntPair" : "sj"))
      return comparable(node, mapped ? "chunkXPos" : "a", mapped ? "chunkZPos" : "b");
    return 0;
  }

  /** compareTo orders by the packed (x, z) pair as LockstepRewriter.addComparable does. */
  private static int comparable(ClassNode node, String x, String z) {
    if (!node.interfaces.contains("java/lang/Comparable"))
      node.interfaces.add("java/lang/Comparable");
    node.signature = "Ljava/lang/Object;Ljava/lang/Comparable<L" + node.name + ";>;";
    MethodNode compare = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, "compareTo",
        "(Ljava/lang/Object;)I", null, null);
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
