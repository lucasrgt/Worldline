package org.lwjgl.opengl;

import java.nio.IntBuffer;

/** Offscreen stub for ARBOcclusionQuery (occlusion queries disabled in oracle profile). */
public final class ARBOcclusionQuery {
  private ARBOcclusionQuery() {
  }

  public static void glGenQueriesARB(IntBuffer ids) {
    throw new UnsupportedOperationException("occlusion queries are disabled in render oracle");
  }

  public static void glBeginQueryARB(int target, int id) {
    throw new UnsupportedOperationException("occlusion queries are disabled in render oracle");
  }

  public static void glEndQueryARB(int target) {
    throw new UnsupportedOperationException("occlusion queries are disabled in render oracle");
  }

  public static void glGetQueryObjectuARB(int id, int pname, IntBuffer params) {
    throw new UnsupportedOperationException("occlusion queries are disabled in render oracle");
  }
}
