package worldline.b173;

import net.minecraft.client.Minecraft;
import net.minecraft.src.PlayerControllerSP;
import worldline.api.GameInput;

/** Queues neutral keyboard and mouse events for the game's own input code. */
final class B173Input implements GameInput {
    private static final int WHEEL_NOTCH = 120;
    private final B173Runtime runtime;
    private int x, y;

    B173Input(B173Runtime runtime) { this.runtime = runtime; }

    /** Gives the client the focus and the digging of a playing single-player window. */
    static void play(B173Boundaries.Client client) {
        client.playerController = new PlayerControllerSP(client);
        client.mouseHelper = B173Boundaries.allocateWithoutConstructor(B173Boundaries.Pointer.class);
        client.windowActive = true;
        client.setIngameFocus();
        // The world has been open for a while: the wait after a focus click is over.
        B173Reflect.setInt(Minecraft.class, "leftClickCounter", client, 0);
    }

    @Override public void key(int code, char character, boolean pressed) { runtime.key(code, pressed, character); }

    @Override public void mouse(int button, boolean pressed) { event(button, pressed, 0); }

    @Override public void cursor(int x, int y) {
        B173Boundaries.Client client = runtime.backend().client();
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
