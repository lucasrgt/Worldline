package org.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/** Offscreen replacement for LWJGL BufferUtils allocating native-order direct buffers. */
public final class BufferUtils {
  private BufferUtils() {
  }

  public static ByteBuffer createByteBuffer(int size) {
    return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
  }

  public static IntBuffer createIntBuffer(int size) {
    return createByteBuffer(size << 2).asIntBuffer();
  }

  public static FloatBuffer createFloatBuffer(int size) {
    return createByteBuffer(size << 2).asFloatBuffer();
  }
}
