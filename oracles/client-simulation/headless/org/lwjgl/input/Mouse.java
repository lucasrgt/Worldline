package org.lwjgl.input;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Scripted mouse for the client lockstep driver; no native input, no cursor. As in LWJGL, button
 * events and the button state, the pointer position and the motion are filled by the poll:
 * button events are polled when queued; motion waits for {@code Display.update}, which adds it
 * to the delta {@code getDX} and {@code getDY} return and clear. {@code isButtonDown}, {@code getX}
 * and {@code getY} answer the polled state, whatever the game has consumed with {@code next}.
 */
public final class Mouse {
    private static final Deque<Event> EVENTS = new ArrayDeque<>();
    private static final boolean[] DOWN = new boolean[8];
    private static Event current;
    private static int x, y, pendingDX, pendingDY, dx, dy;

    private Mouse() {}

    public static boolean next() {
        current = EVENTS.pollFirst();
        return current != null;
    }

    public static boolean isButtonDown(int button) {
        return button >= 0 && button < DOWN.length && DOWN[button];
    }
    public static int getEventDWheel() { return current == null ? 0 : current.wheel; }
    public static boolean getEventButtonState() { return current != null && current.pressed; }
    public static int getEventButton() { return current == null ? -1 : current.button; }
    public static int getEventX() { return current == null ? 0 : current.x; }
    public static int getEventY() { return current == null ? 0 : current.y; }
    public static void setGrabbed(boolean grabbed) {}
    public static void setCursorPosition(int newX, int newY) {}
    public static int getDX() { int value = dx; dx = 0; return value; }
    public static int getDY() { int value = dy; dy = 0; return value; }
    public static int getX() { return x; }
    public static int getY() { return y; }
    public static int getDWheel() { return 0; }
    public static void create() {}
    public static boolean isCreated() { return true; }

    /** A button or wheel event polled now at window position (atX, atY). */
    public static void worldlinePush(int button, boolean pressed, int wheel, int atX, int atY) {
        if (button >= 0 && button < DOWN.length) DOWN[button] = pressed;
        x = atX;
        y = atY;
        EVENTS.addLast(new Event(button, pressed, wheel, atX, atY));
    }

    /** Mouse motion, delivered by the next poll. */
    public static void worldlineMove(int moveX, int moveY) {
        pendingDX += moveX;
        pendingDY += moveY;
    }

    /** The poll Display.update makes: queued motion becomes the delta the game reads. */
    public static void worldlinePoll() {
        dx += pendingDX;
        dy += pendingDY;
        pendingDX = 0;
        pendingDY = 0;
    }

    public static void worldlineReset() {
        EVENTS.clear();
        current = null;
        for (int index = 0; index < DOWN.length; index++) DOWN[index] = false;
        pendingDX = pendingDY = dx = dy = 0;
    }

    public static void destroy() {}

    private static final class Event {
        private final int button;
        private final boolean pressed;
        private final int wheel;
        private final int x;
        private final int y;
        private Event(int button, boolean pressed, int wheel, int x, int y) {
            this.button = button;
            this.pressed = pressed;
            this.wheel = wheel;
            this.x = x;
            this.y = y;
        }
    }
}
