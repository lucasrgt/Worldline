package org.lwjgl.input;

import java.nio.IntBuffer;
import org.lwjgl.LWJGLException;

/** Cursor stand-in for MouseHelper's construction; holds nothing. */
public final class Cursor {
    public Cursor(int width, int height, int x, int y, int images, IntBuffer pixels, IntBuffer delays)
            throws LWJGLException {}
}
