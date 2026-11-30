package org.lwjgl.opengl;

/** Minimal LWJGL ARB_multitexture stub for windowless Minecraft 1.2.5 client boot. */
public final class ARBMultitexture {
  public static final int GL_TEXTURE0_ARB = 0x84C0;
  public static final int GL_TEXTURE1_ARB = 0x84C1;

  private ARBMultitexture() {
  }

  public static void glActiveTextureARB(int texture) {
  }

  public static void glClientActiveTextureARB(int texture) {
  }

  public static void glMultiTexCoord2fARB(int target, float s, float t) {
  }
}
