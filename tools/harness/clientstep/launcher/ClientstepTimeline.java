import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The tick cursor of a generated script and its input primitives: every helper appends
 * {@code @ TICK OP} lines and advances the cursor, and all of them draw from the one seeded
 * Random, so episodes consume it in script order.
 */
final class ClientstepTimeline {
  static final int A = 24; // arena feet level above the spawn point
  private static final String[] MOVES = {"forward", "back", "left", "right", "jump", "sneak"};

  final Random random;
  final int limit;
  final StringBuilder out = new StringBuilder();
  private final List<String> held = new ArrayList<>();
  int tick = 1;

  ClientstepTimeline(long seed, int limit) {
    random = new Random(seed);
    this.limit = limit;
  }

  /** Episode start: closes screens, respawns, clears the arena and builds its floor. */
  void arena(String floor, float yaw, float pitch) {
    release();
    op(tick, "respawn");
    tick += 2;
    op(tick, "kill 24");
    op(tick, "fill -6 " + (A - 6) + " -6 6 " + (A + 8) + " 6 0 0");
    op(tick, "fill -5 " + (A - 6) + " -5 5 " + (A - 2) + " 5 1 0");
    op(tick, "fill -5 " + (A - 1) + " -5 5 " + (A - 1) + " 5 " + floor.replace(':', ' '));
    op(tick, "clear");
    op(tick, "health 20");
    op(tick, "tp 0.5 " + A + " 0.5");
    op(tick, "look " + yaw + " " + pitch);
    op(tick, "key h1 down");
    op(tick + 1, "key h1 up");
    tick += 2;
  }

  void wander(int length) {
    int end = Math.min(tick + length, limit - 2);
    while (tick < end) {
      int choice = random.nextInt(10);
      if (choice < 6) {
        String key = MOVES[random.nextInt(MOVES.length)];
        if (held.contains(key)) {
          op(tick, "key " + key + " up");
          held.remove(key);
        } else
          hold(key);
      } else if (choice < 8)
        turn();
      tick += 1 + random.nextInt(6);
    }
    release();
  }

  void turn() {
    op(tick, "turn " + (random.nextInt(401) - 200) + " " + (random.nextInt(81) - 40));
  }

  void hold(String key) {
    op(tick, "key " + key + " down");
    held.add(key);
  }

  void release() {
    for (String key : held)
      op(tick, "key " + key + " up");
    held.clear();
    tick++;
  }

  void press(String key, int length) {
    op(tick, "key " + key + " down");
    op(tick + length, "key " + key + " up");
    tick += length + 1;
  }

  void mouse(int button, int length) {
    op(tick, "mouse " + button + " down");
    op(tick + length, "mouse " + button + " up");
    tick += length + 1;
  }

  void click(int button) {
    mouse(button, 1);
  }

  void clickSlot(int slot, int button) {
    op(tick, "slot " + slot + " " + button);
    tick += 2;
  }

  void give(int slot, int id, int count) {
    give(slot, id, count, 0);
  }

  void give(int slot, int id, int count, int damage) {
    op(tick, "give " + slot + " " + id + " " + count + " " + damage);
  }

  /** Lets ticks pass without input. */
  void pass(int ticks) {
    tick += ticks;
  }

  boolean room(int ticks) {
    return tick + ticks < limit;
  }

  void op(int at, String text) {
    if (at < limit)
      out.append("@ ").append(at).append(' ').append(text).append('\n');
  }
}
