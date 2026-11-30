package org.lwjgl.opengl;

import org.lwjgl.LWJGLException;

/** Minimal LWJGL Drawable interface for bytecode link compatibility in windowless mode. */
public interface Drawable {
  void makeCurrent() throws LWJGLException;

  void releaseContext() throws LWJGLException;
}
