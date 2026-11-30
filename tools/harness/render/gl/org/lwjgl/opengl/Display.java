package org.lwjgl.opengl;

import java.awt.Canvas;
import org.lwjgl.LWJGLException;

/**
 * Windowless Display guard: {@link #isCreated()} is permanently {@code false} and any attempt to
 * create a native window fails closed.
 */
public final class Display {
  private static DisplayMode mode = new DisplayMode(854, 480);

  private Display() {
  }

  public static boolean isCreated() {
    return false;
  }

  public static boolean isActive() {
    return true;
  }

  public static boolean isCloseRequested() {
    return false;
  }

  public static DisplayMode getDisplayMode() {
    return mode;
  }

  public static DisplayMode getDesktopDisplayMode() {
    return mode;
  }

  public static void setDisplayMode(DisplayMode next) throws LWJGLException {
    mode = next;
  }

  public static void setFullscreen(boolean fullscreen) throws LWJGLException {
    if (fullscreen) {
      throw new LWJGLException("fullscreen is forbidden in offscreen render oracle");
    }
  }

  public static void setParent(Canvas parent) throws LWJGLException {
  }

  public static void setTitle(String title) {
  }

  public static void create() throws LWJGLException {
    throw new LWJGLException("Display.create() is forbidden in offscreen render oracle");
  }

  public static void update() {
  }

  public static void swapBuffers() throws LWJGLException {
  }

  public static void destroy() {
  }
}
