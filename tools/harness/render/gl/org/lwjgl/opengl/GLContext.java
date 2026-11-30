package org.lwjgl.opengl;

/** Offscreen GLContext exposing capabilities of the active Mesa EGL surfaceless context. */
public final class GLContext {
  private static ContextCapabilities capabilities;

  private GLContext() {
  }

  public static ContextCapabilities getCapabilities() {
    if (capabilities == null) {
      capabilities = new ContextCapabilities();
    }
    return capabilities;
  }
}
