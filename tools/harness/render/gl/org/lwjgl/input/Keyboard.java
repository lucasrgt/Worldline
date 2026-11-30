package org.lwjgl.input;

import org.lwjgl.LWJGLException;

/** Offscreen deterministic replacement for LWJGL Keyboard. */
public final class Keyboard {
  private static final String[] NAMES = {
      "NONE", "ESCAPE", "1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "MINUS", "EQUALS",
      "BACK", "TAB", "Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P", "LBRACKET", "RBRACKET",
      "RETURN", "LCONTROL", "A", "S", "D", "F", "G", "H", "J", "K", "L", "SEMICOLON",
      "APOSTROPHE", "GRAVE", "LSHIFT", "BACKSLASH", "Z", "X", "C", "V", "B", "N", "M", "COMMA",
      "PERIOD", "SLASH", "RSHIFT", "MULTIPLY", "LMENU", "SPACE"
  };

  private Keyboard() {
  }

  public static void create() throws LWJGLException {
  }

  public static void destroy() {
  }

  public static void enableRepeatEvents(boolean enable) {
  }

  public static boolean next() {
    return false;
  }

  public static int getEventKey() {
    return 0;
  }

  public static boolean getEventKeyState() {
    return false;
  }

  public static char getEventCharacter() {
    return '\0';
  }

  public static boolean isKeyDown(int key) {
    return false;
  }

  public static String getKeyName(int key) {
    if (key >= 0 && key < NAMES.length) {
      return NAMES[key];
    }
    return "KEY_" + key;
  }
}
