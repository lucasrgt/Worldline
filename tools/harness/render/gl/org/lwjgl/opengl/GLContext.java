package org.lwjgl.opengl;

/** Offscreen GLContext exposing capabilities of the active Mesa EGL surfaceless context. */
public final class GLContext {
  private static boolean occlusionEnabled;
  private static ContextCapabilities capabilities;

  private GLContext() {
  }

  public static void setOcclusionQueriesEnabled(boolean enabled) {
    occlusionEnabled = enabled;
    capabilities = null;
  }

  public static ContextCapabilities getCapabilities() {
    if (capabilities == null) {
      capabilities = new ContextCapabilities(occlusionEnabled);
    }
    return capabilities;
  }
}
