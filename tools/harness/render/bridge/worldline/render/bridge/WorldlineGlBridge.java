package worldline.render.bridge;

import java.nio.Buffer;

/**
 * Parent-classloader JNI bridge to Mesa EGL surfaceless + desktop OpenGL. Loaded once per JVM
 * process so per-scene isolated game classloaders can share the native library cleanly.
 */
public final class WorldlineGlBridge {
  private static boolean loaded;

  private WorldlineGlBridge() {
  }

  public static synchronized void loadLibrary(String libraryPath) {
    if (!loaded) {
      System.load(libraryPath);
      loaded = true;
    }
  }

  public static long createContext(int width, int height) {
    long handle = nCreateContext(width, height);
    if (handle == 0L) {
      throw new IllegalStateException("failed to create Mesa EGL surfaceless OpenGL context");
    }
    return handle;
  }

  public static void destroyContext(long handle) {
    if (handle != 0L) {
      nDestroyContext(handle);
    }
  }

  private static native long nCreateContext(int width, int height);
  private static native void nDestroyContext(long handle);

  public static native void glAlphaFunc(int func, float ref);
  public static native void glBindTexture(int target, int texture);
  public static native void glBlendFunc(int sfactor, int dfactor);
  public static native void glCallList(int list);
  public static native void glCallLists(int count, Buffer lists, int byteOffset);
  public static native void glClear(int mask);
  public static native void glClearColor(float r, float g, float b, float a);
  public static native void glClearDepth(double depth);
  public static native void glColor3f(float r, float g, float b);
  public static native void glColor4f(float r, float g, float b, float a);
  public static native void glColorMask(boolean r, boolean g, boolean b, boolean a);
  public static native void glColorMaterial(int face, int mode);
  public static native void glColorPointerBuf(
      int size, int type, int stride, Buffer ptr, int byteOffset);
  public static native void glColorPointerOff(int size, int type, int stride, long offset);
  public static native void glCullFace(int mode);
  public static native void glDeleteLists(int list, int range);
  public static native void glDeleteTextures(int count, Buffer textures, int byteOffset);
  public static native void glDepthFunc(int func);
  public static native void glDepthMask(boolean flag);
  public static native void glDisable(int cap);
  public static native void glDisableClientState(int cap);
  public static native void glDrawArrays(int mode, int first, int count);
  public static native void glEnable(int cap);
  public static native void glEnableClientState(int cap);
  public static native void glEndList();
  public static native void glFinish();
  public static native void glFog(int pname, Buffer params, int byteOffset);
  public static native void glFogf(int pname, float param);
  public static native void glFogi(int pname, int param);
  public static native int glGenLists(int range);
  public static native void glGenTextures(int count, Buffer textures, int byteOffset);
  public static native int glGetError();
  public static native void glGetFloat(int pname, Buffer params, int byteOffset);
  public static native String glGetString(int name);
  public static native void glLight(int light, int pname, Buffer params, int byteOffset);
  public static native void glLightModel(int pname, Buffer params, int byteOffset);
  public static native void glLineWidth(float width);
  public static native void glLoadIdentity();
  public static native void glMatrixMode(int mode);
  public static native void glMultMatrix(Buffer matrix, int byteOffset);
  public static native void glNewList(int list, int mode);
  public static native void glNormal3f(float nx, float ny, float nz);
  public static native void glNormalPointerBuf(int type, int stride, Buffer ptr, int byteOffset);
  public static native void glNormalPointerOff(int type, int stride, long offset);
  public static native void glOrtho(
      double left, double right, double bottom, double top, double zNear, double zFar);
  public static native void glPixelStorei(int pname, int param);
  public static native void glPolygonOffset(float factor, float units);
  public static native void glPopMatrix();
  public static native void glPushMatrix();
  public static native void glReadBuffer(int mode);
  public static native void glReadPixels(
      int x, int y, int width, int height, int format, int type, Buffer pixels, int byteOffset);
  public static native void glRotatef(float angle, float x, float y, float z);
  public static native void glScaled(double x, double y, double z);
  public static native void glScalef(float x, float y, float z);
  public static native void glShadeModel(int mode);
  public static native void glTexCoordPointerBuf(
      int size, int type, int stride, Buffer ptr, int byteOffset);
  public static native void glTexCoordPointerOff(int size, int type, int stride, long offset);
  public static native void glTexImage2D(int target, int level, int internalFormat, int width,
      int height, int border, int format, int type, Buffer pixels, int byteOffset);
  public static native void glTexParameteri(int target, int pname, int param);
  public static native void glTexSubImage2D(int target, int level, int xoffset, int yoffset,
      int width, int height, int format, int type, Buffer pixels, int byteOffset);
  public static native void glTranslatef(float x, float y, float z);
  public static native void glVertexPointerBuf(
      int size, int type, int stride, Buffer ptr, int byteOffset);
  public static native void glVertexPointerOff(int size, int type, int stride, long offset);
  public static native void glViewport(int x, int y, int width, int height);
  public static native long bufferAddress(Buffer buf, int byteOffset);
  public static native int glGenTexture();
  public static native void glDeleteTexture(int id);
  public static native int glGetInteger(int pname);
  public static native int glGetTexLevelParameteri(int target, int level, int pname);
  public static native void glGetTexImage(
      int target, int level, int format, int type, Buffer pixels, int byteOffset);
  public static native void glScissor(int x, int y, int width, int height);
  public static native void glTexParameterf(int target, int pname, float param);
  public static native void glTranslated(double x, double y, double z);
  public static native void glGenQueries(int count, Buffer ids, int byteOffset);
  public static native void glBeginQuery(int target, int id);
  public static native void glEndQuery(int target);
  public static native void glGetQueryObjectuiv(int id, int pname, Buffer params, int byteOffset);
}
