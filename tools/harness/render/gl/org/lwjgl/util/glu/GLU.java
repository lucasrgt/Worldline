package org.lwjgl.util.glu;

import java.nio.FloatBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/** Offscreen GLU implementation matching LWJGL 2.9.4 Project.gluPerspective bit-for-bit. */
public final class GLU {
  private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);

  private GLU() {
  }

  public static void gluPerspective(float fovy, float aspect, float zNear, float zFar) {
    float radians = fovy / 2.0F * 3.1415927F / 180.0F;
    float deltaZ = zFar - zNear;
    float sine = (float) Math.sin(radians);
    if (deltaZ == 0.0F || sine == 0.0F || aspect == 0.0F) {
      return;
    }
    float cotangent = (float) Math.cos(radians) / sine;
    MATRIX.clear();
    for (int i = 0; i < 16; i++) {
      MATRIX.put(i, (i % 5 == 0) ? 1.0F : 0.0F);
    }
    MATRIX.put(0, cotangent / aspect);
    MATRIX.put(5, cotangent);
    MATRIX.put(10, -(zFar + zNear) / deltaZ);
    MATRIX.put(11, -1.0F);
    MATRIX.put(14, -2.0F * zNear * zFar / deltaZ);
    MATRIX.put(15, 0.0F);
    MATRIX.position(0).limit(16);
    GL11.glMultMatrix(MATRIX);
  }

  public static String gluErrorString(int errorCode) {
    switch (errorCode) {
      case 0: return "No error";
      case 0x0500: return "Invalid enum";
      case 0x0501: return "Invalid value";
      case 0x0502: return "Invalid operation";
      case 0x0503: return "Stack overflow";
      case 0x0504: return "Stack underflow";
      case 0x0505: return "Out of memory";
      default: return "GL error 0x" + Integer.toHexString(errorCode);
    }
  }
}
