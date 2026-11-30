/**
 * Client-side digging (PlayerControllerMP): after the start packet the client adds the block's
 * strength for its player every tick and sends the finish packet once the sum reaches 1. A
 * block strong enough to break on the first hit is broken by the start packet alone.
 */
final class LockstepDigging {
  private final LockstepGame game;
  private final float[][] digging = new float[64][];

  LockstepDigging(LockstepGame game) {
    this.game = game;
  }

  void start(LockstepClient client, int x, int y, int z, int face) {
    float strength = game.digStrength(client.connection, x, y, z);
    digging[client.connection.index] = strength <= 0F || strength >= 1F ? null
        : new float[] {x, y, z, face, 0F};
  }

  void stop(int index) {
    digging[index] = null;
  }

  void tick(LockstepClient client) {
    float[] state = digging[client.connection.index];
    if (state == null || !client.playing())
      return;
    int x = (int) state[0], y = (int) state[1], z = (int) state[2];
    float strength = game.digStrength(client.connection, x, y, z);
    if (strength <= 0F) {
      digging[client.connection.index] = null;
      return;
    }
    state[4] += strength;
    if (state[4] >= 1F) {
      client.dig(2, x, y, z, (int) state[3]);
      digging[client.connection.index] = null;
    }
  }
}
