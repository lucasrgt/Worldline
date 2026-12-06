package worldline.stationapi.agent;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import jdk.internal.org.objectweb.asm.ClassReader;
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
 * Rewrites Fabric AppletMain and Minecraft client bytecode at load time (post-Mixin) for
 * windowless offscreen boot, delegating StationAPI reload classes to StationApiReloadRewriter.
 */
final class StationApiTransformer implements ClassFileTransformer, Opcodes {
  private static final String HOOKS = StationApiReloadRewriter.HOOKS;
  private static final String MINECRAFT = "net/minecraft/client/Minecraft";
  private static final String MC_RUNNABLE = "net/minecraft/client/Minecraft$RunnableMinecraft";
  private static final String MC_RUNNABLE_INT = "net/minecraft/client/Minecraft$class_640";
  private static final String MOUSE = "net/minecraft/client/Mouse";
  private static final String MOUSE_INT = "net/minecraft/class_596";
  // Calamus gen2 names of the same classes, for StationAPI on the Ornithe host (the Lazuli loader bridge)
  private static final String MC_RUNNABLE_CALAMUS = "net/minecraft/unmapped/C_40594244";
  private static final String MOUSE_CALAMUS = "net/minecraft/unmapped/C_49760106";
  private static final String APPLET_MAIN =
      "net/fabricmc/loader/impl/game/minecraft/applet/AppletMain";
  private static final String APPLET_LAUNCHER =
      "net/fabricmc/loader/impl/game/minecraft/applet/AppletLauncher";

