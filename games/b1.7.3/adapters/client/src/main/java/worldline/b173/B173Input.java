package worldline.b173;

import net.minecraft.client.Minecraft;
import worldline.api.GameInput;

/** Queues neutral keyboard and mouse events for the game's own input code. */
final class B173Input implements GameInput {
    private static final int WHEEL_NOTCH = 120;
    private final B173Runtime runtime;
    private int x, y;

    B173Input(B173Runtime runtime) { this.runtime = runtime; }

    @Override public void key(int code, char character, boolean pressed) { runtime.key(code, pressed, character); }

    @Override public void mouse(int button, boolean pressed) { event(button, pressed, 0); }

    @Override public void cursor(int x, int y) {
        Minecraft client = runtime.backend().client();
        if (x < 0 || y < 0 || x >= client.displayWidth || y >= client.displayHeight)
            throw new IllegalArgumentException("cursor outside the " + client.displayWidth + "x"
                    + client.displayHeight + " window");
        this.x = x; this.y = y; event(-1, false, 0);
    }

    @Override public void scroll(int notches) { event(-1, false, notches * WHEEL_NOTCH); }

    /** LWJGL counts window pixels from the bottom left. */
    private void event(int button, boolean pressed, int wheel) {
        runtime.mouse(button, pressed, wheel, x, runtime.backend().client().displayHeight - 1 - y);
    }
}
