import java.util.Random;

/** Client block activities: digging with each tool, placing, farming, fluids and fire. */
final class GeneratedBuilding {
  private final GeneratorPlan plan;
  private final Random random;

  GeneratedBuilding(GeneratorPlan plan) {
    this.plan = plan;
    random = plan.random;
  }

  int dig(GeneratorClient client, int tick) {
    int[] tools = {278, 277, 279, 276, 3};
    int t = plan.hold(client, tick, tools[random.nextInt(tools.length)]);
    for (int n = 0; n < 1 + random.nextInt(3); n++) {
      int dx = random.nextInt(5) - 2, dy = random.nextInt(4) - 2, dz = random.nextInt(5) - 2;
      if (dx == 0 && dz == 0 && dy == -1 && random.nextBoolean())
        dy = -2;
      int face = random.nextInt(6);
      if (random.nextInt(8) == 0) {
        plan.at(t, "dig-start" + plan.p(client) + " " + dx + " " + dy + " " + dz + " " + face);
        plan.at(t + 1, "dig-finish" + plan.p(client) + " " + dx + " " + dy + " " + dz + " " + face);
      } else if (random.nextInt(10) == 0) {
        plan.at(t, "dig-status" + plan.p(client) + " " + (random.nextBoolean() ? 1 : 3) + " " + dx + " " + dy
            + " " + dz + " " + face);
      } else {
        plan.at(t, "swing" + plan.p(client));
        plan.at(t, "dig-start" + plan.p(client) + " " + dx + " " + dy + " " + dz + " " + face);
      }
      t += 6 + random.nextInt(25);
    }
    return t;
  }

  int place(GeneratorClient client, int tick) {
    int[] blocks = {3, 4, 5, 17, 46, 33, 29, 76, 69, 66, 331, 356, 295};
    int id = blocks[random.nextInt(blocks.length)];
    int t = plan.look(client, tick, random.nextInt(4) * 90, random.nextInt(90));
    t = plan.hold(client, t, id);
    for (int n = 0; n < 1 + random.nextInt(3); n++) {
      int dx = random.nextInt(5) - 2, dz = random.nextInt(5) - 2;
      if (dx == 0 && dz == 0)
        dx = 1;
      plan.at(t, "place" + plan.p(client) + " " + dx + " " + (random.nextInt(3) - 2) + " " + dz + " "
          + random.nextInt(6));
      plan.consume(client, id);
      t += 2;
    }
    return t;
  }

