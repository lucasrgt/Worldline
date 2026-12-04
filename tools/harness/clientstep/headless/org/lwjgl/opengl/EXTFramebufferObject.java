package org.lwjgl.opengl;

/** Headless EXT_framebuffer_object stand-in for client lockstep mods. */
public final class EXTFramebufferObject {
    private static int nextId = 1;

    private EXTFramebufferObject() {}

    public static int glGenFramebuffersEXT() { return nextId++; }
    public static int glGenRenderbuffersEXT() { return nextId++; }
    public static void glBindFramebufferEXT(int target, int framebuffer) {}
    public static void glBindRenderbufferEXT(int target, int renderbuffer) {}
    public static void glFramebufferRenderbufferEXT(int target, int attachment,
            int renderbuffertarget, int renderbuffer) {}
    public static void glFramebufferTexture2DEXT(int target, int attachment,
            int textarget, int texture, int level) {}
    public static void glRenderbufferStorageEXT(int target, int internalformat,
            int width, int height) {}
}
