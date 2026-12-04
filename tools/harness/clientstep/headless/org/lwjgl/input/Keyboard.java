package org.lwjgl.input;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Scripted keyboard for the client lockstep driver; no native input. As in LWJGL, the event
 * queue and the key state are filled by the poll ({@code Display.update}): {@code isKeyDown}
 * answers the state after every event polled so far, whatever the game has consumed with
 * {@code next}, and each event carries its own state and the character the key types on a US
 * layout (0 for releases and for keys that type nothing).
 */
public final class Keyboard {
    public static final int KEY_LSHIFT = 42, KEY_RSHIFT = 54;
    private static final Deque<Event> EVENTS = new ArrayDeque<>();
    private static final boolean[] DOWN = new boolean[256];
    private static final String PLAIN = "\0\0331234567890-=\b\tqwertyuiop[]\r\0asdfghjkl;'`\0\\zxcvbnm,./\0*\0 ";
    private static final String SHIFTED = "\0\033!@#$%^&*()_+\b\tQWERTYUIOP{}\r\0ASDFGHJKL:\"~\0|ZXCVBNM<>?\0*\0 ";
    private static final String[] NAMES = new String[256];
    /** {@code KEY_} constants of LWJGL 2.9.4 without the prefix ({@code *WIN} aliases left out). */
    private static final String TABLE = "0=NONE 1=ESCAPE 2=1 3=2 4=3 5=4 6=5 7=6 8=7 9=8 10=9 11=0"
        + " 12=MINUS 13=EQUALS 14=BACK 15=TAB 16=Q 17=W 18=E 19=R 20=T 21=Y 22=U 23=I 24=O 25=P"
        + " 26=LBRACKET 27=RBRACKET 28=RETURN 29=LCONTROL 30=A 31=S 32=D 33=F 34=G 35=H 36=J 37=K"
        + " 38=L 39=SEMICOLON 40=APOSTROPHE 41=GRAVE 42=LSHIFT 43=BACKSLASH 44=Z 45=X 46=C 47=V"
        + " 48=B 49=N 50=M 51=COMMA 52=PERIOD 53=SLASH 54=RSHIFT 55=MULTIPLY 56=LMENU 57=SPACE"
        + " 58=CAPITAL 59=F1 60=F2 61=F3 62=F4 63=F5 64=F6 65=F7 66=F8 67=F9 68=F10 69=NUMLOCK"
        + " 70=SCROLL 71=NUMPAD7 72=NUMPAD8 73=NUMPAD9 74=SUBTRACT 75=NUMPAD4 76=NUMPAD5 77=NUMPAD6"
        + " 78=ADD 79=NUMPAD1 80=NUMPAD2 81=NUMPAD3 82=NUMPAD0 83=DECIMAL 87=F11 88=F12 100=F13"
        + " 101=F14 102=F15 103=F16 104=F17 105=F18 112=KANA 113=F19 121=CONVERT 123=NOCONVERT"
        + " 125=YEN 141=NUMPADEQUALS 144=CIRCUMFLEX 145=AT 146=COLON 147=UNDERLINE 148=KANJI"
        + " 149=STOP 150=AX 151=UNLABELED 156=NUMPADENTER 157=RCONTROL 167=SECTION 179=NUMPADCOMMA"
        + " 181=DIVIDE 183=SYSRQ 184=RMENU 196=FUNCTION 197=PAUSE 199=HOME 200=UP 201=PRIOR 203=LEFT"
        + " 205=RIGHT 207=END 208=DOWN 209=NEXT 210=INSERT 211=DELETE 218=CLEAR 219=LMETA 220=RMETA"
        + " 221=APPS 222=POWER 223=SLEEP";
    private static Event current;

    static {
        for (String entry : TABLE.split(" ")) {
            int split = entry.indexOf('=');
            NAMES[Integer.parseInt(entry.substring(0, split))] = entry.substring(split + 1);
        }
    }

    private Keyboard() {}

    public static boolean next() {
        current = EVENTS.pollFirst();
        return current != null;
    }

    public static int getEventKey() { return current == null ? 0 : current.key; }
    public static boolean getEventKeyState() { return current != null && current.pressed; }
    public static char getEventCharacter() { return current == null ? 0 : current.character; }
    public static boolean isKeyDown(int key) { return key >= 0 && key < DOWN.length && DOWN[key]; }
    /** The LWJGL 2.9.4 name table: index out of 0..255 throws, a code without a constant is null. */
    public static String getKeyName(int key) { return NAMES[key]; }
    public static void create() {}
    public static boolean isCreated() { return true; }
    public static void enableRepeatEvents(boolean enabled) {}

    /** A key event polled now: queued for {@code next} and applied to the key state. */
    public static void worldlinePush(int key, boolean pressed) {
        char character = pressed ? character(key) : 0;
        if (key >= 0 && key < DOWN.length) DOWN[key] = pressed;
        EVENTS.addLast(new Event(key, pressed, character));
    }

    /**
     * Types one character as a US layout types it: the key's press and release, inside Shift when
     * the character is shifted. False when no key types it.
     */
    public static boolean worldlineType(char typed) {
        int plain = PLAIN.indexOf(typed), shifted = SHIFTED.indexOf(typed);
        if (typed == 0 || plain < 0 && shifted < 0)
            return false;
        boolean shift = plain < 0;
        if (shift)
            worldlinePush(KEY_LSHIFT, true);
        worldlinePush(shift ? shifted : plain, true);
        worldlinePush(shift ? shifted : plain, false);
        if (shift)
            worldlinePush(KEY_LSHIFT, false);
        return true;
    }

    public static void worldlineReset() {
        EVENTS.clear();
        current = null;
        for (int index = 0; index < DOWN.length; index++) DOWN[index] = false;
    }

    private static char character(int key) {
        if (key < 0 || key >= PLAIN.length()) return 0;
        if ((DOWN[29] || DOWN[157])) {
            if (key == 30) return 1;
            if (key == 46) return 3;
            if (key == 47) return 22;
            if (key == 45) return 24;
        }
        boolean shift = DOWN[KEY_LSHIFT] || DOWN[KEY_RSHIFT];
        return (shift ? SHIFTED : PLAIN).charAt(key);
    }

    public static void destroy() {}

    private static final class Event {
        private final int key;
        private final boolean pressed;
        private final char character;
        private Event(int key, boolean pressed, char character) {
            this.key = key;
            this.pressed = pressed;
            this.character = character;
        }
    }
}
