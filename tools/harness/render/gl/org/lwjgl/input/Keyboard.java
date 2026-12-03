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

  private static final boolean[] KEYS = new boolean[256];

  private Keyboard() {
  }

  public static void worldlineKey(int key, boolean down) {
    if (key >= 0 && key < KEYS.length) {
      KEYS[key] = down;
    }
  }

  public static void worldlineReset() {
    java.util.Arrays.fill(KEYS, false);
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
    return key >= 0 && key < KEYS.length && KEYS[key];
  }

  /** LWJGL 2.9.4 key names above {@code SPACE}; codes without a constant have no name. */
  private static final String HIGH_NAMES = "58=CAPITAL 59=F1 60=F2 61=F3 62=F4 63=F5 64=F6 65=F7"
      + " 66=F8 67=F9 68=F10 69=NUMLOCK 70=SCROLL 71=NUMPAD7 72=NUMPAD8 73=NUMPAD9 74=SUBTRACT"
      + " 75=NUMPAD4 76=NUMPAD5 77=NUMPAD6 78=ADD 79=NUMPAD1 80=NUMPAD2 81=NUMPAD3 82=NUMPAD0"
      + " 83=DECIMAL 87=F11 88=F12 100=F13 101=F14 102=F15 103=F16 104=F17 105=F18 112=KANA"
      + " 113=F19 121=CONVERT 123=NOCONVERT 125=YEN 141=NUMPADEQUALS 144=CIRCUMFLEX 145=AT"
      + " 146=COLON 147=UNDERLINE 148=KANJI 149=STOP 150=AX 151=UNLABELED 156=NUMPADENTER"
      + " 157=RCONTROL 167=SECTION 179=NUMPADCOMMA 181=DIVIDE 183=SYSRQ 184=RMENU 196=FUNCTION"
      + " 197=PAUSE 199=HOME 200=UP 201=PRIOR 203=LEFT 205=RIGHT 207=END 208=DOWN 209=NEXT"
      + " 210=INSERT 211=DELETE 218=CLEAR 219=LMETA 220=RMETA 221=APPS 222=POWER 223=SLEEP";

  public static String getKeyName(int key) {
    if (key >= 0 && key < NAMES.length) {
      return NAMES[key];
    }
    for (String entry : HIGH_NAMES.split(" ")) {
      if (entry.startsWith(key + "=")) {
        return entry.substring(entry.indexOf('=') + 1);
      }
    }
    return null;
  }
}
