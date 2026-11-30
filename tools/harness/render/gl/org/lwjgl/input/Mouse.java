package org.lwjgl.input;

import org.lwjgl.LWJGLException;

/** Offscreen deterministic replacement for LWJGL Mouse. */
public final class Mouse {
  private static int cursorX;
  private static int cursorY;
  private static final boolean[] BUTTONS = new boolean[3];
  private static int deltaX;
  private static int deltaY;

  private Mouse() {
  }

  public static void create() throws LWJGLException {
  }

  public static void destroy() {
  }

  public static boolean next() {
    return false;
  }

  public static int getEventButton() {
    return -1;
  }

  public static boolean getEventButtonState() {
    return false;
  }

  public static int getEventDWheel() {
    return 0;
  }

  public static int getEventX() {
    return 0;
  }

  public static int getEventY() {
    return 0;
  }

  public static int getX() {
    return cursorX;
  }

  public static int getY() {
    return cursorY;
  }

  /** Movement since the last call, as LWJGL reports it (0 unless a probe queued a delta). */
  public static int getDX() {
    int value = deltaX;
    deltaX = 0;
    return value;
  }

  public static int getDY() {
    int value = deltaY;
    deltaY = 0;
    return value;
  }

  /** Queues one mouse movement for the next {@code MouseHelper.mouseXYChange}. */
  public static void worldlineDelta(int dx, int dy) {
    deltaX = dx;
    deltaY = dy;
  }

  public static boolean isButtonDown(int button) {
    return button >= 0 && button < BUTTONS.length && BUTTONS[button];
  }

  /** Held-button state for screens that poll {@link #isButtonDown} ({@code GuiSlot}). */
  public static void worldlineButton(int button, boolean down) {
    BUTTONS[button] = down;
  }

  public static void setCursorPosition(int x, int y) {
    cursorX = x;
    cursorY = y;
  }

  public static void setGrabbed(boolean grabbed) {
  }
}
