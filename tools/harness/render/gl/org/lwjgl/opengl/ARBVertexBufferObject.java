package org.lwjgl.opengl;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/** Offscreen stub for ARBVertexBufferObject (Tessellator.tryVBO is false in Beta 1.7.3). */
public final class ARBVertexBufferObject {
  private ARBVertexBufferObject() {
  }

  public static void glGenBuffersARB(IntBuffer buffers) {
    throw new UnsupportedOperationException("VBO path is disabled in render oracle");
  }

  public static void glBindBufferARB(int target, int buffer) {
    throw new UnsupportedOperationException("VBO path is disabled in render oracle");
  }

  public static void glBufferDataARB(int target, ByteBuffer data, int usage) {
    throw new UnsupportedOperationException("VBO path is disabled in render oracle");
  }
}
