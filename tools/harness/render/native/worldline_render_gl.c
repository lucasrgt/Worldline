#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GL/gl.h>

typedef struct {
  EGLDisplay display;
  EGLSurface surface;
  EGLContext context;
} OffscreenContext;

static const unsigned char *buf_ptr(JNIEnv *env, jobject buf, jint byte_offset) {
  if (!buf) {
    return NULL;
  }
  const unsigned char *base = (const unsigned char *)(*env)->GetDirectBufferAddress(env, buf);
  return base ? base + byte_offset : NULL;
}

static unsigned char *buf_ptr_mut(JNIEnv *env, jobject buf, jint byte_offset) {
  if (!buf) {
    return NULL;
  }
  unsigned char *base = (unsigned char *)(*env)->GetDirectBufferAddress(env, buf);
  return base ? base + byte_offset : NULL;
}

JNIEXPORT jlong JNICALL Java_worldline_render_bridge_WorldlineGlBridge_nCreateContext(
    JNIEnv *env, jclass cls, jint width, jint height) {
  (void)env;
  (void)cls;
  PFNEGLGETPLATFORMDISPLAYEXTPROC get_platform_display =
      (PFNEGLGETPLATFORMDISPLAYEXTPROC)eglGetProcAddress("eglGetPlatformDisplayEXT");
  if (!get_platform_display) {
    return 0;
  }
  EGLDisplay dpy =
      get_platform_display(EGL_PLATFORM_SURFACELESS_MESA, EGL_DEFAULT_DISPLAY, NULL);
  if (dpy == EGL_NO_DISPLAY) {
    return 0;
  }
  EGLint major = 0, minor = 0;
  if (!eglInitialize(dpy, &major, &minor)) {
    return 0;
  }
  if (!eglBindAPI(EGL_OPENGL_API)) {
    eglTerminate(dpy);
    return 0;
  }
  EGLint cfg_attribs[] = {
      EGL_SURFACE_TYPE, EGL_PBUFFER_BIT,
      EGL_RENDERABLE_TYPE, EGL_OPENGL_BIT,
      EGL_RED_SIZE, 8,
      EGL_GREEN_SIZE, 8,
      EGL_BLUE_SIZE, 8,
      EGL_ALPHA_SIZE, 8,
      EGL_DEPTH_SIZE, 24,
      EGL_NONE
  };
  EGLConfig cfg = NULL;
  EGLint num = 0;
  if (!eglChooseConfig(dpy, cfg_attribs, &cfg, 1, &num) || num < 1) {
    eglTerminate(dpy);
    return 0;
  }
  EGLint pb_attribs[] = {EGL_WIDTH, width, EGL_HEIGHT, height, EGL_NONE};
  EGLSurface surf = eglCreatePbufferSurface(dpy, cfg, pb_attribs);
  if (surf == EGL_NO_SURFACE) {
    eglTerminate(dpy);
    return 0;
  }
  EGLint ctx_attribs[] = {
      EGL_CONTEXT_OPENGL_PROFILE_MASK, EGL_CONTEXT_OPENGL_COMPATIBILITY_PROFILE_BIT,
      EGL_NONE
  };
  EGLContext ctx = eglCreateContext(dpy, cfg, EGL_NO_CONTEXT, ctx_attribs);
  if (ctx == EGL_NO_CONTEXT) {
    eglDestroySurface(dpy, surf);
    eglTerminate(dpy);
    return 0;
  }
  if (!eglMakeCurrent(dpy, surf, surf, ctx)) {
    eglDestroyContext(dpy, ctx);
    eglDestroySurface(dpy, surf);
    eglTerminate(dpy);
    return 0;
  }
  OffscreenContext *state = (OffscreenContext *)malloc(sizeof(OffscreenContext));
  if (!state) {
    eglMakeCurrent(dpy, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    eglDestroyContext(dpy, ctx);
    eglDestroySurface(dpy, surf);
    eglTerminate(dpy);
    return 0;
  }
  state->display = dpy;
  state->surface = surf;
  state->context = ctx;
  return (jlong)(intptr_t)state;
}

JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_nDestroyContext(
    JNIEnv *env, jclass cls, jlong handle) {
  (void)env;
  (void)cls;
  OffscreenContext *state = (OffscreenContext *)(intptr_t)handle;
  if (!state) {
    return;
  }
  eglMakeCurrent(state->display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
  eglDestroyContext(state->display, state->context);
  eglDestroySurface(state->display, state->surface);
  eglTerminate(state->display);
  free(state);
}

JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glAlphaFunc(
    JNIEnv *e, jclass c, jint f, jfloat r) { (void)e; (void)c; glAlphaFunc(f, r); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glBindTexture(
    JNIEnv *e, jclass c, jint t, jint id) { (void)e; (void)c; glBindTexture(t, id); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glBlendFunc(
    JNIEnv *e, jclass c, jint s, jint d) { (void)e; (void)c; glBlendFunc(s, d); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glCallList(
    JNIEnv *e, jclass c, jint l) { (void)e; (void)c; glCallList(l); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glCallLists(
    JNIEnv *e, jclass c, jint n, jobject b, jint off) {
  (void)c; glCallLists(n, GL_UNSIGNED_INT, buf_ptr(e, b, off));
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glClear(
    JNIEnv *e, jclass c, jint m) { (void)e; (void)c; glClear(m); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glClearColor(
    JNIEnv *e, jclass c, jfloat r, jfloat g, jfloat b, jfloat a) {
  (void)e; (void)c; glClearColor(r, g, b, a);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glClearDepth(
    JNIEnv *e, jclass c, jdouble d) { (void)e; (void)c; glClearDepth(d); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glColor3f(
    JNIEnv *e, jclass c, jfloat r, jfloat g, jfloat b) {
  (void)e; (void)c; glColor3f(r, g, b);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glColor4f(
    JNIEnv *e, jclass c, jfloat r, jfloat g, jfloat b, jfloat a) {
  (void)e; (void)c; glColor4f(r, g, b, a);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glColorMask(
    JNIEnv *e, jclass c, jboolean r, jboolean g, jboolean b, jboolean a) {
  (void)e; (void)c; glColorMask(r, g, b, a);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glColorMaterial(
    JNIEnv *e, jclass c, jint f, jint m) { (void)e; (void)c; glColorMaterial(f, m); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glColorPointerBuf(
    JNIEnv *e, jclass c, jint s, jint t, jint st, jobject b, jint off) {
  (void)c; glColorPointer(s, t, st, buf_ptr(e, b, off));
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glColorPointerOff(
    JNIEnv *e, jclass c, jint s, jint t, jint st, jlong off) {
  (void)e; (void)c; glColorPointer(s, t, st, (const void *)(uintptr_t)off);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glCullFace(
    JNIEnv *e, jclass c, jint m) { (void)e; (void)c; glCullFace(m); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glDeleteLists(
    JNIEnv *e, jclass c, jint l, jint r) { (void)e; (void)c; glDeleteLists(l, r); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glDeleteTextures(
    JNIEnv *e, jclass c, jint n, jobject b, jint off) {
  (void)c; glDeleteTextures(n, (const GLuint *)buf_ptr(e, b, off));
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glDepthFunc(
    JNIEnv *e, jclass c, jint f) { (void)e; (void)c; glDepthFunc(f); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glDepthMask(
    JNIEnv *e, jclass c, jboolean f) { (void)e; (void)c; glDepthMask(f); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glDisable(
    JNIEnv *e, jclass c, jint cap) { (void)e; (void)c; glDisable(cap); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glDisableClientState(
    JNIEnv *e, jclass c, jint cap) { (void)e; (void)c; glDisableClientState(cap); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glDrawArrays(
    JNIEnv *e, jclass c, jint m, jint f, jint n) { (void)e; (void)c; glDrawArrays(m, f, n); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glEnable(
    JNIEnv *e, jclass c, jint cap) { (void)e; (void)c; glEnable(cap); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glEnableClientState(
    JNIEnv *e, jclass c, jint cap) { (void)e; (void)c; glEnableClientState(cap); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glEndList(
    JNIEnv *e, jclass c) { (void)e; (void)c; glEndList(); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glFinish(
    JNIEnv *e, jclass c) { (void)e; (void)c; glFinish(); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glFog(
    JNIEnv *e, jclass c, jint p, jobject b, jint off) {
  (void)c; glFogfv(p, (const GLfloat *)buf_ptr(e, b, off));
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glFogf(
    JNIEnv *e, jclass c, jint p, jfloat v) { (void)e; (void)c; glFogf(p, v); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glFogi(
    JNIEnv *e, jclass c, jint p, jint v) { (void)e; (void)c; glFogi(p, v); }
JNIEXPORT jint JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glGenLists(
    JNIEnv *e, jclass c, jint r) { (void)e; (void)c; return (jint)glGenLists(r); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glGenTextures(
    JNIEnv *e, jclass c, jint n, jobject b, jint off) {
  (void)c; glGenTextures(n, (GLuint *)buf_ptr_mut(e, b, off));
}
JNIEXPORT jint JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glGetError(
    JNIEnv *e, jclass c) { (void)e; (void)c; return (jint)glGetError(); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glGetFloat(
    JNIEnv *e, jclass c, jint p, jobject b, jint off) {
  (void)c; glGetFloatv(p, (GLfloat *)buf_ptr_mut(e, b, off));
}
JNIEXPORT jstring JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glGetString(
    JNIEnv *e, jclass c, jint name) {
  (void)c;
  const char *str = (const char *)glGetString(name);
  return str ? (*e)->NewStringUTF(e, str) : NULL;
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glLight(
    JNIEnv *e, jclass c, jint l, jint p, jobject b, jint off) {
  (void)c; glLightfv(l, p, (const GLfloat *)buf_ptr(e, b, off));
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glLightModel(
    JNIEnv *e, jclass c, jint p, jobject b, jint off) {
  (void)c; glLightModelfv(p, (const GLfloat *)buf_ptr(e, b, off));
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glLineWidth(
    JNIEnv *e, jclass c, jfloat w) { (void)e; (void)c; glLineWidth(w); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glLoadIdentity(
    JNIEnv *e, jclass c) { (void)e; (void)c; glLoadIdentity(); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glMatrixMode(
    JNIEnv *e, jclass c, jint m) { (void)e; (void)c; glMatrixMode(m); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glMultMatrix(
    JNIEnv *e, jclass c, jobject b, jint off) {
  (void)c; glMultMatrixf((const GLfloat *)buf_ptr(e, b, off));
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glNewList(
    JNIEnv *e, jclass c, jint l, jint m) { (void)e; (void)c; glNewList(l, m); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glNormal3f(
    JNIEnv *e, jclass c, jfloat x, jfloat y, jfloat z) {
  (void)e; (void)c; glNormal3f(x, y, z);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glNormalPointerBuf(
    JNIEnv *e, jclass c, jint t, jint st, jobject b, jint off) {
  (void)c; glNormalPointer(t, st, buf_ptr(e, b, off));
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glNormalPointerOff(
    JNIEnv *e, jclass c, jint t, jint st, jlong off) {
  (void)e; (void)c; glNormalPointer(t, st, (const void *)(uintptr_t)off);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glOrtho(
    JNIEnv *e, jclass c, jdouble l, jdouble r, jdouble b, jdouble t, jdouble n, jdouble f) {
  (void)e; (void)c; glOrtho(l, r, b, t, n, f);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glPixelStorei(
    JNIEnv *e, jclass c, jint p, jint v) { (void)e; (void)c; glPixelStorei(p, v); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glPolygonOffset(
    JNIEnv *e, jclass c, jfloat f, jfloat u) { (void)e; (void)c; glPolygonOffset(f, u); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glPopMatrix(
    JNIEnv *e, jclass c) { (void)e; (void)c; glPopMatrix(); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glPushMatrix(
    JNIEnv *e, jclass c) { (void)e; (void)c; glPushMatrix(); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glReadBuffer(
    JNIEnv *e, jclass c, jint m) { (void)e; (void)c; glReadBuffer(m); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glReadPixels(
    JNIEnv *e, jclass c, jint x, jint y, jint w, jint h, jint fmt, jint t, jobject b, jint off) {
  (void)c; glReadPixels(x, y, w, h, fmt, t, buf_ptr_mut(e, b, off));
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glRotatef(
    JNIEnv *e, jclass c, jfloat a, jfloat x, jfloat y, jfloat z) {
  (void)e; (void)c; glRotatef(a, x, y, z);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glScaled(
    JNIEnv *e, jclass c, jdouble x, jdouble y, jdouble z) {
  (void)e; (void)c; glScaled(x, y, z);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glScalef(
    JNIEnv *e, jclass c, jfloat x, jfloat y, jfloat z) {
  (void)e; (void)c; glScalef(x, y, z);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glShadeModel(
    JNIEnv *e, jclass c, jint m) { (void)e; (void)c; glShadeModel(m); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glTexCoordPointerBuf(
    JNIEnv *e, jclass c, jint s, jint t, jint st, jobject b, jint off) {
  (void)c; glTexCoordPointer(s, t, st, buf_ptr(e, b, off));
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glTexCoordPointerOff(
    JNIEnv *e, jclass c, jint s, jint t, jint st, jlong off) {
  (void)e; (void)c; glTexCoordPointer(s, t, st, (const void *)(uintptr_t)off);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glTexImage2D(
    JNIEnv *e, jclass c, jint tgt, jint lvl, jint ifmt, jint w, jint h, jint brd,
    jint fmt, jint t, jobject b, jint off) {
  (void)c; glTexImage2D(tgt, lvl, ifmt, w, h, brd, fmt, t, buf_ptr(e, b, off));
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glTexParameteri(
    JNIEnv *e, jclass c, jint t, jint p, jint v) { (void)e; (void)c; glTexParameteri(t, p, v); }
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glTexSubImage2D(
    JNIEnv *e, jclass c, jint tgt, jint lvl, jint xo, jint yo, jint w, jint h,
    jint fmt, jint t, jobject b, jint off) {
  (void)c; glTexSubImage2D(tgt, lvl, xo, yo, w, h, fmt, t, buf_ptr(e, b, off));
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glTranslatef(
    JNIEnv *e, jclass c, jfloat x, jfloat y, jfloat z) {
  (void)e; (void)c; glTranslatef(x, y, z);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glVertexPointerBuf(
    JNIEnv *e, jclass c, jint s, jint t, jint st, jobject b, jint off) {
  (void)c; glVertexPointer(s, t, st, buf_ptr(e, b, off));
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glVertexPointerOff(
    JNIEnv *e, jclass c, jint s, jint t, jint st, jlong off) {
  (void)e; (void)c; glVertexPointer(s, t, st, (const void *)(uintptr_t)off);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glViewport(
    JNIEnv *e, jclass c, jint x, jint y, jint w, jint h) {
  (void)e; (void)c; glViewport(x, y, w, h);
}
JNIEXPORT jlong JNICALL Java_worldline_render_bridge_WorldlineGlBridge_bufferAddress(
    JNIEnv *e, jclass c, jobject b, jint off) {
  (void)c; return (jlong)(uintptr_t)buf_ptr(e, b, off);
}
JNIEXPORT jint JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glGenTexture(
    JNIEnv *e, jclass c) {
  (void)e; (void)c; GLuint id = 0; glGenTextures(1, &id); return (jint)id;
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glDeleteTexture(
    JNIEnv *e, jclass c, jint id) {
  (void)e; (void)c; GLuint tex = (GLuint)id; glDeleteTextures(1, &tex);
}
JNIEXPORT jint JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glGetInteger(
    JNIEnv *e, jclass c, jint p) {
  (void)e; (void)c; GLint v = 0; glGetIntegerv(p, &v); return (jint)v;
}
JNIEXPORT jint JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glGetTexLevelParameteri(
    JNIEnv *e, jclass c, jint tgt, jint lvl, jint p) {
  (void)e; (void)c; GLint v = 0; glGetTexLevelParameteriv(tgt, lvl, p, &v); return (jint)v;
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glGetTexImage(
    JNIEnv *e, jclass c, jint tgt, jint lvl, jint fmt, jint t, jobject b, jint off) {
  (void)c; glGetTexImage(tgt, lvl, fmt, t, buf_ptr_mut(e, b, off));
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glScissor(
    JNIEnv *e, jclass c, jint x, jint y, jint w, jint h) {
  (void)e; (void)c; glScissor(x, y, w, h);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glTexParameterf(
    JNIEnv *e, jclass c, jint t, jint p, jfloat v) {
  (void)e; (void)c; glTexParameterf(t, p, v);
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glTranslated(
    JNIEnv *e, jclass c, jdouble x, jdouble y, jdouble z) {
  (void)e; (void)c; glTranslated(x, y, z);
}

typedef void (*PFN_GEN_QUERIES)(GLsizei, GLuint *);
typedef void (*PFN_BEGIN_QUERY)(GLenum, GLuint);
typedef void (*PFN_END_QUERY)(GLenum);
typedef void (*PFN_GET_QUERY_UIV)(GLuint, GLenum, GLuint *);

JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glGenQueries(
    JNIEnv *e, jclass c, jint n, jobject b, jint off) {
  (void)c;
  PFN_GEN_QUERIES fn = (PFN_GEN_QUERIES)eglGetProcAddress("glGenQueries");
  if (fn) {
    fn((GLsizei)n, (GLuint *)buf_ptr_mut(e, b, off));
  }
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glBeginQuery(
    JNIEnv *e, jclass c, jint target, jint id) {
  (void)e; (void)c;
  PFN_BEGIN_QUERY fn = (PFN_BEGIN_QUERY)eglGetProcAddress("glBeginQuery");
  if (fn) {
    fn((GLenum)target, (GLuint)id);
  }
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glEndQuery(
    JNIEnv *e, jclass c, jint target) {
  (void)e; (void)c;
  PFN_END_QUERY fn = (PFN_END_QUERY)eglGetProcAddress("glEndQuery");
  if (fn) {
    fn((GLenum)target);
  }
}
JNIEXPORT void JNICALL Java_worldline_render_bridge_WorldlineGlBridge_glGetQueryObjectuiv(
    JNIEnv *e, jclass c, jint id, jint pname, jobject b, jint off) {
  (void)c;
  PFN_GET_QUERY_UIV fn = (PFN_GET_QUERY_UIV)eglGetProcAddress("glGetQueryObjectuiv");
  if (fn) {
    fn((GLuint)id, (GLenum)pname, (GLuint *)buf_ptr_mut(e, b, off));
  }
}
