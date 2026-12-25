package org.lwjgl.opengl;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/**
 * OpenGL stand-in for the client lockstep driver. Drawing, state and texture calls are no-ops.
 * The fixed-function matrix stacks are real (single-precision, column-major, OpenGL 1.1 rules),
 * because RenderGlobal's frustum culling reads them back through glGetFloat and so decides which
 * chunks the renderer loads first.
 */
public final class GL11 {
    public static final int GL_TEXTURE_2D = 3553;
    public static final int GL_FRONT = 1028;
    public static final int GL_RGBA = 6408;
    public static final int GL_UNSIGNED_BYTE = 5121;
    public static final int GL_NO_ERROR = 0, GL_INVALID_OPERATION = 1282;
    public static final int GL_VENDOR = 7936;
    public static final int GL_RENDERER = 7937;
    public static final int GL_VERSION = 7938;
    public static final int GL_DEPTH_TEST = 2929;
    public static final int GL_BLEND = 3042;
    public static final int GL_CULL_FACE = 2884;
    public static final int GL_DITHER = 3024;
    public static final int GL_PROJECTION = 5889;
    public static final int GL_MODELVIEW = 5888;
    public static final int GL_COLOR_BUFFER_BIT = 16384;
    public static final int GL_DEPTH_BUFFER_BIT = 256;
    public static final int GL_TEXTURE_MIN_FILTER = 10241;
    public static final int GL_TEXTURE_MAG_FILTER = 10240;
    public static final int GL_TEXTURE_WRAP_S = 10242;
    public static final int GL_TEXTURE_WRAP_T = 10243;
    public static final int GL_NEAREST = 9728;
    public static final int GL_CLAMP = 10496;
    public static final int GL_RGBA8 = 32856;
    public static final int GL_COMPILE = 4864;
    public static final int GL_MAX_TEXTURE_SIZE = 3379;
    private static int nextTextureId = 1;
    private static int boundTexture2D = 0;
    public static final int GL_TEXTURE_BINDING_2D = 32873;
    public static final int GL_COLOR_LOGIC_OP = 3058;
    public static final int GL_OR_REVERSE = 5387;

    private GL11() {}

    private static final java.util.List<java.util.ArrayDeque<float[]>> STACKS = stacks();
    private static int mode = 0; // 0 modelview, 1 projection, 2 texture

    private static java.util.List<java.util.ArrayDeque<float[]>> stacks() {
        java.util.List<java.util.ArrayDeque<float[]>> stacks = new java.util.ArrayList<>();
        for (int index = 0; index < 3; index++) {
            java.util.ArrayDeque<float[]> stack = new java.util.ArrayDeque<>();
            stack.push(identity());
            stacks.add(stack);
        }
        return stacks;
    }

    private static float[] identity() {
        float[] m = new float[16];
        m[0] = m[5] = m[10] = m[15] = 1F;
        return m;
    }

    /** current = current * m (column-major, like glMultMatrixf). */
    public static void glMultMatrixf(float[] m) {
        float[] c = STACKS.get(mode).peek(), r = new float[16];
        for (int col = 0; col < 4; col++)
            for (int row = 0; row < 4; row++) {
                float sum = 0F;
                for (int k = 0; k < 4; k++)
                    sum += c[k * 4 + row] * m[col * 4 + k];
                r[col * 4 + row] = sum;
            }
        System.arraycopy(r, 0, c, 0, 16);
    }

    public static void glMatrixMode(int value) {
        mode = value == GL_PROJECTION ? 1 : value == 5890 ? 2 : 0;
    }

    public static void glLoadIdentity() { System.arraycopy(identity(), 0, STACKS.get(mode).peek(), 0, 16); }
    public static void glPushMatrix() { STACKS.get(mode).push(STACKS.get(mode).peek().clone()); }
    public static void glPopMatrix() { if (STACKS.get(mode).size() > 1) STACKS.get(mode).pop(); }

