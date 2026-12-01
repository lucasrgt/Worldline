package org.lwjgl.opengl;

import java.nio.IntBuffer;

/** ARB occlusion query no-op stand-in (unused while GL_ARB_occlusion_query is false). */
public final class ARBOcclusionQuery {
    private ARBOcclusionQuery() {}

    public static void glGenQueriesARB(IntBuffer ids) {}
    public static void glBeginQueryARB(int target, int id) {}
    public static void glEndQueryARB(int target) {}
    public static void glGetQueryObjectuARB(int id, int pname, IntBuffer params) {}
}
