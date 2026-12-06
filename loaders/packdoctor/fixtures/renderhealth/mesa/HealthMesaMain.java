import java.nio.ByteBuffer;
import java.util.zip.CRC32;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import worldline.render.bridge.WorldlineGlBridge;

/**
 * Drives HealthFrame on a headless Mesa llvmpipe context (no window): 40 frames, each cleared and read back, so a
 * run prints every frame's pixel checksum and the frames that threw. Usage: HealthMesaMain NATIVE_SO.
 */
public final class HealthMesaMain {
    private HealthMesaMain() {
    }

    public static void main(String[] args) throws Exception {
        WorldlineGlBridge.loadLibrary(args[0]);
        long context = WorldlineGlBridge.createContext(64, 64);
        ByteBuffer pixels = BufferUtils.createByteBuffer(64 * 64 * 4);
        byte[] raw = new byte[pixels.capacity()];
        try {
            for (int frame = 0; frame < 40; frame++) {
                GL11.glClearColor(frame / 40.0F, 0.4F, 0.6F, 1.0F);
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
                try {
                    HealthFrame.render(frame);
                } catch (IllegalStateException error) {
                    System.out.println("frame " + frame + " threw " + error.getMessage());
                }
                GL11.glFinish();
                pixels.clear();
                GL11.glReadPixels(0, 0, 64, 64, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
                pixels.get(raw);
                CRC32 crc = new CRC32();
                crc.update(raw);
                System.out.println("frame " + frame + " " + Long.toHexString(crc.getValue()));
            }
        } finally {
            WorldlineGlBridge.destroyContext(context);
        }
    }
}
