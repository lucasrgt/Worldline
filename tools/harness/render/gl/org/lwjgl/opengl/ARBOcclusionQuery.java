package org.lwjgl.opengl;

import java.nio.IntBuffer;
import worldline.render.bridge.WorldlineGlBridge;

/** Offscreen ARBOcclusionQuery delegating to Mesa llvmpipe when advancedOpengl is enabled. */
public final class ARBOcclusionQuery {
  private ARBOcclusionQuery() {
  }

  public static void glGenQueriesARB(IntBuffer ids) {
    WorldlineGlBridge.glGenQueries(ids.remaining(), ids, ids.position() << 2);
  }

  public static void glBeginQueryARB(int target, int id) {
    WorldlineGlBridge.glBeginQuery(target, id);
  }

  public static void glEndQueryARB(int target) {
    WorldlineGlBridge.glEndQuery(target);
  }

  public static void glGetQueryObjectuARB(int id, int pname, IntBuffer params) {
    WorldlineGlBridge.glGetQueryObjectuiv(id, pname, params, params.position() << 2);
  }
}
