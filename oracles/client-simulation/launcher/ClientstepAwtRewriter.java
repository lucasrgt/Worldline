import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.FrameNode;
import jdk.internal.org.objectweb.asm.tree.LocalVariableNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.TypeInsnNode;

/**
 * Rewrites game AWT text call sites ({@code Graphics.drawString}, {@code PanelCrashReport}'s
 * {@code TextArea}, and {@code Sys.getVersion}) so opt-in {@code awt-seam on} runs observe
 * deterministic AWT text; the clipboard of {@code GuiScreen} can be one that a part holds, under
 * {@code -Djava.awt.headless=true}.
 */
final class ClientstepAwtRewriter {
  private ClientstepAwtRewriter() {
  }

  static int rewrite(MethodNode method, String prefix) {
    int replaced = 0;
    String area = prefix + "ClientstepAwtArea";
    for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
      if (insn.getOpcode() == Opcodes.INVOKEVIRTUAL) {
        MethodInsnNode call = (MethodInsnNode) insn;
        if (("java/awt/Graphics".equals(call.owner) || "java/awt/Graphics2D".equals(call.owner))
            && "drawString".equals(call.name) && "(Ljava/lang/String;II)V".equals(call.desc)) {
          call.setOpcode(Opcodes.INVOKESTATIC);
          call.owner = prefix + "ClientstepAwt";
          call.desc = "(Ljava/awt/Graphics;Ljava/lang/String;II)V";
          call.itf = false;
          replaced++;
        } else if ("java/awt/Graphics2D".equals(call.owner) && "drawString".equals(call.name)
            && "(Ljava/lang/String;FF)V".equals(call.desc)) {
          call.setOpcode(Opcodes.INVOKESTATIC);
          call.owner = prefix + "ClientstepAwt";
          call.name = "drawStringF";
          call.desc = "(Ljava/awt/Graphics2D;Ljava/lang/String;FF)V";
          call.itf = false;
          replaced++;
        } else if ("java/awt/TextArea".equals(call.owner)) {
          call.owner = area;
          replaced++;
        } else if ("java/awt/Toolkit".equals(call.owner) && "getSystemClipboard".equals(call.name)) {
          call.setOpcode(Opcodes.INVOKESTATIC);
          call.owner = prefix + "ClientstepAwt";
          call.desc = "(Ljava/awt/Toolkit;)Ljava/awt/datatransfer/Clipboard;";
          replaced++;
        }
      } else if (insn.getOpcode() == Opcodes.INVOKESTATIC) {
        MethodInsnNode call = (MethodInsnNode) insn;
        if ("org/lwjgl/Sys".equals(call.owner) && "getVersion".equals(call.name)
            && "()Ljava/lang/String;".equals(call.desc)) {
          call.owner = prefix + "ClientstepAwt";
          call.name = "lwjglVersion";
          replaced++;
        }
      } else if (insn.getOpcode() == Opcodes.NEW && "java/awt/TextArea".equals(((TypeInsnNode) insn).desc)) {
        ((TypeInsnNode) insn).desc = area;
        replaced++;
      } else if (insn.getOpcode() == Opcodes.INVOKESPECIAL) {
        MethodInsnNode call = (MethodInsnNode) insn;
        if ("java/awt/TextArea".equals(call.owner)) {
          call.owner = area;
          replaced++;
        }
      }
    }
    if (method.localVariables != null) {
      for (LocalVariableNode lv : method.localVariables) {
        if ("Ljava/awt/TextArea;".equals(lv.desc)) {
          lv.desc = "L" + area + ";";
          replaced++;
        }
      }
    }
    for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
      if (insn instanceof FrameNode) {
        FrameNode frame = (FrameNode) insn;
        replaced += replaceFrameType(frame.local, area) + replaceFrameType(frame.stack, area);
      }
    }
    return replaced;
  }

  private static int replaceFrameType(java.util.List<Object> items, String area) {
    if (items == null)
      return 0;
    int replaced = 0;
    for (int i = 0; i < items.size(); i++) {
      if ("java/awt/TextArea".equals(items.get(i))) {
        items.set(i, area);
        replaced++;
      }
    }
    return replaced;
  }
}