  int fluidsAndFire(GeneratorClient client, int tick) {
    int t = tick;
    int dx = 2 + random.nextInt(2), dz = random.nextInt(5) - 2;
    switch (random.nextInt(6)) {
      case 0: // water and lava meet
        plan.at(t, "pset" + plan.p(client) + " " + dx + " 0 " + dz + " 8 0");
        plan.at(t + 3, "pset" + plan.p(client) + " " + (dx + 2) + " 0 " + dz + " 10 0");
        return t + 30;
      case 1: // buckets
        t = plan.hold(client, t, random.nextBoolean() ? 326 : 327);
        plan.at(t, "place" + plan.p(client) + " " + dx + " -1 " + dz + " 1");
        t = plan.hold(client, t + 10, 325);
        plan.at(t, "look" + plan.p(client) + " 0 70 1");
        plan.at(t + 1, "use-air" + plan.p(client));
        return t + 3;
      case 2: // flint and steel on a burnable patch
        for (int i = 0; i < 3; i++)
          plan.at(t, "pset" + plan.p(client) + " " + (dx + i) + " 0 " + dz + " "
              + new int[] {5, 17, 35, 18, 47}[random.nextInt(5)] + " 0");
        t = plan.hold(client, t + 1, 259);
        plan.at(t, "place" + plan.p(client) + " " + dx + " 0 " + dz + " 1");
        return t + 40;
      case 3: // TNT, lit by fire or flint
        plan.at(t, "pset" + plan.p(client) + " " + (dx + 1) + " 0 " + dz + " 46 0");
        if (random.nextBoolean())
          plan.at(t, "pset" + plan.p(client) + " " + (dx + 1) + " 0 " + (dz + 1) + " 46 0");
        if (random.nextBoolean()) {
          plan.at(t + 1, "pset" + plan.p(client) + " " + (dx + 1) + " 1 " + dz + " 51 0");
        } else {
          t = plan.hold(client, t + 1, 259);
          plan.at(t, "place" + plan.p(client) + " " + (dx + 1) + " 0 " + dz + " 1");
        }
        return t + 50;
      case 4: // netherrack fire, ice and snow by a torch
        plan.at(t, "pset" + plan.p(client) + " " + dx + " -1 " + dz + " 87 0");
        plan.at(t, "pset" + plan.p(client) + " " + dx + " 0 " + dz + " 51 0");
        plan.at(t, "pset" + plan.p(client) + " " + (dx + 1) + " -1 " + dz + " 79 0");
        plan.at(t, "pset" + plan.p(client) + " " + (dx + 1) + " 0 " + dz + " 78 " + random.nextInt(8));
        plan.at(t, "pset" + plan.p(client) + " " + (dx + 1) + " 0 " + (dz + 1) + " 50 5");
        return t + 10;
      default: // sand and gravel over a gap
        plan.at(t, "pset" + plan.p(client) + " " + dx + " -1 " + dz + " 0 0");
        plan.at(t, "pset" + plan.p(client) + " " + dx + " -2 " + dz + " 0 0");
        plan.at(t + 1, "pset" + plan.p(client) + " " + dx + " 1 " + dz + " " + (12 + random.nextInt(2)) + " 0");
        plan.at(t + 1, "pset" + plan.p(client) + " " + dx + " 2 " + dz + " " + (12 + random.nextInt(2)) + " 0");
        return t + 20;
    }
  }

  int farming(GeneratorClient client, int tick) {
    int dx = 1 + random.nextInt(2), dz = random.nextInt(3) - 1;
    int t = plan.hold(client, tick, 290);
    plan.at(t, "pset" + plan.p(client) + " " + dx + " -1 " + dz + " " + (random.nextBoolean() ? 2 : 3) + " 0");
    plan.at(t + 1, "place" + plan.p(client) + " " + dx + " -1 " + dz + " 1");
    t = plan.hold(client, t + 2, 295);
    plan.at(t, "place" + plan.p(client) + " " + dx + " -1 " + dz + " 1");
    plan.consume(client, 295);
    t = plan.hold(client, t + 1, 351);
    for (int i = 0; i < 1 + random.nextInt(3); i++)
      plan.at(t + i, "place" + plan.p(client) + " " + dx + " 0 " + dz + " 1");
    plan.consume(client, 351);
    t += 4;
    int[][] plants = {{6, random.nextInt(3)}, {39, 0}, {40, 0}, {37, 0}, {38, 0}, {81, 0}, {83, 0}, {59, 0},
        {31, 1}, {32, 0}, {86, 0}};
    int[] plant = plants[random.nextInt(plants.length)];
    int ground = plant[0] == 81 || plant[0] == 83 ? 12 : plant[0] == 59 ? 60 : plant[0] == 32 ? 12 : 2;
    plan.at(t, "pset" + plan.p(client) + " " + (dx + 1) + " -1 " + dz + " " + ground + " 0");
    if (plant[0] == 83)
      plan.at(t, "pset" + plan.p(client) + " " + (dx + 2) + " -1 " + dz + " 9 0");
    plan.at(t + 1, "pset" + plan.p(client) + " " + (dx + 1) + " 0 " + dz + " " + plant[0] + " " + plant[1]);
    plan.at(t + 2, "place" + plan.p(client) + " " + (dx + 1) + " 0 " + dz + " 1");
    return t + 4;
  }
}