    public static void glTranslatef(float x, float y, float z) {
        float[] m = identity();
        m[12] = x;
        m[13] = y;
        m[14] = z;
        glMultMatrixf(m);
    }

    public static void glTranslated(double x, double y, double z) { glTranslatef((float) x, (float) y, (float) z); }

    public static void glScalef(float x, float y, float z) {
        float[] m = identity();
        m[0] = x;
        m[5] = y;
        m[10] = z;
        glMultMatrixf(m);
    }

    public static void glScaled(double x, double y, double z) { glScalef((float) x, (float) y, (float) z); }

    /** Rotation about (x, y, z) by angle degrees, as specified for glRotate. */
    public static void glRotatef(float angle, float x, float y, float z) {
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        if (length == 0F)
            return;
        x /= length;
        y /= length;
        z /= length;
        float s = (float) Math.sin(angle * Math.PI / 180.0), c = (float) Math.cos(angle * Math.PI / 180.0),
                t = 1F - c;
        float[] m = identity();
        m[0] = x * x * t + c;
        m[1] = y * x * t + z * s;
        m[2] = x * z * t - y * s;
        m[4] = x * y * t - z * s;
        m[5] = y * y * t + c;
        m[6] = y * z * t + x * s;
        m[8] = x * z * t + y * s;
        m[9] = y * z * t - x * s;
        m[10] = z * z * t + c;
        glMultMatrixf(m);
    }

    public static void glOrtho(double left, double right, double bottom, double top, double near, double far) {
        float[] m = identity();
        m[0] = (float) (2.0 / (right - left));
        m[5] = (float) (2.0 / (top - bottom));
        m[10] = (float) (-2.0 / (far - near));
        m[12] = (float) (-(right + left) / (right - left));
        m[13] = (float) (-(top + bottom) / (top - bottom));
        m[14] = (float) (-(far + near) / (far - near));
        glMultMatrixf(m);
    }

    public static void glGetFloat(int name, java.nio.FloatBuffer out) {
        float[] m = STACKS.get(name == 2983 ? 1 : name == 2984 ? 2 : 0).peek();
        int position = out.position();
        out.put(m);
        out.position(position);
    }

    public static void glBindTexture(int target, int texture) {
        if (target == GL_TEXTURE_2D) {
            boundTexture2D = texture;
        }
    }
    public static void glFinish() {}
    public static void glReadBuffer(int mode) {}
    public static void glReadPixels(int x, int y, int width, int height,
            int format, int type, ByteBuffer pixels) {}
    /** The answer of glGetError; a script part sets it. */
    public static int worldlineError = GL_NO_ERROR;
    public static int glGetError() { return worldlineError; }
    /** The driver's name a part gives, or null. */
    public static String worldlineVendor;
    public static String glGetString(int name) { return worldlineVendor == null ? "headless" : worldlineVendor; }
    public static void glViewport(int x, int y, int width, int height) {}
    public static void glEnable(int capability) {}
    public static void glDisable(int capability) {}
    public static void glClearColor(float red, float green, float blue, float alpha) {}
    public static void glClear(int mask) {}
    public static void glColor4f(float red, float green, float blue, float alpha) {}
    public static void glDepthMask(boolean enabled) {}
    public static void glTexParameteri(int target, int name, int value) {}
    public static void glTexParameterf(int target, int name, float value) {}
    public static int glGetInteger(int pname) {
        if (pname == GL_MAX_TEXTURE_SIZE) return 4096;
        return pname == GL_TEXTURE_BINDING_2D ? boundTexture2D : 0;
    }
    public static int glGetTexLevelParameteri(int target, int level, int pname) { return 0; }
    public static void glGetTexImage(int target, int level, int format, int type, ByteBuffer pixels) {}
    public static void glTexImage2D(int target, int level, int internalFormat,
            int width, int height, int border, int format, int type, ByteBuffer pixels) {}
    public static void glTexImage2D(int target, int level, int internalFormat,
            int width, int height, int border, int format, int type, IntBuffer pixels) {}

