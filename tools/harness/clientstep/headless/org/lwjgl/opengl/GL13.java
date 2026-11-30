package org.lwjgl.opengl;

/** GL 1.3 multitexture no-op stand-in for headless Minecraft 1.2.5 client execution. */
public final class GL13 {
    public static final int GL_TEXTURE0 = 33984;
    public static final int GL_TEXTURE1 = 33985;

    private GL13() {}

    public static void glActiveTexture(int texture) {}
    public static void glClientActiveTexture(int texture) {}
    public static void glMultiTexCoord2f(int target, float s, float t) {}
}
