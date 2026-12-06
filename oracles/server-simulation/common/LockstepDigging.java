/**
 * Client-side digging (PlayerControllerMP): after the start packet the client adds the block's
 * strength for its player every tick and sends the finish packet once the sum reaches 1. A
 * block strong enough to break on the first hit is broken by the start packet alone.
 */
final class LockstepDigging {
  private final LockstepGame game;
  /** Dig state by client index; any number of clients (a crowd script reconnects past 64). */
  private final java.util.Map<Integer, float[]> digging = new java.util.HashMap<>();

  LockstepDigging(LockstepGame game) {
    this.game = game;
  }

  void start(LockstepClient client, int x, int y, int z, int face) {
    float strength = game.digStrength(client.connection, x, y, z);
    if (strength <= 0F || strength >= 1F)
      digging.remove(client.connection.index);
    else
      digging.put(client.connection.index, new float[] {x, y, z, face, 0F});
  }

  void stop(int index) {
    digging.remove(index);
  }

  void tick(LockstepClient client) {
    float[] state = digging.get(client.connection.index);
    if (state == null || !client.playing())
      return;
    int x = (int) state[0], y = (int) state[1], z = (int) state[2];
    float strength = game.digStrength(client.connection, x, y, z);
    if (strength <= 0F) {
      digging.remove(client.connection.index);
      return;
    }
    state[4] += strength;
    if (state[4] >= 1F) {
      client.dig(2, x, y, z, (int) state[3]);
      digging.remove(client.connection.index);
    }
  }
}
