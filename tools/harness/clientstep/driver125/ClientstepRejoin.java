package net.minecraft.src;

/**
 * The {@code rejoin} op: leaving the world and loading it again with the clicks a player makes,
 * one screen per tick, all through the mouse event queue that runTick reads (the 1.2.5 menus:
 * GuiIngameMenu, GuiMainMenu, GuiSelectWorld).
 */
final class ClientstepRejoin {
  private final net.minecraft.client.Minecraft mc;
  private final ClientstepScript script;
  private final ClientstepGuiInputs gui;
  private int step; // the click due next tick, 0 when no rejoin is under way

  ClientstepRejoin(net.minecraft.client.Minecraft mc, ClientstepScript script, ClientstepGuiInputs gui) {
    this.mc = mc;
    this.script = script;
    this.gui = gui;
  }

  /**
   * The first click, the pause menu's "Save and quit to title" (button 1): this tick's runTick hands
   * it to GuiIngameMenu.actionPerformed (leaveGameStat, changeWorld1(null), GuiMainMenu).
   */
  String quit() {
    ClientstepScript.require(mc.currentScreen instanceof GuiIngameMenu, "rejoin needs the pause menu");
    ClientstepScript.require(script.render.equals("frames"), "rejoin needs render frames: the world list is"
        + " clicked in the frame (GuiSlot.drawScreen)");
    ClientstepScript.require(step == 0, "rejoin is already under way");
    step = 1;
    return "quit " + gui.button(1);
  }

  /**
   * The click due this tick, applied before the tick's own inputs, or null: the title screen's
   * Singleplayer button (1); a held press on the first entry of GuiSelectWorld's list, which this
   * tick's frame selects (GuiSlot.drawScreen reads the polled button); the release and "Play
   * Selected World" (1), whose GuiSelectWorld.selectWorld loads the world inside runTick
   * (Minecraft.startWorld). The tick after, the world must be loaded.
   */
  String step() {
    switch (step) {
      case 1:
        ClientstepScript.require(mc.theWorld == null && mc.currentScreen instanceof GuiMainMenu,
            "rejoin: the title screen is not open");
        step = 2;
        return "i rejoin title " + gui.button(1);
      case 2: {
        ClientstepScript.require(mc.currentScreen instanceof GuiSelectWorld, "rejoin: the world list is not open");
        Object list = ClientstepReflect.get(mc.currentScreen, GuiSelectWorld.class,
            "@f:net/minecraft/src/GuiSelectWorld:worldSlotContainer");
        int top = (Integer) ClientstepReflect.get(list, GuiSlot.class, "@f:net/minecraft/src/GuiSlot:top");
        int height = (Integer) ClientstepReflect.get(list, GuiSlot.class, "@f:net/minecraft/src/GuiSlot:slotHeight");
        int header = (Integer) ClientstepReflect.get(list, GuiSlot.class,
            "@f:net/minecraft/src/GuiSlot:field_27261_r");
        float scrolled = (Float) ClientstepReflect.get(list, GuiSlot.class,
            "@f:net/minecraft/src/GuiSlot:amountScrolled");
        step = 3;
        return "i rejoin select " + gui.press(mc.currentScreen.width / 2,
            top + header - (int) scrolled + 4 + height / 2);
      }
      case 3:
        gui.release();
        step = 4;
        return "i rejoin play " + gui.button(1);
      case 4:
        ClientstepScript.require(mc.theWorld != null && mc.currentScreen == null && mc.inGameHasFocus,
            "rejoin: the world did not load");
        ClientstepBoot.drainIo();
        step = 0;
        return null;
      default:
        return null;
    }
  }
}
