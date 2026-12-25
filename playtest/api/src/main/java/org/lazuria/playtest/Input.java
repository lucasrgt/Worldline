package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.List;
import worldline.api.GameInput;
import worldline.api.GameUi;
import worldline.api.GameUiNode;

/**
 * The player's keyboard and mouse. Input goes through the game's own key bindings and screens, so
 * a mod's input code runs as in play. The game reads what does not tick here on the next tick.
 */
public final class Input {
    private final GameContext context;
    private final GameInput input;

    Input(GameContext context, GameInput input) {
        if (context == null || input == null) throw new NullPointerException("input");
        this.context = context; this.input = input;
    }

    /** Holds a key down for {@code ticks} ticks, then lets it go. */
    public Input holdKey(Key key, int ticks) {
        positive(ticks); keyDown(key); context.tick(ticks); return keyUp(key);
    }

    /** Presses and releases a key, then ticks once. */
    public Input pressKey(Key key) { keyDown(key); keyUp(key); context.tick(); return this; }

    /** Presses a key and keeps it down until {@link #keyUp}, for keys held together. */
    public Input keyDown(Key key) { return key(key, true); }
    public Input keyUp(Key key) { return key(key, false); }

    /** Holds a mouse button for {@code ticks} ticks: the left button digs, the right one uses. */
    public Input holdMouse(MouseButton button, int ticks) {
        positive(ticks); mouse(button, true); context.tick(ticks); return mouse(button, false);
    }

    /** Presses and releases a mouse button at the cursor, then ticks once. */
    public Input click(MouseButton button) {
        mouse(button, true); mouse(button, false); context.tick(); return this;
    }

    /** Moves the cursor of an open screen to a window pixel from the top left corner. */
    public Input moveCursor(int x, int y) { context.flush(); input.cursor(x, y); return this; }

    /** Turns the mouse wheel; -1 selects the next hotbar slot. */
    public Input scroll(int notches) { context.flush(); input.scroll(notches); return this; }

    /** Types into the open screen, one character at a time; {@code \b} deletes and {@code \n} is Return. */
    public Input typeChars(String text) {
        if (text == null) throw new NullPointerException("text");
        if (screen().isEmpty()) throw new IllegalStateException("no screen is open to type into");
        for (int index = 0; index < text.length(); index++) {
            Key key = Key.typing(text.charAt(index));
            int code = key == null ? 0 : key.code();
            char character = text.charAt(index) == '\n' ? '\r' : text.charAt(index);
            input.key(code, character, true); input.key(code, (char) 0, false);
        }
        return this;
    }

    /** The open screen's name, such as {@link Screens#CHEST}; empty in the world. */
    public String screen() { return context.ui().screen(); }

    /** Ticks until the named screen is open, at most {@code maximumTicks} times. */
    public Input awaitScreen(String name, int maximumTicks) {
        if (name == null || name.isEmpty()) throw new IllegalArgumentException("screen name is blank");
        if (maximumTicks < 0) throw new IllegalArgumentException("maximum ticks must not be negative");
        for (int elapsed = 0; !screen().equals(name); elapsed++) {
            if (elapsed == maximumTicks) throw new WorldlineAssertionError("screen did not open within "
                    + maximumTicks + " ticks", name, screen().isEmpty() ? "no screen" : screen());
            context.tick();
        }
        return this;
    }

    /** Clicks the button with this label on the open screen. */
    public Input clickButton(String label) {
        if (label == null) throw new NullPointerException("label");
        GameUi ui = context.ui();
        List<String> labels = new ArrayList<>();
        for (GameUiNode node : ui.nodes()) {
            if (!GameUiNode.BUTTON.equals(node.role()) || !node.visible()) continue;
            if (node.label().equals(label)) {
                if (!node.enabled()) throw new WorldlineAssertionError(
                        "button \"" + label + "\" is disabled", "enabled", "disabled");
                ui.click(node); return this;
            }
            labels.add('"' + node.label() + '"');
        }
        String screen = ui.screen();
        throw new WorldlineAssertionError("no button \"" + label + "\" on " + (screen.isEmpty() ? "no screen" : screen),
                label, labels.isEmpty() ? "no buttons" : String.join(", ", labels));
    }

    private Input key(Key key, boolean pressed) {
        if (key == null) throw new NullPointerException("key");
        context.flush(); input.key(key.code(), pressed ? key.character() : 0, pressed); return this;
    }

    private Input mouse(MouseButton button, boolean pressed) {
        if (button == null) throw new NullPointerException("button");
        context.flush(); input.mouse(button.ordinal(), pressed); return this;
    }

    private static void positive(int ticks) {
        if (ticks < 1) throw new IllegalArgumentException("ticks must be at least 1");
    }
}
