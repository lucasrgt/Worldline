package org.lwjgl;

/** Checked exception type the client declares; Display.create throws it when a script part asks. */
public class LWJGLException extends Exception {
    private static final long serialVersionUID = 1L;

    public LWJGLException() {}

    public LWJGLException(String message) {
        super(message);
    }
}
