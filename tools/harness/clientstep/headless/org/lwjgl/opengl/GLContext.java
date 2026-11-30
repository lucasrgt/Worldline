package org.lwjgl.opengl;

/** Context stand-in: reports no optional extension (no occlusion queries, no VBOs). */
public final class GLContext {
    private static final ContextCapabilities CAPABILITIES = new ContextCapabilities();

    private GLContext() {}

    public static ContextCapabilities getCapabilities() { return CAPABILITIES; }
}
