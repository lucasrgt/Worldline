package org.lwjgl.opengl;

/** ARB multitexture no-op stand-in for headless Minecraft 1.2.5 client execution. */
public final class ARBMultitexture {
    public static final int GL_TEXTURE0_ARB = 33984;
    public static final int GL_TEXTURE1_ARB = 33985;

    private ARBMultitexture() {}

    public static void glActiveTextureARB(int texture) {}
    public static void glClientActiveTextureARB(int texture) {}
    public static void glMultiTexCoord2fARB(int target, float s, float t) {}
}
