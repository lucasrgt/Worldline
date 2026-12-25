package org.lwjgl.opengl;

import org.lwjgl.LWJGLException;

/**
 * Window stand-in for the client lockstep driver. No window or native library exists; the
 * client sees a created-false display that is "active" (focused) so in-game focus, clicks and
 * digging follow the vanilla focused-window path. {@code update} is the input poll: it hands
 * the mouse motion queued since the previous poll to {@code Mouse.getDX} and {@code getDY}.
 * A script part may change the {@code worldline} answers and puts them back with
 * {@code worldlineReset}.
 */
public final class Display {
    public static boolean worldlineActive = true, worldlineClose;
    /** How many times {@code create} still fails, as with a driver that is not ready. */
    public static int worldlineRefuse;
    public static DisplayMode worldlineDesktop = new DisplayMode(854, 480);
    /** Runs at each poll. */
    public static Runnable worldlineFrame;
    private static String title = "Minecraft Minecraft 1.2.5";
    private static DisplayMode mode = worldlineDesktop;

    private Display() {}

    public static boolean isCreated() { return false; }
    public static boolean isActive() { return worldlineActive; }
    public static boolean isCloseRequested() { return worldlineClose; }
    public static int getWidth() { return 854; }
    public static int getHeight() { return 480; }
    public static String getTitle() { return title; }
    public static void setTitle(String newTitle) { title = newTitle != null ? newTitle : ""; }
    public static void setParent(java.awt.Canvas parent) {}
    public static void setFullscreen(boolean fullscreen) {
        if (fullscreen)
            mode = worldlineDesktop;
    }
    public static void setDisplayMode(DisplayMode newMode) { mode = newMode; }
    public static DisplayMode getDisplayMode() { return mode; }
    public static DisplayMode getDesktopDisplayMode() { return worldlineDesktop; }
    public static void create() throws LWJGLException {
        if (worldlineRefuse > 0) {
            worldlineRefuse--;
            throw new LWJGLException("the display is refused");
        }
    }
    public static void swapBuffers() {}
    public static void destroy() {}

    public static void update() {
        org.lwjgl.input.Mouse.worldlinePoll();
        if (worldlineFrame != null)
            worldlineFrame.run();
    }

    public static void worldlineReset() {
        worldlineActive = true;
        worldlineClose = false;
        worldlineRefuse = 0;
        worldlineDesktop = mode = new DisplayMode(854, 480);
        worldlineFrame = null;
    }
}