  @Override
  public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
      ProtectionDomain domain, byte[] bytes) {
    if (className == null) {
      return null;
    }
    try {
      return switch (className) {
        case APPLET_MAIN -> rewriteAppletMain(bytes);
        case StationApiReloadRewriter.STAPI_UTIL -> StationApiReloadRewriter.rewriteUtil(bytes);
        case StationApiReloadRewriter.RELOAD_MGR ->
            StationApiReloadRewriter.rewriteReloadScreenManager(bytes);
        case StationApiReloadRewriter.TAG_LOADER ->
            StationApiReloadRewriter.rewriteTagManagerLoader(bytes);
        case MINECRAFT -> rewriteMinecraft(bytes);
        case MC_RUNNABLE, MC_RUNNABLE_INT, MC_RUNNABLE_CALAMUS -> rewriteRunnableMinecraft(bytes);
        case MOUSE, MOUSE_INT, MOUSE_CALAMUS -> rewriteMouse(bytes);
        default -> null;
      };
    } catch (Throwable error) {
      System.err.println("StationApiTransformer failed on " + className + ": " + error);
      error.printStackTrace(System.err);
      throw new IllegalStateException("StationApiTransformer failed on " + className, error);
    }
  }

  private static byte[] rewriteAppletMain(byte[] bytes) {
    ClassReader cr = new ClassReader(bytes);
    ClassNode cn = StationApiReloadRewriter.read(cr);
    boolean patched = false;
    for (MethodNode mn : cn.methods) {
      if ("main".equals(mn.name) && "([Ljava/lang/String;)V".equals(mn.desc)) {
        StationApiReloadRewriter.clearMethod(mn);
        InsnList insns = mn.instructions;
        insns.add(new VarInsnNode(ALOAD, 0));
        insns.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "resolveGameDir",
            "([Ljava/lang/String;)Ljava/io/File;", false));
        insns.add(new FieldInsnNode(PUTSTATIC, APPLET_LAUNCHER, "gameDir", "Ljava/io/File;"));
        insns.add(new VarInsnNode(ALOAD, 0));
        insns.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "launchHeadless",
            "([Ljava/lang/String;)V", false));
        insns.add(new InsnNode(RETURN));
        patched = true;
      }
    }
    StationApiReloadRewriter.require(patched, "AppletMain#main not found");
    return StationApiReloadRewriter.write(cr, cn);
  }

  private static byte[] rewriteMinecraft(byte[] bytes) {
    ClassReader cr = new ClassReader(bytes);
    ClassNode cn = StationApiReloadRewriter.read(cr);
    boolean sawStart = false, sawInit = false, sawStop = false;
    for (MethodNode mn : cn.methods) {
      if (("startAndConnect".equals(mn.name) || "method_2121".equals(mn.name) || "m_45269355".equals(mn.name))
          && "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V".equals(mn.desc)) {
        rewriteStartAndConnect(mn);
        sawStart = true;
      } else if (("init".equals(mn.name) || "method_2106".equals(mn.name) || "m_81815981".equals(mn.name))
          && "()V".equals(mn.desc)) {
        rewriteInit(mn);
        sawInit = true;
      } else if (("stop".equals(mn.name) || "method_2129".equals(mn.name) || "m_42765535".equals(mn.name))
          && "()V".equals(mn.desc)) {
        mn.instructions.insert(new MethodInsnNode(INVOKESTATIC, HOOKS,
            "destroyOffscreenContext", "()V", false));
        sawStop = true;
      } else if (("tick".equals(mn.name) || "method_2133".equals(mn.name) || "m_57091929".equals(mn.name))
          && "()V".equals(mn.desc)) {
        mn.instructions.insert(new MethodInsnNode(INVOKESTATIC, HOOKS,
            "onMinecraftTickHead", "()V", false));
      } else if (("startSessionCheck".equals(mn.name) || "method_2104".equals(mn.name)
          || "m_54848678".equals(mn.name))
          && "()V".equals(mn.desc)) {
        StationApiReloadRewriter.clearMethod(mn);
        mn.instructions.add(new InsnNode(RETURN));
      }
    }
    StationApiReloadRewriter.require(sawStart && sawInit && sawStop,
        "Minecraft rewrite incomplete: start=" + sawStart + " init=" + sawInit + " stop=" + sawStop);
    return StationApiReloadRewriter.write(cr, cn);
  }

  private static void rewriteStartAndConnect(MethodNode mn) {
    String runnableClass = null, sessionClass = null, sessionField = null, setServer = null;
    for (AbstractInsnNode insn = mn.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      if (insn instanceof MethodInsnNode call && insn.getOpcode() == INVOKESPECIAL
          && "<init>".equals(call.name)) {
        if (("(Ljava/awt/Component;Ljava/awt/Canvas;Lnet/minecraft/client/MinecraftApplet;"
            + "IIZLjava/awt/Frame;)V").equals(call.desc)) {
          runnableClass = call.owner;
        } else if ("(Ljava/lang/String;Ljava/lang/String;)V".equals(call.desc)
            && !call.owner.startsWith("java/")) {
          sessionClass = call.owner;
        }
      } else if (insn instanceof FieldInsnNode field && insn.getOpcode() == PUTFIELD
          && sessionClass != null && field.desc.equals("L" + sessionClass + ";")) {
        sessionField = field.name;
      } else if (insn instanceof MethodInsnNode call && insn.getOpcode() == INVOKEVIRTUAL
          && "(Ljava/lang/String;I)V".equals(call.desc)) {
        setServer = call.name;
      }
    }
    StationApiReloadRewriter.require(
        runnableClass != null && sessionClass != null && sessionField != null,
        "failed to resolve Minecraft startAndConnect targets");
    StationApiReloadRewriter.clearMethod(mn);
    InsnList insns = mn.instructions;
    insns.add(new TypeInsnNode(NEW, runnableClass));
    insns.add(new InsnNode(DUP));
    insns.add(new InsnNode(ACONST_NULL));
    insns.add(new InsnNode(ACONST_NULL));
    insns.add(new InsnNode(ACONST_NULL));
    insns.add(new IntInsnNode(SIPUSH, 854));
    insns.add(new IntInsnNode(SIPUSH, 480));
    insns.add(new InsnNode(ICONST_0));
    insns.add(new InsnNode(ACONST_NULL));
    insns.add(new MethodInsnNode(INVOKESPECIAL, runnableClass, "<init>",
        "(Ljava/awt/Component;Ljava/awt/Canvas;Lnet/minecraft/client/MinecraftApplet;"
            + "IIZLjava/awt/Frame;)V", false));
    insns.add(new VarInsnNode(ASTORE, 3));
    insns.add(new VarInsnNode(ALOAD, 3));
    insns.add(new TypeInsnNode(NEW, sessionClass));
    insns.add(new InsnNode(DUP));
    insns.add(new VarInsnNode(ALOAD, 0));
    insns.add(new LdcInsnNode("Player"));
    insns.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "nonNull",
        "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", false));
    insns.add(new VarInsnNode(ALOAD, 1));
    insns.add(new LdcInsnNode(""));
    insns.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "nonNull",
        "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", false));
    insns.add(new MethodInsnNode(INVOKESPECIAL, sessionClass, "<init>",
        "(Ljava/lang/String;Ljava/lang/String;)V", false));
    insns.add(new FieldInsnNode(PUTFIELD, MINECRAFT, sessionField, "L" + sessionClass + ";"));
    if (setServer != null) {
      insns.add(new VarInsnNode(ALOAD, 3));
      insns.add(new VarInsnNode(ALOAD, 2));
      insns.add(new LdcInsnNode(setServer));
      insns.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "applyServer",
          "(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;)V", false));
    }
    insns.add(new VarInsnNode(ALOAD, 3));
    insns.add(new MethodInsnNode(INVOKEVIRTUAL, MINECRAFT, "run", "()V", false));
    insns.add(new InsnNode(RETURN));
  }

  private static void rewriteInit(MethodNode mn) {
    mn.instructions.insert(new MethodInsnNode(INVOKESTATIC, HOOKS,
        "onMinecraftInitStart", "()V", false));
    int replacedDisplay = 0;
    for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; ) {
      AbstractInsnNode next = insn.getNext();
      if (insn instanceof MethodInsnNode call && insn.getOpcode() == INVOKESTATIC
          && "org/lwjgl/opengl/Display".equals(call.owner)
          && "create".equals(call.name) && "()V".equals(call.desc)) {
        InsnList sub = new InsnList();
        sub.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/Display",
            "isCreated", "()Z", false));
        sub.add(new MethodInsnNode(INVOKESTATIC, HOOKS, "createOffscreenContext", "(Z)V", false));
        mn.instructions.insertBefore(insn, sub);
        mn.instructions.remove(insn);
        replacedDisplay++;
      } else if (insn.getOpcode() == RETURN) {
        mn.instructions.insertBefore(insn, new MethodInsnNode(INVOKESTATIC, HOOKS,
            "onMinecraftInitEnd", "()V", false));
      }
      insn = next;
    }
    StationApiReloadRewriter.require(replacedDisplay >= 1,
        "Display.create() call not found in Minecraft#init");
  }

  private static byte[] rewriteRunnableMinecraft(byte[] bytes) {
    ClassReader cr = new ClassReader(bytes);
    ClassNode cn = StationApiReloadRewriter.read(cr);
    boolean patched = false;
    for (MethodNode mn : cn.methods) {
      if ("handleCrash".equals(mn.name) || "method_2102".equals(mn.name) || "m_49334482".equals(mn.name)) {
        StationApiReloadRewriter.clearMethod(mn);
        mn.instructions.add(new VarInsnNode(ALOAD, 1));
        mn.instructions.add(new MethodInsnNode(INVOKESTATIC, HOOKS,
            "onCrash", "(Ljava/lang/Object;)V", false));
        mn.instructions.add(new InsnNode(RETURN));
        patched = true;
      }
    }
    StationApiReloadRewriter.require(patched, "RunnableMinecraft#handleCrash not found");
    return StationApiReloadRewriter.write(cr, cn);
  }

  private static byte[] rewriteMouse(byte[] bytes) {
    ClassReader cr = new ClassReader(bytes);
    ClassNode cn = StationApiReloadRewriter.read(cr);
    boolean patched = false;
    for (MethodNode mn : cn.methods) {
      if (("unlockCursor".equals(mn.name) || "method_1971".equals(mn.name) || "m_53328103".equals(mn.name))
          && "()V".equals(mn.desc)) {
        StationApiReloadRewriter.clearMethod(mn);
        mn.instructions.add(new InsnNode(ICONST_0));
        mn.instructions.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/input/Mouse",
            "setGrabbed", "(Z)V", false));
        mn.instructions.add(new InsnNode(RETURN));
        patched = true;
      }
    }
    StationApiReloadRewriter.require(patched, "Mouse#unlockCursor not found");
    return StationApiReloadRewriter.write(cr, cn);
  }
}
