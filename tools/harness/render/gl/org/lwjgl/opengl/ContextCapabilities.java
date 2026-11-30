package org.lwjgl.opengl;

/** Offscreen capabilities surface queried by Beta 1.7.3 rendering code. */
public final class ContextCapabilities {
  public final boolean GL_ARB_occlusion_query = false;
  public final boolean GL_ARB_vertex_buffer_object = false;
  public final boolean GL_NV_fog_distance;

  ContextCapabilities() {
    String ext = GL11.glGetString(GL11.GL_EXTENSIONS);
    this.GL_NV_fog_distance = ext != null && ext.contains("GL_NV_fog_distance");
  }
}
