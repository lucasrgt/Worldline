package worldline.stationapi.agent;

import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.Type;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.InsnList;
import jdk.internal.org.objectweb.asm.tree.InsnNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.TypeInsnNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

/**
 * Rewrites StationAPI's async worker creation, reload screen manager, and TagManagerLoader so
 * resource and tag reloads execute deterministically inline on the main/init thread.
 */
final class StationApiReloadRewriter implements Opcodes {
  static final String HOOKS = "worldline/stationapi/headless/StationApiHeadlessHooks";
  static final String STAPI_UTIL = "net/modificationstation/stationapi/api/util/Util";
  static final String RELOAD_MGR =
      "net/modificationstation/stationapi/api/client/resource/ReloadScreenManager";
  static final String TAG_LOADER =
      "net/modificationstation/stationapi/api/tag/TagManagerLoader";
  private static final String RELOAD_MGR_IMPL =
      "net/modificationstation/stationapi/impl/client/resource/ReloadScreenManagerImpl";
  private static final String RELOAD_APP_EXEC =
      "net/modificationstation/stationapi/impl/client/resource/ReloadScreenApplicationExecutor";
  private static final String COMPOSITE_RELOAD =
      "net/modificationstation/stationapi/api/resource/CompositeResourceReload";

  private StationApiReloadRewriter() {
  }

  static byte[] rewriteUtil(byte[] bytes) {
    ClassReader cr = new ClassReader(bytes);
    ClassNode cn = read(cr);
    boolean patched = false;
    for (MethodNode mn : cn.methods) {
      if ("createWorker".equals(mn.name)
          && "(Ljava/lang/String;)Ljava/util/concurrent/ExecutorService;".equals(mn.desc)) {
        clearMethod(mn);
        mn.instructions.add(new VarInsnNode(ALOAD, 0));
        mn.instructions.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "createInlineWorker",
            "(Ljava/lang/String;)Ljava/util/concurrent/ExecutorService;", false));
        mn.instructions.add(new InsnNode(ARETURN));
        patched = true;
      }
    }
    require(patched, "Util#createWorker not found");
    return write(cr, cn);
  }

  static byte[] rewriteReloadScreenManager(byte[] bytes) {
    ClassReader cr = new ClassReader(bytes);
    ClassNode cn = read(cr);
    int patched = 0;
    for (MethodNode mn : cn.methods) {
      if ("openEarly".equals(mn.name) && "()V".equals(mn.desc)) {
        clearMethod(mn);
        InsnList insns = mn.instructions;
        insns.add(new InsnNode(ICONST_0));
        insns.add(new FieldInsnNode(PUTSTATIC, RELOAD_MGR_IMPL, "isMinecraftDone", "Z"));
        insns.add(new FieldInsnNode(GETSTATIC, RELOAD_APP_EXEC, "INSTANCE",
            "L" + RELOAD_APP_EXEC + ";"));
        insns.add(new FieldInsnNode(PUTSTATIC, RELOAD_MGR, "applicationExecutor",
            "Ljava/util/concurrent/Executor;"));
        insns.add(new TypeInsnNode(NEW, COMPOSITE_RELOAD));
        insns.add(new InsnNode(DUP));
        insns.add(new MethodInsnNode(INVOKESPECIAL, COMPOSITE_RELOAD, "<init>", "()V", false));
        insns.add(new MethodInsnNode(INVOKESTATIC, "java/util/Optional", "of",
            "(Ljava/lang/Object;)Ljava/util/Optional;", false));
        insns.add(new FieldInsnNode(PUTSTATIC, RELOAD_MGR, "currentReload",
            "Ljava/util/Optional;"));
        insns.add(new MethodInsnNode(INVOKESTATIC, "java/util/Optional", "empty",
            "()Ljava/util/Optional;", false));
        insns.add(new FieldInsnNode(PUTSTATIC, RELOAD_MGR, "thread", "Ljava/util/Optional;"));
        insns.add(new InsnNode(ACONST_NULL));
        insns.add(new FieldInsnNode(PUTSTATIC, RELOAD_MGR, "reloadScreen",
            "Lnet/modificationstation/stationapi/api/client/resource/ReloadScreen;"));
        insns.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "onInlineReloadOpenEarly", "()V", false));
        insns.add(new InsnNode(RETURN));
        patched++;
      } else if ("isReloadStarted".equals(mn.name) && "()Z".equals(mn.desc)) {
        clearMethod(mn);
        mn.instructions.add(new FieldInsnNode(GETSTATIC, RELOAD_MGR, "currentReload",
            "Ljava/util/Optional;"));
        mn.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, "java/util/Optional",
            "isPresent", "()Z", false));
        mn.instructions.add(new InsnNode(IRETURN));
        patched++;
      } else if ("isReloadComplete".equals(mn.name) && "()Z".equals(mn.desc)) {
        clearMethod(mn);
        mn.instructions.add(new FieldInsnNode(GETSTATIC, RELOAD_MGR, "currentReload",
            "Ljava/util/Optional;"));
        mn.instructions.add(new LdcInsnNode(Type.getObjectType(RELOAD_MGR)));
        mn.instructions.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "completeReload",
            "(Ljava/util/Optional;Ljava/lang/Class;)Z", false));
        mn.instructions.add(new InsnNode(IRETURN));
        patched++;
      }
    }
    require(patched == 3, "ReloadScreenManager expected 3 methods, patched " + patched);
    return write(cr, cn);
  }

  static byte[] rewriteTagManagerLoader(byte[] bytes) {
    ClassReader cr = new ClassReader(bytes);
    ClassNode cn = read(cr);
    boolean patched = false;
    for (MethodNode mn : cn.methods) {
      if ("reload".equals(mn.name) && mn.desc.endsWith(")Ljava/util/concurrent/CompletableFuture;")) {
        mn.instructions.insert(new MethodInsnNode(INVOKESTATIC, HOOKS,
            "onTagManagerReloadEnter", "()V", false));
        for (AbstractInsnNode insn = mn.instructions.getFirst();
            insn != null; insn = insn.getNext()) {
          if (insn.getOpcode() == ARETURN) {
            InsnList exit = new InsnList();
            exit.add(new InsnNode(DUP));
            exit.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "onTagManagerReloadExit",
                "(Ljava/util/concurrent/CompletableFuture;)V", false));
            mn.instructions.insertBefore(insn, exit);
          }
        }
        patched = true;
      }
    }
    require(patched, "TagManagerLoader#reload not found");
    return write(cr, cn);
  }

  static void clearMethod(MethodNode mn) {
    mn.instructions.clear();
    if (mn.tryCatchBlocks != null) {
      mn.tryCatchBlocks.clear();
    }
    if (mn.localVariables != null) {
      mn.localVariables.clear();
    }
  }

  static ClassNode read(ClassReader cr) {
    ClassNode cn = new ClassNode();
    cr.accept(cn, 0);
    return cn;
  }

  static byte[] write(ClassReader cr, ClassNode cn) {
    ClassWriter cw = new ClassWriter(cr, ClassWriter.COMPUTE_MAXS);
    cn.accept(cw);
    return cw.toByteArray();
  }

  static void require(boolean condition, String message) {
    if (!condition) {
      throw new IllegalStateException(message);
    }
  }
}
