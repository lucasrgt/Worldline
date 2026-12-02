package net.minecraft.src;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.lwjgl.opengl.Display;

/**
 * The real-window title screen scene, compared with the render oracle's {@code gui-main-menu}: no
 * world loads, the pointer rests on window pixel (0, 0) (the LWJGL origin, bottom left, where the
 * render twin's pointer rests when a scene sets none), frame 1 runs one tick and draws the title
 * screen, and at frame 2's poll, before Display.update swaps, the back buffer is read as RGBA
 * rows bottom up, the order glReadPixels returns and the render oracle hashes.
 */
final class ClientstepWindowScene {
  static final int CAPTURE = 2;

  private ClientstepWindowScene() {
  }

  static ClientstepWindowInput start(net.minecraft.client.Minecraft mc) {
    ClientstepScript.require(mc.currentScreen instanceof GuiMainMenu, "the scene does not start on the title screen");
    ClientstepWindowInput input = new ClientstepWindowInput(mc);
    input.focus();
    input.pointAt(0, 0);
    return input;
  }

  static void capture(net.minecraft.client.Minecraft mc, Path out) throws IOException {
    Files.write(out, pixels(mc));
    proof();
    Runtime.getRuntime().halt(0);
  }

  static byte[] pixels(net.minecraft.client.Minecraft mc) {
    int width = mc.displayWidth, height = mc.displayHeight;
    ByteBuffer pixels = org.lwjgl.BufferUtils.createByteBuffer(width * height * 4);
    try {
      Class<?> gl = Class.forName("org.lwjgl.opengl.GL11");
      gl.getMethod("glReadBuffer", int.class).invoke(null, 0x0405); // GL_BACK
      gl.getMethod("glPixelStorei", int.class, int.class).invoke(null, 0x0D05, 1); // GL_PACK_ALIGNMENT
      gl.getMethod("glReadPixels", int.class, int.class, int.class, int.class, int.class, int.class, ByteBuffer.class)
          .invoke(null, 0, 0, width, height, 0x1908, 0x1401, pixels); // GL_RGBA, GL_UNSIGNED_BYTE
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("glReadPixels is unreachable", error);
    }
    byte[] raw = new byte[width * height * 4];
    pixels.get(raw);
    return raw;
  }

  static void proof() {
    System.out.println("CLIENTSTEP_WINDOW=display:" + System.getenv("DISPLAY") + ",created:" + Display.isCreated());
    System.out.println("CLIENTSTEP_CLIENT_SOURCE=" + ClientstepWindowScene.class.getClassLoader()
        .getResource("net/minecraft/client/Minecraft.class"));
    System.out.flush();
  }
}
