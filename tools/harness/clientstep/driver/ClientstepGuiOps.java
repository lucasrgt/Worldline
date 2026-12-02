package net.minecraft.src;

import org.lwjgl.input.Keyboard;

/**
 * Direct GUI pointer ops ({@code gui move|down|up|click X Y [B]}), pointer coordinate conversion
 * and singleplayer {@code type} helper, split from {@link ClientstepInputs} to stay compact.
 */
final class ClientstepGuiOps {
  private ClientstepGuiOps() {
  }

  /** Applies {@code gui move|down|up|click X Y [B]} in scaled GUI coordinates. */
  static String gui(net.minecraft.client.Minecraft mc, ClientstepInputs inputs, String[] op) {
    if (mc.currentScreen == null) {
      return "no-screen";
    }
    String mode = op[1];
    int x = Integer.parseInt(op[2]);
    int y = Integer.parseInt(op[3]);
    int button = op.length >= 5 ? Integer.parseInt(op[4]) : 0;
    if ("move".equals(mode)) {
      inputs.moveTo(x, y);
      inputs.sink().wheel(0, inputs.pointerX, inputs.pointerY);
      return x + "," + y;
    }
    if ("down".equals(mode)) {
      inputs.moveTo(x, y);
      inputs.sink().button(button, true, inputs.pointerX, inputs.pointerY);
      return x + "," + y;
    }
    if ("up".equals(mode)) {
      inputs.moveTo(x, y);
      inputs.sink().button(button, false, inputs.pointerX, inputs.pointerY);
      return x + "," + y;
    }
    if ("click".equals(mode)) {
      inputs.moveTo(x, y);
      inputs.sink().button(button, true, inputs.pointerX, inputs.pointerY);
      inputs.sink().button(button, false, inputs.pointerX, inputs.pointerY);
      return x + "," + y;
    }
    throw new IllegalArgumentException("gui mode is move, down, up or click: " + mode);
  }

  /** Types US-layout characters through the LWJGL keyboard stand-in (works in any GuiScreen). */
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

  /** The smallest window coordinate e in [0, window) with e * gui / window == scaled. */
  static int pixel(int scaled, int gui, int window) {
    for (int e = 0; e < window; e++) {
      if (e * gui / window == scaled) {
        return e;
      }
    }
    throw new IllegalStateException("GUI coordinate " + scaled + " is outside the " + gui + "-wide screen");
  }
}
