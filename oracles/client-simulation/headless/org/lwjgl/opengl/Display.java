package org.lwjgl.opengl;

/**
 * Window stand-in for the client lockstep driver. No window or native library exists; the
 * client sees a created-false display that is "active" (focused) so in-game focus, clicks and
 * digging follow the vanilla focused-window path. {@code update} is the input poll: it hands
 * the mouse motion queued since the previous poll to {@code Mouse.getDX} and {@code getDY}.
 */
public final class Display {
    private static String title = "Minecraft Minecraft 1.2.5";

    private Display() {}

    public static boolean isCreated() { return false; }
    public static boolean isActive() { return true; }
    public static boolean isCloseRequested() { return false; }
    public static int getWidth() { return 854; }
    public static int getHeight() { return 480; }
    public static String getTitle() { return title; }
    public static void setTitle(String newTitle) { title = newTitle != null ? newTitle : ""; }
    public static void swapBuffers() {}
    public static void destroy() {}
    public static void update() { org.lwjgl.input.Mouse.worldlinePoll(); }
}
