package org.lazuria.playtest;

/**
 * Names of the vanilla screens, for {@link Input#awaitScreen}. A mod's screen without a semantic
 * tree goes by its class name, such as {@code GuiPump}.
 */
public final class Screens {
    public static final String INVENTORY = "inventory", WORKBENCH = "workbench", CHEST = "chest";
    public static final String FURNACE = "furnace", DISPENSER = "dispenser", SIGN = "sign";
    public static final String CHAT = "chat", PAUSE = "pause", GAME_OVER = "game_over", OPTIONS = "options";

    private Screens() {}
}
