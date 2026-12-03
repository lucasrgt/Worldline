package net.minecraft.src;

import java.lang.reflect.Field;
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
    Container container = containerOf(mc.currentScreen);
    if (container == null) {
      return "no-screen";
    }
    List<?> slots = container.inventorySlots;
    if (index < 0 || index >= slots.size()) {
      return "missing";
    }
    Slot target = (Slot) slots.get(index);
    int[] origin = originOf(mc.currentScreen);
    int gx = origin[0] + target.xDisplayPosition + 8;
    int gy = origin[1] + target.yDisplayPosition + 8;
    if (!doClick) {
      aim(gx, gy);
      Mouse.worldlinePush(-1, false, 0, pointerX, pointerY);
      return gx + "," + gy;
    }
    return click(gx, gy, button);
  }

  private static Container containerOf(GuiScreen screen) {
    if (screen instanceof GuiContainer) {
      return ((GuiContainer) screen).inventorySlots;
    }
    if (screen == null) {
      return null;
    }
    Object found = screenField(screen, "inventorySlots");
    return found instanceof Container ? (Container) found : null;
  }

  private static int[] originOf(GuiScreen screen) {
    if (screen instanceof GuiContainer) {
      GuiContainer gc = (GuiContainer) screen;
      return new int[] {(screen.width - gc.xSize) / 2, (screen.height - gc.ySize) / 2};
    }
    Object left = screenField(screen, "guiLeft");
    Object top = screenField(screen, "guiTop");
    if (left instanceof Integer && top instanceof Integer) {
      return new int[] {((Integer) left).intValue(), ((Integer) top).intValue()};
    }
    Object xs = screenField(screen, "xSize");
    Object ys = screenField(screen, "ySize");
    int xSize = xs instanceof Integer ? ((Integer) xs).intValue() : 176;
    int ySize = ys instanceof Integer ? ((Integer) ys).intValue() : 166;
    return new int[] {(screen.width - xSize) / 2, (screen.height - ySize) / 2};
  }

  private static Object screenField(Object obj, String name) {
    for (Class<?> type = obj.getClass(); type != null && type != Object.class;
        type = type.getSuperclass()) {
      try {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(obj);
      } catch (NoSuchFieldException ignored) {
      } catch (IllegalAccessException ignored) {
        return null;
      }
    }
    return null;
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

  /** Direct scaled GUI pointer ops: {@code gui move|down|up|click X Y [B]}. */
  String gui(String[] op) {
    if (mc.currentScreen == null) {
      return "no-screen";
    }
    String mode = op[1];
    int gx = Integer.parseInt(op[2]);
    int gy = Integer.parseInt(op[3]);
    int btn = op.length >= 5 ? Integer.parseInt(op[4]) : 0;
    if ("move".equals(mode)) {
      aim(gx, gy);
      Mouse.worldlinePush(-1, false, 0, pointerX, pointerY);
      return gx + "," + gy;
    }
    if ("down".equals(mode)) {
      aim(gx, gy);
      Mouse.worldlinePush(btn, true, 0, pointerX, pointerY);
      return gx + "," + gy;
    }
    if ("up".equals(mode)) {
      aim(gx, gy);
      Mouse.worldlinePush(btn, false, 0, pointerX, pointerY);
      return gx + "," + gy;
    }
    if ("click".equals(mode)) {
      return click(gx, gy, btn);
    }
    throw new IllegalArgumentException("gui mode is move, down, up or click: " + mode);
  }

  /** Types US-layout characters via LWJGL Keyboard stand-in. */
  static String type(String[] op) {
    StringBuilder text = new StringBuilder();
    for (int i = 1; i < op.length; i++) {
      if (i > 1) {
        text.append(' ');
      }
      text.append(op[i]);
    }
    for (int i = 0; i < text.length(); i++) {
      char ch = text.charAt(i);
      ClientstepScript.require(Keyboard.worldlineType(ch), "no key types '" + ch + "'");
    }
    return "typed";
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
