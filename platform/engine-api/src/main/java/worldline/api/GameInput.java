package worldline.api;

/**
 * The keyboard and mouse of the controlled client. Events queue up and the game reads them, in
 * order, on its next tick, through its own key bindings and screens.
 */
public interface GameInput {
    /** Presses or releases a key by its LWJGL 2 code; {@code character} is what it types, or 0. */
    void key(int code, char character, boolean pressed);

    /** Presses or releases a mouse button at the cursor: 0 left, 1 right, 2 middle. */
    void mouse(int button, boolean pressed);

    /** Moves the cursor to a window pixel, counted from the top left corner. */
    void cursor(int x, int y);

    /** Turns the mouse wheel; positive is up. */
    void scroll(int notches);
}
