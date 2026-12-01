package net.minecraft.src;

import java.util.List;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** GUI pointer, slot, hover, enchant-option, button, and key-binding helpers for 1.2.5 scripts. */
final class ClientstepGuiInputs {
  private final net.minecraft.client.Minecraft mc;
  int pointerX;
  int pointerY;

  ClientstepGuiInputs(net.minecraft.client.Minecraft mc) {
    this.mc = mc;
  }

  /**
   * A container slot's centre: clicked with {@code button}, or with {@code doClick} false the
   * pointer only moves there (an LWJGL motion event, button -1), so the frame's drawScreen draws
   * that slot's tooltip.
   */
  String slot(int index, int button, boolean doClick) {
    if (!(mc.currentScreen instanceof GuiContainer)) {
      return "no-screen";
    }
    GuiContainer screen = (GuiContainer) mc.currentScreen;
    List<?> slots = screen.inventorySlots.inventorySlots;
    if (index < 0 || index >= slots.size()) {
      return "missing";
    }
    Slot target = (Slot) slots.get(index);
    int left = (screen.width - screen.xSize) / 2;
    int top = (screen.height - screen.ySize) / 2;
    int gx = left + target.xDisplayPosition + 8;
    int gy = top + target.yDisplayPosition + 8;
    if (!doClick) {
      aim(gx, gy);
      Mouse.worldlinePush(-1, false, 0, pointerX, pointerY);
      return gx + "," + gy;
    }
    return click(gx, gy, button);
  }

  String enchantOption(int option) {
    if (!(mc.currentScreen instanceof GuiEnchantment)) {
      return "no-screen";
    }
    ClientstepScript.require(option >= 0 && option <= 2, "enchant option must be 0..2");
    GuiEnchantment screen = (GuiEnchantment) mc.currentScreen;
    int left = (screen.width - screen.xSize) / 2;
    int top = (screen.height - screen.ySize) / 2;
    return click(left + 70, top + 14 + 19 * option + 8, 0);
  }

  String button(int id) {
    if (mc.currentScreen == null) {
      return "no-screen";
    }
    for (Object value : mc.currentScreen.controlList) {
      GuiButton btn = (GuiButton) value;
      if (btn.id == id) {
        return click(btn.xPosition + btn.field_52008_a / 2,
            btn.yPosition + btn.field_52007_b / 2, 0);
      }
    }
    return "missing";
  }

  /** A press and release of {@code button} at GUI point (gx, gy). */
  String click(int gx, int gy, int button) {
    ClientstepScript.require(mc.currentScreen != null, "GUI click without a screen");
    aim(gx, gy);
    Mouse.worldlinePush(button, true, 0, pointerX, pointerY);
    Mouse.worldlinePush(button, false, 0, pointerX, pointerY);
    return gx + "," + gy;
  }

  /** A press of the left button at GUI point (gx, gy), held: the polled state stays down. */
  String press(int gx, int gy) {
    ClientstepScript.require(mc.currentScreen != null, "GUI press without a screen");
    aim(gx, gy);
    Mouse.worldlinePush(0, true, 0, pointerX, pointerY);
    return gx + "," + gy;
  }

  /** Releases the left button at the pointer. */
  void release() {
    Mouse.worldlinePush(0, false, 0, pointerX, pointerY);
  }

  /**
   * GuiScreen.handleMouseInput inverted: GUI coordinates to LWJGL event coordinates. Vanilla maps
   * an event at (ex, ey) to (ex * width / displayWidth, height - ey * height / displayHeight - 1)
   * in integer arithmetic; the pointer is the smallest window pixel that maps to (gx, gy).
   */
  private void aim(int gx, int gy) {
    GuiScreen screen = mc.currentScreen;
    pointerX = pixel(gx, screen.width, mc.displayWidth);
    pointerY = pixel(screen.height - 1 - gy, screen.height, mc.displayHeight);
  }

  /** The smallest window coordinate e in [0, window) with e * gui / window == scaled. */
  private static int pixel(int scaled, int gui, int window) {
    for (int e = 0; e < window; e++) {
      if (e * gui / window == scaled) {
        return e;
      }
    }
    throw new IllegalStateException("GUI coordinate " + scaled + " is outside the " + gui + "-wide screen");
  }

  String respawn() {
    if (mc.currentScreen instanceof GuiGameOver) {
      return button(1);
    }
    if (mc.currentScreen != null) {
      Keyboard.worldlinePush(1, true);
      Keyboard.worldlinePush(1, false);
      return "escape";
    }
    return "-";
  }

  int key(String name) {
    GameSettings options = mc.gameSettings;
    if ("forward".equals(name)) { return options.keyBindForward.keyCode; }
    if ("back".equals(name)) { return options.keyBindBack.keyCode; }
    if ("left".equals(name)) { return options.keyBindLeft.keyCode; }
    if ("right".equals(name)) { return options.keyBindRight.keyCode; }
    if ("jump".equals(name)) { return options.keyBindJump.keyCode; }
    if ("sneak".equals(name)) { return options.keyBindSneak.keyCode; }
    if ("inventory".equals(name)) { return options.keyBindInventory.keyCode; }
    if ("drop".equals(name)) { return options.keyBindDrop.keyCode; }
    if ("escape".equals(name)) { return 1; }
    if (name.length() == 2 && name.charAt(0) == 'h'
        && name.charAt(1) >= '1' && name.charAt(1) <= '9') {
      return 2 + name.charAt(1) - '1';
    }
    return Integer.parseInt(name);
  }
}
