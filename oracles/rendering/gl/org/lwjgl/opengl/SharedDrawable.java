package org.lwjgl.opengl;

import org.lwjgl.LWJGLException;

/** Fail-closed SharedDrawable stub: secondary GL contexts are forbidden in windowless mode. */
public final class SharedDrawable implements Drawable {
  public SharedDrawable(Drawable drawable) throws LWJGLException {
    throw new LWJGLException("SharedDrawable is forbidden in offscreen mode");
  }

  @Override
  public void makeCurrent() throws LWJGLException {
    throw new LWJGLException("SharedDrawable is forbidden in offscreen mode");
  }

  @Override
  public void releaseContext() throws LWJGLException {
  }
}
