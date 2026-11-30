import java.util.Random;

/** Client item activities: containers, window clicks, armor, projectiles, paintings and misc blocks. */
final class GeneratedItems {
  private static final int[][] EXTRA = {{306, 1, 0}, {307, 1, 0}, {308, 1, 0}, {309, 1, 0}, {329, 1, 0},
      {321, 1, 0}, {263, 16, 0}, {15, 8, 0}, {12, 64, 0}, {13, 64, 0}, {35, 16, 14}, {351, 8, 1}, {338, 16, 0},
      {354, 1, 0}, {330, 1, 0}, {342, 1, 0}, {343, 1, 0}, {2256, 1, 0}, {84, 1, 0}, {358, 1, 0}, {345, 1, 0},
      {347, 1, 0}, {340, 8, 0}, {339, 8, 0}, {280, 32, 0}, {287, 16, 0}, {288, 8, 0}, {318, 4, 0}, {289, 8, 0}};

  private final GeneratorPlan plan;
  private final Random random;

  GeneratedItems(GeneratorPlan plan) {
    this.plan = plan;
    random = plan.random;
  }

  /** Opens a chest, furnace, workbench or dispenser through its window and moves stacks. */
  int container(GeneratorClient client, int tick) {
    int kind = random.nextInt(4);
    int[] block = kind == 0 ? new int[] {54, 0}
        : kind == 1 ? new int[] {61, 2 + random.nextInt(4)} : kind == 2 ? new int[] {58, 0}
        : new int[] {23, 2 + random.nextInt(4)};
    int dx = 2, dz = random.nextInt(3) - 1;
    int t = tick;
    plan.at(t, "pset" + plan.p(client) + " " + dx + " 0 " + dz + " " + block[0] + " " + block[1]);
    plan.at(t + 1, "place" + plan.p(client) + " " + dx + " 0 " + dz + " " + random.nextInt(6));
    t += 3;
    // Container slot layout: own slots, then main inventory 9..35, then hotbar 0..8.
    int own = kind == 0 ? 27 : kind == 1 ? 3 : kind == 2 ? 10 : 9;
    int[][] moves;
    if (kind == 1) // furnace: logs as input, planks as fuel, then take the charcoal
      moves = new int[][] {{plan.slotOf(client, 17, own), 0}, {0, 1}, {plan.slotOf(client, 5, own), 0}, {1, 1}};
    else if (kind == 2) // workbench: two planks stacked vertically make sticks
      moves = new int[][] {{plan.slotOf(client, 5, own), 0}, {1, 1}, {4, 1}, {plan.slotOf(client, 5, own), 0},
          {0, 0}};
    else if (kind == 3) // dispenser: arrows and snowballs in
      moves = new int[][] {{plan.slotOf(client, 262, own), 0}, {4, 1}, {5, 1}, {plan.slotOf(client, 262, own), 0}};
    else
      moves = new int[][] {{plan.slotOf(client, 3, own), 0}, {random.nextInt(27), 0}, {random.nextInt(27), 1},
          {plan.slotOf(client, 3, own), 0}};
    for (int[] move : moves) {
      plan.at(t, "click" + plan.p(client) + " " + move[0] + " " + move[1] + " " + (random.nextInt(8) == 0 ? 1 : 0));
      t++;
    }
    if (kind == 1)
      t += 40 + random.nextInt(40);
    if (kind == 1 || kind == 2)
      plan.at(t++, "click" + plan.p(client) + " " + (kind == 1 ? 2 : 0) + " 0 1");
    plan.at(t, "close" + plan.p(client));
    if (kind == 3) {
      plan.at(t + 1, "pset" + plan.p(client) + " " + dx + " 1 " + dz + " 76 5");
      plan.at(t + 6, "pset" + plan.p(client) + " " + dx + " 1 " + dz + " 0 0");
      plan.at(t + 10, "pset" + plan.p(client) + " " + dx + " 1 " + dz + " 76 5");
      t += 12;
    }
    return t + 1;
  }

  /** Random inventory clicks, some outside the window, some shift and right clicks, a few bad. */
  int clicks(GeneratorClient client, int tick) {
    int t = tick;
    for (int i = 0; i < 2 + random.nextInt(6); i++) {
      int slot = random.nextInt(12) == 0 ? -999 : random.nextInt(45);
      plan.at(t, "click" + plan.p(client) + " " + slot + " " + random.nextInt(2) + " "
          + (random.nextInt(5) == 0 ? 1 : 0) + (random.nextInt(10) == 0 ? " 0 bad" : ""));
      t += 1 + random.nextInt(2);
    }
    // the model no longer knows the inventory exactly; keep it but stop trusting the hotbar 8 swap
    if (random.nextInt(3) == 0)
      plan.at(t++, "close" + plan.p(client));
    if (random.nextInt(4) == 0) {
      plan.at(t++, "drop" + plan.p(client));
    }
    return t;
  }

