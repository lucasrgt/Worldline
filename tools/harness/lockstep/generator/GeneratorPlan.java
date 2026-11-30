import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * Shared state of one generated script: the seeded stream every category draws from, the tick
 * agenda of ops, the client models, and the inventory moves that bring a stack into the hotbar.
 */
final class GeneratorPlan {
  final Random random;
  final int ticks;
  final boolean nether;
  final Map<Integer, List<String>> agenda = new TreeMap<>();
  final List<GeneratorClient> clients = new ArrayList<>();
  int night;

  GeneratorPlan(long seed, int ticks) {
    random = new Random(seed);
    this.ticks = ticks;
    nether = random.nextInt(3) == 0;
  }

  void at(int tick, String op) {
    if (tick >= 1 && tick <= ticks)
      agenda.computeIfAbsent(tick, key -> new ArrayList<>()).add(op);
  }

  String p(GeneratorClient client) {
    return " " + client.index;
  }

  /** Brings a kit item into the hotbar (window clicks on the inventory) and selects it. */
  int hold(GeneratorClient client, int tick, int id) {
    for (int slot = 0; slot < 9; slot++)
      if (client.inventory[slot] != null && client.inventory[slot][0] == id) {
        at(tick, "slot" + p(client) + " " + slot);
        return tick + 1;
      }
    for (int slot = 9; slot < 36; slot++)
      if (client.inventory[slot] != null && client.inventory[slot][0] == id) {
        at(tick, "click" + p(client) + " " + slot + " 0 0");
        at(tick + 1, "click" + p(client) + " 44 0 0");
        at(tick + 2, "click" + p(client) + " " + slot + " 0 0");
        int[] swap = client.inventory[8];
        client.inventory[8] = client.inventory[slot];
        client.inventory[slot] = swap;
        at(tick + 3, "slot" + p(client) + " 8");
        return tick + 4;
      }
    at(tick, "slot" + p(client) + " " + random.nextInt(9));
    return tick + 1;
  }

  /** One use of the held stack of id (blocks, seeds, buckets); the model drops empty stacks. */
  void consume(GeneratorClient client, int id) {
    for (int slot = 0; slot < 36; slot++)
      if (client.inventory[slot] != null && client.inventory[slot][0] == id) {
        if (--client.inventory[slot][1] <= 0)
          client.inventory[slot] = null;
        return;
      }
  }

  int look(GeneratorClient client, int tick, int yaw, int pitch) {
    client.yaw = yaw;
    at(tick, "look" + p(client) + " " + yaw + " " + pitch + " 1");
    return tick + 1;
  }

  /** Container slot of an inventory stack while a window with {@code own} slots is open. */
  int slotOf(GeneratorClient client, int id, int own) {
    for (int slot = 0; slot < 36; slot++)
      if (client.inventory[slot] != null && client.inventory[slot][0] == id)
        return slot < 9 ? own + 27 + slot : own + slot - 9;
    return own + random.nextInt(36);
  }
}
