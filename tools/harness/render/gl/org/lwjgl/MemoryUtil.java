package org.lwjgl;

import java.nio.ByteBuffer;
import worldline.render.bridge.WorldlineGlBridge;

/** Direct buffer address helper delegating to JNI GetDirectBufferAddress. */
public final class MemoryUtil {
  private MemoryUtil() {
  }

  public static long getAddress(ByteBuffer buffer) {
    return buffer == null ? 0L : WorldlineGlBridge.bufferAddress(buffer, buffer.position());
  }
}
