package org.lwjgl.opengl;

/**
 * A stand-in GL for the render health tests: the matrix stacks with GL's depth limits, a sticky error
 * flags, and a running hash of every call so a test can tell whether rendering changed.
 */
public final class GL11 {
    public static final int GL_MODELVIEW = 0x1700, GL_PROJECTION = 0x1701, GL_TEXTURE = 0x1702;
    public static final int GL_DEPTH_TEST = 0x0B71, GL_TEXTURE_2D = 0x0DE1;
    private static final int OVERFLOW = 0x503, UNDERFLOW = 0x504, INVALID_ENUM = 0x500;
    private static final int[] DEPTH = {1, 1, 1}, MAX = {32, 4, 2};
    private static int mode, error;
    private static long drawn = 17;

    private GL11() {
    }

    private static void draw(long value) {
        drawn = drawn * 31 + value;
    }

    private static void flag(int code) {
        if (error == 0)
            error = code;
    }

    public static void glMatrixMode(int matrix) {
        mode = matrix - GL_MODELVIEW;
        draw(matrix);
    }

    public static void glPushMatrix() {
        if (DEPTH[mode] == MAX[mode])
            flag(OVERFLOW);
        else
            DEPTH[mode]++;
        draw(1);
    }

    public static void glPopMatrix() {
        if (DEPTH[mode] == 1)
            flag(UNDERFLOW);
        else
            DEPTH[mode]--;
        draw(2);
    }


    public static void glEnable(int cap) {
        if (cap != GL_DEPTH_TEST && cap != GL_TEXTURE_2D)
            flag(INVALID_ENUM);
        draw(cap);
    }

    public static int glGetError() {
        int code = error;
        error = 0;
        return code;
    }

    public static int glGetInteger(int name) {
        switch (name) {
            case 0x0BA3: return DEPTH[0];
            case 0x0BA4: return DEPTH[1];
            case 0x0BA5: return DEPTH[2];
            case 0x0BB0: return 0;
            default:
                flag(INVALID_ENUM);
                return 0;
        }
    }

    /** What the frame drew so far: every call that would change pixels, and the stacks it left. */
    public static String drawn() {
        return Long.toHexString(drawn) + " " + DEPTH[0] + " " + DEPTH[1];
    }
}
