package org.lwjgl.opengl;

import java.awt.Canvas;
import java.nio.ByteBuffer;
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

  public static void makeCurrent() throws LWJGLException {
  }

  public static int getWidth() {
    return mode.getWidth();
  }

  public static int getHeight() {
    return mode.getHeight();
  }

  public static boolean isFullscreen() {
    return false;
  }

  public static void setResizable(boolean resizable) {
  }

  public static int setIcon(ByteBuffer[] icons) {
    return 0;
  }

  public static Drawable getDrawable() {
    throw new UnsupportedOperationException("Display.getDrawable() is forbidden in offscreen mode");
  }
}
