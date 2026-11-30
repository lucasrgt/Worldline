package org.lwjgl.input;

import org.lwjgl.LWJGLException;

/** Offscreen deterministic replacement for LWJGL Mouse. */
public final class Mouse {
  private static int cursorX;
  private static int cursorY;
  private static final boolean[] BUTTONS = new boolean[3];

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

  public static int getDX() {
    return 0;
  }

  public static int getDY() {
    return 0;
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
