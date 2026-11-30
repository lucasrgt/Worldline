package org.lwjgl.opengl;

/** Minimal LWJGL PixelFormat stub for windowless Minecraft 1.2.5 client boot. */
public final class PixelFormat {
  private final int depthBits;

  public PixelFormat() {
    this(0);
  }

  private PixelFormat(int depthBits) {
    this.depthBits = depthBits;
  }

  public PixelFormat withDepthBits(int bits) {
    return new PixelFormat(bits);
  }

  public int getDepthBits() {
    return depthBits;
  }
}
