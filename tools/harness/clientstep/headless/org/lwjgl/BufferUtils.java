package org.lwjgl;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Direct buffers in native order, as LWJGL allocates them (ScreenShotHelper reads pixels into one). */
public final class BufferUtils {
    private BufferUtils() {}

    public static ByteBuffer createByteBuffer(int size) {
        return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());
    }
}
