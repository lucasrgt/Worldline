package org.lwjgl.opengl;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import worldline.render.bridge.WorldlineGlBridge;

/** Offscreen GL11 pass-through delegating directly to Mesa llvmpipe via WorldlineGlBridge. */
public final class GL11 {
  public static final int GL_NO_ERROR = 0;
  public static final int GL_DEPTH_BUFFER_BIT = 0x0100;
  public static final int GL_COLOR_BUFFER_BIT = 0x4000;
  public static final int GL_LEQUAL = 0x0203;
  public static final int GL_GREATER = 0x0204;
  public static final int GL_FRONT = 0x0404;
  public static final int GL_BACK = 0x0405;
  public static final int GL_ALPHA_TEST = 0x0BC0;
  public static final int GL_DEPTH_TEST = 0x0B71;
  public static final int GL_TEXTURE_2D = 0x0DE1;
  public static final int GL_BYTE = 0x1400;
  public static final int GL_UNSIGNED_BYTE = 0x1401;
  public static final int GL_FLOAT = 0x1406;
  public static final int GL_MODELVIEW = 0x1700;
  public static final int GL_PROJECTION = 0x1701;
  public static final int GL_RGBA = 0x1908;
  public static final int GL_SMOOTH = 0x1D01;
  public static final int GL_PACK_ALIGNMENT = 0x0D05;
  public static final int GL_VENDOR = 0x1F00;
  public static final int GL_RENDERER = 0x1F01;
  public static final int GL_VERSION = 0x1F02;
  public static final int GL_EXTENSIONS = 0x1F03;
  private static final int GL_FOG_CAP = 0x0B60;
  private static final boolean ABLATE_NO_FOG =
      "no-fog".equals(System.getProperty("worldline.ablation"));
  private static final boolean ABLATE_NO_VIGNETTE =
      "no-vignette".equals(System.getProperty("worldline.ablation"));
  private static final boolean ABLATE_FOG_COLOR =
      "fog-color".equals(System.getProperty("worldline.ablation"));
  private static final int GL_FOG_COLOR = 0x0B66;
  /** Calibrate noise only: {@code X,Y} pixels added to every projection. */
  private static final String JITTER = System.getProperty("worldline.noise.jitter");
  private static boolean vignetteBlendActive;
  private static int matrixMode = GL_MODELVIEW;

  private GL11() {
  }

  public static void glAlphaFunc(int func, float ref) {
    WorldlineGlBridge.glAlphaFunc(func, ref);
  }

  public static void glBindTexture(int target, int texture) {
    WorldlineGlBridge.glBindTexture(target, texture);
  }

  public static void glBlendFunc(int sfactor, int dfactor) {
    vignetteBlendActive = sfactor == 0 && dfactor == 0x0301;
    WorldlineGlBridge.glBlendFunc(sfactor, dfactor);
  }

  public static void glCallList(int list) {
    WorldlineGlBridge.glCallList(list);
  }

  public static void glCallLists(IntBuffer lists) {
    WorldlineGlBridge.glCallLists(lists.remaining(), lists, lists.position() << 2);
  }

  public static void glClear(int mask) {
    WorldlineGlBridge.glClear(mask);
  }

  public static void glClearColor(float r, float g, float b, float a) {
    WorldlineGlBridge.glClearColor(r, g, b, a);
  }

  public static void glClearDepth(double depth) {
    WorldlineGlBridge.glClearDepth(depth);
  }

  public static void glColor3f(float r, float g, float b) {
    WorldlineGlBridge.glColor3f(r, g, b);
  }

  public static void glColor4f(float r, float g, float b, float a) {
    WorldlineGlBridge.glColor4f(r, g, b, a);
  }

  public static void glColorMask(boolean r, boolean g, boolean b, boolean a) {
    WorldlineGlBridge.glColorMask(r, g, b, a);
  }

  public static void glColorMaterial(int face, int mode) {
    WorldlineGlBridge.glColorMaterial(face, mode);
  }

  public static void glColorPointer(int size, boolean unsigned, int stride, ByteBuffer pointer) {
    int type = unsigned ? GL_UNSIGNED_BYTE : GL_BYTE;
    WorldlineGlBridge.glColorPointerBuf(size, type, stride, pointer, pointer.position());
  }

  public static void glColorPointer(int size, int type, int stride, long offset) {
    WorldlineGlBridge.glColorPointerOff(size, type, stride, offset);
  }

  public static void glCullFace(int mode) {
    WorldlineGlBridge.glCullFace(mode);
  }

