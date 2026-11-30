package org.lwjgl.opengl;

/**
 * Window stand-in for the client lockstep driver. No window or native library exists; the
 * client sees a created-false display that is "active" (focused) so in-game focus, clicks and
 * digging follow the vanilla focused-window path.
 */
public final class Display {
    private Display() {}

    public static boolean isCreated() { return false; }
    public static boolean isActive() { return true; }
    public static boolean isCloseRequested() { return false; }
    public static int getWidth() { return 320; }
    public static int getHeight() { return 240; }
}
