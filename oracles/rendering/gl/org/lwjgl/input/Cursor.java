package org.lwjgl.input;

import java.nio.IntBuffer;
import org.lwjgl.LWJGLException;

/** Offscreen no-op replacement for LWJGL Cursor. */
public final class Cursor {
  public Cursor(int width, int height, int xHotspot, int yHotspot, int numImages,
      IntBuffer images, IntBuffer delays) throws LWJGLException {
  }
}
