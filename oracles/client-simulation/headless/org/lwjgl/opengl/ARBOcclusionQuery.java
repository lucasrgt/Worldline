package org.lwjgl.opengl;

import java.nio.IntBuffer;

/**
 * ARB occlusion query stand-in, used with the script key {@code occlusion on}. Nothing is drawn, so
 * every query is ready at once and says that the part can be seen.
 */
public final class ARBOcclusionQuery {
    private ARBOcclusionQuery() {}

    public static void glGenQueriesARB(IntBuffer ids) {
        for (int at = ids.position(); at < ids.limit(); at++) ids.put(at, at + 1);
    }

    public static void glBeginQueryARB(int target, int id) {}

    public static void glEndQueryARB(int target) {}

    public static void glGetQueryObjectuARB(int id, int pname, IntBuffer params) {
        params.put(params.position(), 1);
    }
}
