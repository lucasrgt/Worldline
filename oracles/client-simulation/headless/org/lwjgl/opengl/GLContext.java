package org.lwjgl.opengl;

/** Context stand-in: reports no VBOs, and occlusion queries only when a script asks for them. */
public final class GLContext {
    private static final ContextCapabilities CAPABILITIES = new ContextCapabilities();

    private GLContext() {}

    public static ContextCapabilities getCapabilities() { return CAPABILITIES; }
}
