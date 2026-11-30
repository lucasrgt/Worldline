import java.util.List;

/**
 * Container screens: clicks aimed at a slot centre, and the non-empty slots plus the cursor
 * stack after every action. Slot indices are {@code Container.slots} indices.
 */
final class RenderProbeSlots {
  private static final String CONTAINER = "net/minecraft/src/GuiContainer";
  private static final String SLOT = "net/minecraft/src/Slot";
  private final RenderProbe probe;

  RenderProbeSlots(RenderProbe probe) {
    this.probe = probe;
  }

  boolean isContainer(Object screen) {
    return probe.names.isInstance(CONTAINER, screen);
  }

  /** GUI coordinates of slot {@code index}'s centre, as {@code GuiContainer.drawScreen} lays it. */
  int[] centre(Object screen, int index) {
    Object slot = slots(screen).get(index);
    int left = (probe.intOf(screen, RenderProbe.SCREEN, "width")
        - probe.intOf(screen, CONTAINER, "xSize")) / 2;
    int top = (probe.intOf(screen, RenderProbe.SCREEN, "height")
        - probe.intOf(screen, CONTAINER, "ySize")) / 2;
    return new int[] {left + probe.intOf(slot, SLOT, "xDisplayPosition") + 8,
        top + probe.intOf(slot, SLOT, "yDisplayPosition") + 8};
  }

  void dump(Object screen, List<String> out) {
    Object container = probe.names.get(screen, CONTAINER, "inventorySlots");
    out.add("gui container window=" + probe.names.get(container,
        "net/minecraft/src/Container", "windowId") + " slots=" + slots(screen).size());
    List<?> slots = slots(screen);
    for (int i = 0; i < slots.size(); i++) {
      Object stack = probe.names.call(slots.get(i), SLOT, "getStack",
          "()Lnet/minecraft/src/ItemStack;");
      if (stack != null) {
        out.add("gui slot " + i + " " + stack(stack));
      }
    }
    Object player = probe.names.get(probe.mc, RenderProbe.MC, "thePlayer");
    Object inventory = probe.names.get(player, "net/minecraft/src/EntityPlayer", "inventory");
    Object cursor = probe.names.call(inventory, "net/minecraft/src/InventoryPlayer",
        "getItemStack", "()Lnet/minecraft/src/ItemStack;");
    out.add("gui cursor=" + (cursor == null ? "-" : stack(cursor)));
  }

  private List<?> slots(Object screen) {
    Object container = probe.names.get(screen, CONTAINER, "inventorySlots");
    return (List<?>) probe.names.get(container, "net/minecraft/src/Container", "slots");
  }

  private String stack(Object stack) {
    String owner = "net/minecraft/src/ItemStack";
    return probe.names.get(stack, owner, "itemID") + ":" + probe.names.get(stack, owner,
        "stackSize") + ":" + probe.names.get(stack, owner, "itemDamage");
  }
}
