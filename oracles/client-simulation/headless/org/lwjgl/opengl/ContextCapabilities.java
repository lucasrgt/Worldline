package org.lwjgl.opengl;

/** Capability flags the client reads; only occlusion queries can be asked for (script key {@code occlusion}). */
public final class ContextCapabilities {
    public final boolean GL_ARB_occlusion_query = Boolean.getBoolean("worldline.occlusion");
    public final boolean GL_ARB_vertex_buffer_object = false;
    public final boolean GL_ARB_multitexture = false;
    public final boolean GL_NV_fog_distance = false; // EntityRenderer.setupFog: fog mode only
    public final boolean OpenGL11 = true;
    public final boolean OpenGL13 = true;

    ContextCapabilities() {}
}
