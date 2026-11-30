package org.lwjgl;

/** Offscreen replacement for LWJGL LWJGLException. */
public class LWJGLException extends Exception {
  private static final long serialVersionUID = 1L;

  public LWJGLException() {
  }

  public LWJGLException(String message) {
    super(message);
  }

  public LWJGLException(String message, Throwable cause) {
    super(message, cause);
  }
}
