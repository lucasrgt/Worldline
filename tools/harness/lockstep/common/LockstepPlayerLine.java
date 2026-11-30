import java.nio.charset.StandardCharsets;

/** Writes the per-tick {@code p} trace line of one scripted client and its server-side player. */
final class LockstepPlayerLine {
  private LockstepPlayerLine() {
  }

  /** {@code p} line: client view, then the server's EntityPlayerMP, then received packets. */
  static String line(LockstepClient client, LockstepGame game) {
    return line(client, game, false);
  }

  static String line(LockstepClient client, LockstepGame game, boolean v4) {
    StringBuilder line = new StringBuilder("p ").append(client.connection.index).append(' ')
        .append(client.connection.name).append(' ').append(client.state.name().toLowerCase())
        .append(" cdim=").append(client.dimension).append(" cwin=").append(client.window).append(" chp=")
        .append(client.health);
    if (v4)
      line.append(" cfood=").append(client.food);
    LockstepGame.PlayerView view = game.player(client.connection);
    if (view == null) {
      line.append(" -");
    } else {
      line.append(" eid=").append(view.entityId).append(" dim=").append(view.dimension).append(" pos=")
          .append(LockstepObserver.bits(view.x)).append(',').append(LockstepObserver.bits(view.y)).append(',')
          .append(LockstepObserver.bits(view.z)).append(" rot=").append(LockstepObserver.bits(view.yaw))
          .append(',').append(LockstepObserver.bits(view.pitch)).append(" hp=").append(view.health)
          .append(" dead=").append(view.dead ? 1 : 0).append(" ground=").append(view.ground ? 1 : 0)
          .append(" sleep=").append(view.sleeping ? 1 : 0).append(" air=").append(view.air).append(" fire=")
          .append(view.fire).append(" slot=").append(view.slot).append(" hot=")
          .append(hotbar(view.inventory, v4 ? view.inventoryNbt : null))
          .append(" inv=").append(stacks(view.inventory, v4 ? view.inventoryNbt : null))
          .append(" win=").append(view.window).append(':')
          .append(stacks(view.container, v4 ? view.containerNbt : null)).append(" cursor=")
          .append(stack(view.cursor, v4 ? view.cursorNbt : null));
      if (v4)
        line.append(" food=").append(view.food).append(':').append(LockstepObserver.bits(view.saturation))
            .append(':').append(LockstepObserver.bits(view.exhaustion)).append(':').append(view.foodTimer)
            .append(" xp=").append(view.xpLevel).append(':').append(view.xpTotal).append(':')
            .append(LockstepObserver.bits(view.xp)).append(" fx=")
            .append(view.effects == null ? "-" : view.effects).append(" gm=").append(view.gamemode)
            .append(" sprint=").append(view.sprinting ? 1 : 0);
      line.append(" moved=").append(view.moved ? 1 : 0).append(" closed=")
          .append(view.closed ? 1 : 0);
    }
    line.append(" pk=").append(client.receivedSummary());
    if (client.kick != null)
      line.append(" kick=").append(client.kick.replace(' ', '_'));
    return line.toString();
  }

  /** First 16 hex digits of SHA-256 over "id:count:damage[#nbt];" (or "-;") per slot. */
  private static String stacks(int[][] slots, String[] nbts) {
    StringBuilder text = new StringBuilder();
    for (int index = 0; index < slots.length; index++)
      text.append(stack(slots[index], nbts == null ? null : nbts[index])).append(';');
    return HexDigest.hex(HexDigest.sha256().digest(text.toString().getBytes(StandardCharsets.UTF_8)))
        .substring(0, 16);
  }

  /** The nine hotbar slots (mainInventory 0..8) spelled out, comma separated. */
  private static String hotbar(int[][] inventory, String[] nbts) {
    StringBuilder text = new StringBuilder();
    for (int index = 0; index < 9; index++)
      text.append(index == 0 ? "" : ",")
          .append(stack(inventory[index], nbts == null ? null : nbts[index]));
    return text.toString();
  }

  private static String stack(int[] slot, String nbt) {
    if (slot == null)
      return "-";
    String base = slot[0] + ":" + slot[1] + ":" + slot[2];
    return nbt == null ? base : base + "#" + nbt;
  }
}
