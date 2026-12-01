package org.lwjgl.util.glu;

import org.lwjgl.opengl.GL11;

/** GLU stand-in: gluPerspective as the reference GLU builds it (double, then glMultMatrix). */
public final class GLU {
    private GLU() {}

    public static void gluPerspective(float fovy, float aspect, float zNear, float zFar) {
        double radians = fovy / 2.0 * Math.PI / 180.0, deltaZ = zFar - zNear, sine = Math.sin(radians);
        if (deltaZ == 0 || sine == 0 || aspect == 0)
            return;
        double cotangent = Math.cos(radians) / sine;
        float[] m = new float[16];
        m[0] = (float) (cotangent / aspect);
        m[5] = (float) cotangent;
        m[10] = (float) (-(zFar + zNear) / deltaZ);
        m[11] = -1F;
        m[14] = (float) (-2.0 * zNear * zFar / deltaZ);
        GL11.glMultMatrixf(m);
    }

    public static boolean gluUnProject(
            float winX, float winY, float winZ,
            java.nio.FloatBuffer model, java.nio.FloatBuffer proj,
            java.nio.IntBuffer viewport, java.nio.FloatBuffer objPos) {
        int pos = objPos.position();
        objPos.put(pos, 0F);
        objPos.put(pos + 1, 0F);
        objPos.put(pos + 2, 0F);
        return true;
    }

    public static String gluErrorString(int error) { return "headless"; }
}
