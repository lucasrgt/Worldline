import org.lwjgl.opengl.GL11;

/**
 * The stand-in game's frame for the render health tests: a world phase, then a GUI phase that saves the projection
 * matrix and runs three mod hooks before restoring it. Only calls the Mesa bridge's GL11 also has.
 */
public final class HealthFrame {
    private HealthFrame() {
    }

    static void world() {
        GL11.glPushMatrix();
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glPopMatrix();
    }

    static void gui(int frame) {
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        LeakyHud.draw();
        BadEnum.draw();
        Thrower.draw(frame);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
    }

    public static void render(int frame) {
        world();
        gui(frame);
    }
}

/** A mod HUD that pushes the modelview matrix and never pops it. */
final class LeakyHud {
    static void draw() {
        GL11.glPushMatrix();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }
}

/** A mod that enables a capability GL does not know. */
final class BadEnum {
    static void draw() {
        GL11.glEnable(0x1234);
    }
}

/** A mod that swallows a NullPointerException every frame and throws out of frame 5. */
final class Thrower {
    static Object missing;

    static void draw(int frame) {
        try {
            missing.hashCode();
        } catch (NullPointerException expected) {
            GL11.glEnable(GL11.GL_DEPTH_TEST);
        }
        if (frame == 5)
            throw new IllegalStateException("fake render failure");
    }
}
