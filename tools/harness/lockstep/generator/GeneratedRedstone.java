import java.util.Random;

/** Client redstone activities: lever lines, switches, piston rigs and circuit clocks. */
final class GeneratedRedstone {
  private final GeneratorPlan plan;
  private final Random random;

  GeneratedRedstone(GeneratorPlan plan) {
    this.plan = plan;
    random = plan.random;
  }

  /** A line of redstone parts along one axis two cells beside the client, toggled by a lever. */
  int redstone(GeneratorClient client, int tick) {
    int axis = random.nextInt(4);
    int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    int ax = dirs[axis][0], az = dirs[axis][1], sx = az == 0 ? 0 : 2, sz = az == 0 ? 2 : 0;
    int t = tick;
    int[][] parts = new int[9][];
    parts[0] = new int[] {69, 5 + random.nextInt(2)};
    int length = 3 + random.nextInt(5);
    for (int i = 1; i < 9; i++) {
      int roll = random.nextInt(14);
      int[] facing = {5, 4, 3, 2};
      parts[i] = roll < 5 ? new int[] {55, 0} : roll < 7 ? new int[] {93, random.nextInt(16)}
          : roll == 7 ? new int[] {76, 5} : roll == 8 ? new int[] {random.nextBoolean() ? 33 : 29, facing[axis]}
          : roll == 9 ? new int[] {46, 0} : roll == 10 ? new int[] {25, 0}
          : roll == 11 ? new int[] {23, 2 + random.nextInt(4)}
          : roll == 12 ? new int[] {random.nextBoolean() ? 27 : 28, az == 0 ? 1 : 0}
          : new int[] {12 + random.nextInt(2), 0};
    }
    for (int i = 0; i <= length; i++) {
      int x = sx + ax * i, z = sz + az * i;
      plan.at(t, "pset" + plan.p(client) + " " + x + " -1 " + z + " 1 0");
      plan.at(t, "pset" + plan.p(client) + " " + x + " 0 " + z + " " + parts[i][0] + " " + parts[i][1]);
      if (parts[i][0] == 28 || parts[i][0] == 27)
        plan.at(t, "pset" + plan.p(client) + " " + x + " -1 " + z + " 4 0");
    }
    if (random.nextInt(3) == 0) { // a door at the end
      int x = sx + ax * (length + 1), z = sz + az * (length + 1), meta = random.nextInt(4);
      plan.at(t + 1, "pset" + plan.p(client) + " " + x + " 0 " + z + " 64 " + meta);
      plan.at(t + 1, "pset" + plan.p(client) + " " + x + " 1 " + z + " 64 " + (meta | 8));
    }
    t += 2;
    for (int toggle = 0; toggle < 2 + random.nextInt(3); toggle++) {
      plan.at(t, "place" + plan.p(client) + " " + sx + " 0 " + sz + " 1");
      t += 4 + random.nextInt(16);
    }
    if (random.nextInt(3) == 0) {
      int i = 1 + random.nextInt(length);
      plan.at(t, "place" + plan.p(client) + " " + (sx + ax * i) + " 0 " + (sz + az * i) + " 1");
      t += 2;
    }
    return t;
  }

  /** A lever and wall button placed on stone faces, pressed, expired and broken off support. */
  int switches(GeneratorClient client, int tick) {
    String p = plan.p(client);
    int face = 2 + random.nextInt(4);
    int ox = face == 4 ? 1 : face == 5 ? 3 : 2, oz = face == 2 ? -1 : face == 3 ? 1 : 0;
    plan.at(tick, "pset" + p + " 2 0 0 1 0");
    plan.at(tick, "pset" + p + " 2 1 0 1 0");
    plan.at(tick, "pset" + p + " " + ox + " 1 " + oz + " 0 0");
    plan.at(tick, "pset" + p + " " + ox + " 0 " + oz + " 0 0");
    plan.at(tick, "pset" + p + " 1 -1 0 55 0");
    int t = plan.hold(client, tick + 1, 69);
    plan.at(t, "place" + p + " 2 0 0 " + face);
    plan.consume(client, 69);
    plan.at(t + 1, "pset" + p + " " + ox + " 1 " + oz + " 77 " + (face == 5 ? 1 : face == 4 ? 2 : face == 3 ? 3 : 4));
    plan.at(t + 2, "place" + p + " " + ox + " 1 " + oz + " 1");
    plan.at(t + 3, "place" + p + " " + ox + " 1 " + oz + " 1"); // already pressed
    plan.at(t + 4, "place" + p + " " + ox + " 0 " + oz + " 1");
    plan.at(t + 25, "dig-start" + p + " " + ox + " 1 " + oz + " 1"); // left-click after release
    plan.at(t + 28, "pset" + p + " 2 1 0 0 0"); // drop button when support disappears
    return t + 30;
  }

  /** Normal and sticky pistons pushing blocks, fragile items, unpushables and a 1-tick pulse. */
  int pistons(GeneratorClient client, int tick) {
    String p = plan.p(client);
    int id = random.nextBoolean() ? 29 : 33;
    int t = plan.look(client, tick, random.nextInt(4) * 90, random.nextInt(3) * 45 - 45);
    t = plan.hold(client, t, id);
    plan.at(t, "pset" + p + " 2 -1 0 1 0");
    plan.at(t, "pset" + p + " 2 0 0 0 0");
    plan.at(t + 1, "place" + p + " 2 -1 0 1");
    plan.consume(client, id);
    int payload = new int[] {4, 50, 49, 54}[random.nextInt(4)];
    plan.at(t + 2, "pset" + p + " 1 0 0 " + payload + " 0");
    plan.at(t + 2, "pset" + p + " 3 0 0 69 5");
    plan.at(t + 3, "place" + p + " 3 0 0 1");
    plan.at(t + 4, "place" + p + " 3 0 0 1"); // short pulse
    plan.at(t + 8, "place" + p + " 3 0 0 1");
    plan.at(t + 14, "place" + p + " 3 0 0 1");
    return t + 18;
  }

  /** Redstone wire staircase, torch burnout loop, trapdoor and door powered by a lever. */
  int circuit(GeneratorClient client, int tick) {
    String p = plan.p(client);
    for (int dx = 1; dx <= 4; dx++)
      plan.at(tick, "pset" + p + " " + dx + " -1 1 1 0");
    plan.at(tick, "pset" + p + " 1 0 1 69 5");
    plan.at(tick, "pset" + p + " 2 0 1 55 0");
    plan.at(tick, "pset" + p + " 3 0 1 1 0");
    plan.at(tick, "pset" + p + " 3 1 1 55 0");
    plan.at(tick, "pset" + p + " 4 0 1 76 1"); // side redstone torch
    plan.at(tick, "pset" + p + " 4 1 1 1 0");
    plan.at(tick, "pset" + p + " 4 2 1 55 0");
    plan.at(tick, "pset" + p + " 2 0 2 96 " + random.nextInt(4));
    plan.at(tick, "pset" + p + " 3 0 2 71 0");
    plan.at(tick, "pset" + p + " 3 1 2 71 8");
    plan.at(tick + 2, "place" + p + " 1 0 1 1");
    plan.at(tick + 6, "place" + p + " 2 0 2 1");
    plan.at(tick + 10, "place" + p + " 1 0 1 1");
    return tick + 24;
  }
}
