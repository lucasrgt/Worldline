package org.lwjgl.opengl;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/** ARB VBO no-op stand-in (unused at runtime while GL_ARB_vertex_buffer_object is false). */
public final class ARBVertexBufferObject {
    private ARBVertexBufferObject() {}

    public static void glGenBuffersARB(IntBuffer buffers) {}
    public static void glBindBufferARB(int target, int buffer) {}
    public static void glBufferDataARB(int target, ByteBuffer data, int usage) {}
}
