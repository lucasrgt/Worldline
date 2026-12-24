package net.minecraft.src;

/** The names client scripts give to keys and key states. */
final class ClientstepKeys {
  private ClientstepKeys() {}

  /** The key code of a binding's name, {@code h1}..{@code h9} for the hotbar, or a literal code. */
  static int code(GameSettings options, String name) {
    switch (name) {
      case "forward":
        return options.keyBindForward.keyCode;
      case "back":
        return options.keyBindBack.keyCode;
      case "left":
        return options.keyBindLeft.keyCode;
      case "right":
        return options.keyBindRight.keyCode;
      case "jump":
        return options.keyBindJump.keyCode;
      case "sneak":
        return options.keyBindSneak.keyCode;
      case "inventory":
        return options.keyBindInventory.keyCode;
      case "drop":
        return options.keyBindDrop.keyCode;
      case "escape":
        return 1; // Keyboard.KEY_ESCAPE
      default:
        if (name.length() == 2 && name.charAt(0) == 'h' && name.charAt(1) >= '1' && name.charAt(1) <= '9')
          return 2 + name.charAt(1) - '1'; // Keyboard.KEY_1 + n
        return Integer.parseInt(name);
    }
  }

  /** Whether a {@code down} or {@code up} state is a press. */
  static boolean down(String state) {
    ClientstepScript.require(state.equals("down") || state.equals("up"), "key state is down or up");
    return state.equals("down");
  }
}
