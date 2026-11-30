import java.nio.charset.StandardCharsets;

/** Writes the per-tick {@code p} trace line of one scripted client and its server-side player. */
final class LockstepPlayerLine {
  private LockstepPlayerLine() {
  }

  /** {@code p} line: client view, then the server's EntityPlayerMP, then received packets. */
  static String line(LockstepClient client, LockstepGame game) {
    StringBuilder line = new StringBuilder("p ").append(client.connection.index).append(' ')
        .append(client.connection.name).append(' ').append(client.state.name().toLowerCase())
        .append(" cdim=").append(client.dimension).append(" cwin=").append(client.window).append(" chp=")
        .append(client.health);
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
          .append(view.fire).append(" slot=").append(view.slot).append(" hot=").append(hotbar(view.inventory))
          .append(" inv=").append(stacks(view.inventory))
          .append(" win=").append(view.window).append(':').append(stacks(view.container)).append(" cursor=")
          .append(stack(view.cursor)).append(" moved=").append(view.moved ? 1 : 0).append(" closed=")
          .append(view.closed ? 1 : 0);
    }
    line.append(" pk=").append(client.receivedSummary());
    if (client.kick != null)
      line.append(" kick=").append(client.kick.replace(' ', '_'));
    return line.toString();
  }

  /** First 16 hex digits of SHA-256 over "id:count:damage;" (or "-;") per slot. */
  private static String stacks(int[][] slots) {
    StringBuilder text = new StringBuilder();
    for (int[] slot : slots)
      text.append(stack(slot)).append(';');
    return HexDigest.hex(HexDigest.sha256().digest(text.toString().getBytes(StandardCharsets.UTF_8)))
        .substring(0, 16);
  }

  /** The nine hotbar slots (mainInventory 0..8) spelled out, comma separated. */
  private static String hotbar(int[][] inventory) {
    StringBuilder text = new StringBuilder();
    for (int index = 0; index < 9; index++)
      text.append(index == 0 ? "" : ",").append(stack(inventory[index]));
    return text.toString();
  }

  private static String stack(int[] slot) {
    return slot == null ? "-" : slot[0] + ":" + slot[1] + ":" + slot[2];
  }
}
