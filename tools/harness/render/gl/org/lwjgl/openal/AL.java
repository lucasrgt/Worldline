package org.lwjgl.openal;

import org.lwjgl.LWJGLException;

/** Fail-closed OpenAL guard: audio hardware is never opened in headless mode. */
public final class AL {
  private AL() {
  }

  public static boolean isCreated() {
    return false;
  }

  public static void create() throws LWJGLException {
    throw new LWJGLException("OpenAL is disabled in headless offscreen mode");
  }

  public static void destroy() {
  }
}