  public static void glDeleteLists(int list, int range) {
    WorldlineGlBridge.glDeleteLists(list, range);
  }

  public static void glDeleteTextures(IntBuffer textures) {
    WorldlineGlBridge.glDeleteTextures(textures.remaining(), textures, textures.position() << 2);
  }

  public static void glDepthFunc(int func) {
    WorldlineGlBridge.glDepthFunc(func);
  }

  public static void glDepthMask(boolean flag) {
    WorldlineGlBridge.glDepthMask(flag);
  }

  public static void glDisable(int cap) {
    WorldlineGlBridge.glDisable(cap);
  }

  public static void glDisableClientState(int cap) {
    WorldlineGlBridge.glDisableClientState(cap);
  }

  public static void glDrawArrays(int mode, int first, int count) {
    if (ABLATE_NO_VIGNETTE && vignetteBlendActive) {
      return;
    }
    WorldlineGlBridge.glDrawArrays(mode, first, count);
  }

  public static void glEnable(int cap) {
    if (ABLATE_NO_FOG && cap == GL_FOG_CAP) {
      return;
    }
    WorldlineGlBridge.glEnable(cap);
  }

  public static void glEnableClientState(int cap) {
    WorldlineGlBridge.glEnableClientState(cap);
  }

  public static void glEndList() {
    WorldlineGlBridge.glEndList();
  }

  public static void glFinish() {
    WorldlineGlBridge.glFinish();
  }

  public static void glFog(int pname, FloatBuffer params) {
    if (ABLATE_FOG_COLOR && pname == GL_FOG_COLOR) {
      int at = params.position();
      for (int i = 0; i < 3; i++) {
        params.put(at + i, params.get(at + i) * 0.85F);
      }
    }
    WorldlineGlBridge.glFog(pname, params, params.position() << 2);
  }

  public static void glFogf(int pname, float param) {
    WorldlineGlBridge.glFogf(pname, param);
  }

  public static void glFogi(int pname, int param) {
    WorldlineGlBridge.glFogi(pname, param);
  }

  public static int glGenLists(int range) {
    return WorldlineGlBridge.glGenLists(range);
  }

  public static void glGenTextures(IntBuffer textures) {
    WorldlineGlBridge.glGenTextures(textures.remaining(), textures, textures.position() << 2);
  }

  public static int glGetError() {
    return WorldlineGlBridge.glGetError();
  }

  public static void glGetFloat(int pname, FloatBuffer params) {
    WorldlineGlBridge.glGetFloat(pname, params, params.position() << 2);
  }

  public static String glGetString(int name) {
    return WorldlineGlBridge.glGetString(name);
  }

  public static void glLight(int light, int pname, FloatBuffer params) {
    WorldlineGlBridge.glLight(light, pname, params, params.position() << 2);
  }

  public static void glLightModel(int pname, FloatBuffer params) {
    WorldlineGlBridge.glLightModel(pname, params, params.position() << 2);
  }

  public static void glLineWidth(float width) {
    WorldlineGlBridge.glLineWidth(width);
  }

  public static void glLoadIdentity() {
    WorldlineGlBridge.glLoadIdentity();
    if (JITTER != null && matrixMode == GL_PROJECTION) {
      String[] xy = JITTER.split(",");
      WorldlineGlBridge.glTranslatef(Float.parseFloat(xy[0]) * 2.0F / 854.0F,
          Float.parseFloat(xy[1]) * 2.0F / 480.0F, 0.0F);
    }
  }

  public static void glMatrixMode(int mode) {
    matrixMode = mode;
    WorldlineGlBridge.glMatrixMode(mode);
  }

  public static void glMultMatrix(FloatBuffer matrix) {
    WorldlineGlBridge.glMultMatrix(matrix, matrix.position() << 2);
  }

  public static void glNewList(int list, int mode) {
    WorldlineGlBridge.glNewList(list, mode);
  }

  public static void glNormal3f(float nx, float ny, float nz) {
    WorldlineGlBridge.glNormal3f(nx, ny, nz);
  }

  public static void glNormalPointer(int stride, ByteBuffer pointer) {
    WorldlineGlBridge.glNormalPointerBuf(GL_BYTE, stride, pointer, pointer.position());
  }

  public static void glNormalPointer(int type, int stride, long offset) {
    WorldlineGlBridge.glNormalPointerOff(type, stride, offset);
  }

  public static void glOrtho(
      double left, double right, double bottom, double top, double zNear, double zFar) {
    WorldlineGlBridge.glOrtho(left, right, bottom, top, zNear, zFar);
  }

