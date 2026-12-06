package org.lwjgl.opengl;

/** Minimal LWJGL GL13 multitexture stub for windowless Minecraft 1.2.5 client boot. */
public final class GL13 {
  public static final int GL_TEXTURE0 = 0x84C0;
  public static final int GL_TEXTURE1 = 0x84C1;

  private GL13() {
  }

  public static void glActiveTexture(int texture) {
  }

  public static void glClientActiveTexture(int texture) {
  }

  public static void glMultiTexCoord2f(int target, float s, float t) {
  }
}