    public static int glGenTextures() { return nextTextureId++; }

    public static void glGenTextures(IntBuffer textures) {
        while (textures.hasRemaining()) textures.put(nextTextureId++);
        textures.flip();
    }

    public static void glDeleteTextures(int texture) {}
    public static void glDeleteTextures(IntBuffer textures) {}
    public static void glTexSubImage2D(int target, int level, int x, int y, int width, int height,
            int format, int type, ByteBuffer pixels) {}
    public static int glGenLists(int range) { return 0; }
    public static void glNewList(int list, int mode) {}
    public static void glEndList() {}
    public static void glDeleteLists(int list, int range) {}
    public static void glCallList(int list) {}
    public static void glCallLists(IntBuffer lists) {}
    public static void glColor3f(float red, float green, float blue) {}
    public static void glTexCoordPointer(int size, int stride, java.nio.FloatBuffer pointer) {}
    public static void glVertexPointer(int size, int stride, java.nio.FloatBuffer pointer) {}
    public static void glColorPointer(int size, boolean unsigned, int stride, ByteBuffer pointer) {}
    public static void glNormalPointer(int stride, ByteBuffer pointer) {}
    public static void glEnableClientState(int capability) {}
    public static void glDisableClientState(int capability) {}
    public static void glDrawArrays(int mode, int first, int count) {}
    public static void glAlphaFunc(int function, float reference) {}
    public static void glBlendFunc(int source, int destination) {}
    public static void glColorMask(boolean red, boolean green, boolean blue, boolean alpha) {}
    public static void glCopyTexSubImage2D(int target, int level, int xOffset, int yOffset, int x, int y,
            int width, int height) {}
    public static void glColorMaterial(int face, int mode) {}
    public static void glFog(int name, java.nio.FloatBuffer value) {}
    public static void glFogf(int name, float value) {}
    public static void glFogi(int name, int value) {}
    public static void glNormal3f(float x, float y, float z) {}
    public static void glShadeModel(int mode) {}
    public static void glLineWidth(float width) {}
    public static void glPolygonOffset(float factor, float units) {}
    public static void glLight(int light, int name, java.nio.FloatBuffer value) {}
    public static void glLightModel(int name, java.nio.FloatBuffer value) {}
    public static void glCullFace(int mode) {}
    public static void glDepthFunc(int function) {}
    public static void glClearDepth(double depth) {}
    public static void glPixelStorei(int name, int value) {}
    public static void glBegin(int mode) {}
    public static void glEnd() {}
    public static void glTexCoord2f(float s, float t) {}
    public static void glVertex3f(float x, float y, float z) {}
    public static void glVertex2f(float x, float y) {}
    public static void glFlush() {}
    public static void glLogicOp(int opcode) {}
    public static void glPushAttrib(int mask) {}
    public static void glPopAttrib() {}
    public static void glColor4ub(byte red, byte green, byte blue, byte alpha) {}
    public static void glTexGen(int coord, int name, java.nio.FloatBuffer params) {}
    public static void glTexGeni(int coord, int name, int param) {}
    public static void glStencilFunc(int func, int ref, int mask) {}
    public static void glStencilOp(int fail, int zfail, int zpass) {}
    public static void glTexCoordPointer(int size, int stride, java.nio.ShortBuffer pointer) {}
    public static void glTexCoordPointer(int size, int type, int stride, long offset) {}
    public static void glVertexPointer(int size, int type, int stride, long offset) {}
    public static void glColorPointer(int size, int type, int stride, long offset) {}
    public static void glNormalPointer(int type, int stride, long offset) {}

    public static void glGetInteger(int name, IntBuffer out) {
        int position = out.position();
        if (name == 2978) {
            out.put(0);
            out.put(0);
            out.put(Display.getWidth());
            out.put(Display.getHeight());
        } else if (name == GL_TEXTURE_BINDING_2D) {
            out.put(boundTexture2D);
        } else {
            out.put(0);
        }
        out.position(position);
    }
}