  public static void glPixelStorei(int pname, int param) {
    WorldlineGlBridge.glPixelStorei(pname, param);
  }

  public static void glPolygonOffset(float factor, float units) {
    WorldlineGlBridge.glPolygonOffset(factor, units);
  }

  public static void glPopMatrix() {
    WorldlineGlBridge.glPopMatrix();
  }

  public static void glPushMatrix() {
    WorldlineGlBridge.glPushMatrix();
  }

  public static void glReadBuffer(int mode) {
    WorldlineGlBridge.glReadBuffer(mode);
  }

  public static void glReadPixels(
      int x, int y, int width, int height, int format, int type, ByteBuffer pixels) {
    WorldlineGlBridge.glReadPixels(
        x, y, width, height, format, type, pixels, pixels.position());
  }

  public static void glRotatef(float angle, float x, float y, float z) {
    WorldlineGlBridge.glRotatef(angle, x, y, z);
  }

  public static void glScaled(double x, double y, double z) {
    WorldlineGlBridge.glScaled(x, y, z);
  }

  public static void glScalef(float x, float y, float z) {
    WorldlineGlBridge.glScalef(x, y, z);
  }

  public static void glShadeModel(int mode) {
    WorldlineGlBridge.glShadeModel(mode);
  }

  public static void glTexCoordPointer(int size, int stride, FloatBuffer pointer) {
    WorldlineGlBridge.glTexCoordPointerBuf(
        size, GL_FLOAT, stride, pointer, pointer.position() << 2);
  }

  public static void glTexCoordPointer(int size, int type, int stride, long offset) {
    WorldlineGlBridge.glTexCoordPointerOff(size, type, stride, offset);
  }

  public static void glTexImage2D(int target, int level, int internalFormat, int width,
      int height, int border, int format, int type, ByteBuffer pixels) {
    int off = pixels == null ? 0 : pixels.position();
    WorldlineGlBridge.glTexImage2D(
        target, level, internalFormat, width, height, border, format, type, pixels, off);
  }

  public static void glTexParameteri(int target, int pname, int param) {
    WorldlineGlBridge.glTexParameteri(target, pname, param);
  }

  public static void glTexSubImage2D(int target, int level, int xoffset, int yoffset,
      int width, int height, int format, int type, ByteBuffer pixels) {
    int off = pixels == null ? 0 : pixels.position();
    WorldlineGlBridge.glTexSubImage2D(
        target, level, xoffset, yoffset, width, height, format, type, pixels, off);
  }

  public static void glTranslatef(float x, float y, float z) {
    WorldlineGlBridge.glTranslatef(x, y, z);
  }

  public static void glVertexPointer(int size, int stride, FloatBuffer pointer) {
    WorldlineGlBridge.glVertexPointerBuf(
        size, GL_FLOAT, stride, pointer, pointer.position() << 2);
  }

  public static void glVertexPointer(int size, int type, int stride, long offset) {
    WorldlineGlBridge.glVertexPointerOff(size, type, stride, offset);
  }

  public static void glViewport(int x, int y, int width, int height) {
    WorldlineGlBridge.glViewport(x, y, width, height);
  }

  public static int glGenTextures() {
    return WorldlineGlBridge.glGenTexture();
  }

  public static void glDeleteTextures(int texture) {
    WorldlineGlBridge.glDeleteTexture(texture);
  }

  public static int glGetInteger(int pname) {
    return WorldlineGlBridge.glGetInteger(pname);
  }

  public static int glGetTexLevelParameteri(int target, int level, int pname) {
    return WorldlineGlBridge.glGetTexLevelParameteri(target, level, pname);
  }

  public static void glGetTexImage(
      int target, int level, int format, int type, ByteBuffer pixels) {
    WorldlineGlBridge.glGetTexImage(
        target, level, format, type, pixels, pixels == null ? 0 : pixels.position());
  }

  public static void glScissor(int x, int y, int width, int height) {
    WorldlineGlBridge.glScissor(x, y, width, height);
  }

  public static void glTexImage2D(int target, int level, int internalFormat, int width,
      int height, int border, int format, int type, IntBuffer pixels) {
    int off = pixels == null ? 0 : pixels.position() << 2;
    WorldlineGlBridge.glTexImage2D(
        target, level, internalFormat, width, height, border, format, type, pixels, off);
  }

  public static void glTexParameterf(int target, int pname, float param) {
    WorldlineGlBridge.glTexParameterf(target, pname, param);
  }

  public static void glTranslated(double x, double y, double z) {
    WorldlineGlBridge.glTranslated(x, y, z);
  }
}
