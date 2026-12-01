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
    private static Event current;

    private Keyboard() {}

    public static boolean next() {
        current = EVENTS.pollFirst();
        return current != null;
    }

    public static int getEventKey() { return current == null ? 0 : current.key; }
    public static boolean getEventKeyState() { return current != null && current.pressed; }
    public static char getEventCharacter() { return current == null ? 0 : current.character; }
    public static boolean isKeyDown(int key) { return key >= 0 && key < DOWN.length && DOWN[key]; }
    public static String getKeyName(int key) { return Integer.toString(key); }
    public static void create() {}
    public static boolean isCreated() { return true; }
    public static void enableRepeatEvents(boolean enabled) {}

    /** A key event polled now: queued for {@code next} and applied to the key state. */
    public static void worldlinePush(int key, boolean pressed) {
        char character = pressed ? character(key) : 0;
        if (key >= 0 && key < DOWN.length) DOWN[key] = pressed;
        EVENTS.addLast(new Event(key, pressed, character));
    }

    public static void worldlineReset() {
        EVENTS.clear();
        current = null;
        for (int index = 0; index < DOWN.length; index++) DOWN[index] = false;
    }

    private static char character(int key) {
        if (key < 0 || key >= PLAIN.length()) return 0;
        boolean shift = DOWN[KEY_LSHIFT] || DOWN[KEY_RSHIFT];
        return (shift ? SHIFTED : PLAIN).charAt(key);
    }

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