  /** Armor from a dropped kit slot into the armor slots through the inventory window. */
  int armor(GeneratorClient client, int tick) {
    int piece = random.nextInt(4);
    plan.at(tick, "slot" + plan.p(client) + " 0");
    plan.at(tick + 1, "drop" + plan.p(client));
    client.inventory[0] = null;
    plan.at(tick + 2, "pitem" + plan.p(client) + " 0 0 0 " + (306 + piece) + " 1 0");
    plan.at(tick + 15, "click" + plan.p(client) + " 36 0 0");
    plan.at(tick + 16, "click" + plan.p(client) + " " + (5 + piece) + " 0 0");
    plan.at(tick + 17, "click" + plan.p(client) + " 36 0 0");
    return tick + 18;
  }

  int projectile(GeneratorClient client, int tick) {
    int[] items = {261, 261, 332, 344, 346, 297, 325};
    int item = items[random.nextInt(items.length)];
    int t = plan.hold(client, tick, item);
    t = plan.look(client, t, random.nextInt(360), random.nextInt(120) - 60);
    for (int shot = 0; shot < 1 + random.nextInt(3); shot++) {
      plan.at(t, "use-air" + plan.p(client));
      t += item == 346 ? 15 + random.nextInt(30) : 2 + random.nextInt(5);
    }
    return t;
  }

  /** A painting hung on a stone wall from a fresh stack in hotbar slot 0. */
  int painting(GeneratorClient client, int tick) {
    for (int dy = 0; dy < 3; dy++)
      for (int dz = -1; dz <= 1; dz++) {
        plan.at(tick, "pset" + plan.p(client) + " 2 " + dy + " " + dz + " 1 0");
        plan.at(tick, "pset" + plan.p(client) + " 1 " + dy + " " + dz + " 0 0");
      }
    plan.at(tick, "slot" + plan.p(client) + " 0");
    plan.at(tick + 1, "drop" + plan.p(client));
    client.inventory[0] = null;
    plan.at(tick + 2, "pitem" + plan.p(client) + " 0 0 0 321 1 0");
    plan.at(tick + 15, "place" + plan.p(client) + " 2 1 0 4");
    plan.at(tick + 30, "attack" + plan.p(client) + " Painting");
    return tick + 31;
  }

  int misc(GeneratorClient client, int tick) {
    switch (random.nextInt(4)) {
      case 0: { // a sign with text
        int t = plan.hold(client, tick, 323);
        plan.at(t, "place" + plan.p(client) + " 1 -1 0 1");
        plan.at(t + 1, "sign" + plan.p(client) + " 1 0 0 tick" + tick + " " + client.name + " - -");
        plan.consume(client, 323);
        return t + 2;
      }
      case 1: { // eat
        int t = plan.hold(client, tick, 297);
        plan.at(t, "use-air" + plan.p(client));
        plan.consume(client, 297);
        return t + 1;
      }
      case 2: { // spawner, cake, jukebox, pumpkin, portal blocks, locked chest
        int[][] blocks = {{52, 0}, {92, 0}, {84, 0}, {86, 1}, {91, 2}, {95, 0}, {26, random.nextInt(4)}, {30, 0},
            {65, 2 + random.nextInt(4)}, {85, 0}, {96, random.nextInt(8)}, {70, 0}, {72, 0},
            {77, 1 + random.nextInt(4)}};
        int[] block = blocks[random.nextInt(blocks.length)];
        plan.at(tick, "pset" + plan.p(client) + " 1 0 1 " + block[0] + " " + block[1]);
        plan.at(tick + 2, "place" + plan.p(client) + " 1 0 1 " + random.nextInt(6));
        plan.at(tick + 3, "dig-start" + plan.p(client) + " 1 0 1 1");
        return tick + 30;
      }
      default: { // pick up extra items: armor, saddle, painting, dyes, records, maps, clock, compass
        int[] stack = EXTRA[random.nextInt(EXTRA.length)];
        plan.at(tick, "drop" + plan.p(client));
        for (int slot = 0; slot < 9; slot++)
          if (client.inventory[slot] != null) {
            client.inventory[slot] = null;
            break;
          }
        plan.at(tick + 1, "pitem" + plan.p(client) + " 0 0 0 " + stack[0] + " " + stack[1] + " " + stack[2]);
        plan.at(tick + 14, "use-air" + plan.p(client));
        return tick + 15;
      }
    }
  }
}
