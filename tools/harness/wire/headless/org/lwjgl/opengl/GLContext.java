package org.lwjgl.opengl;

/** Pure-Java headless LWJGL GLContext stub for the wire oracle. */
public final class GLContext {
  private static final ContextCapabilities CAPS = new ContextCapabilities();

  private GLContext() {
  }

  public static ContextCapabilities getCapabilities() {
    return CAPS;
  }
}
