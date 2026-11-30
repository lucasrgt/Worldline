import java.util.Random;

/** Client redstone activities: a lever-driven line of parts, and a lever and a button. */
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

  /** A lever placed on a wall face and a button set beside it, each pressed a few times. */
  int switches(GeneratorClient client, int tick) {
    plan.at(tick, "pset" + plan.p(client) + " 2 0 0 1 0");
    plan.at(tick, "pset" + plan.p(client) + " 2 1 0 1 0");
    plan.at(tick, "pset" + plan.p(client) + " 1 1 0 77 " + (1 + random.nextInt(4)));
    plan.at(tick, "pset" + plan.p(client) + " 1 -1 0 55 0");
    int t = plan.hold(client, tick + 1, 69);
    plan.at(t, "place" + plan.p(client) + " 2 0 0 4");
    plan.consume(client, 69);
    for (int press = 0; press < 2 + random.nextInt(3); press++) {
      t += 3 + random.nextInt(25);
      plan.at(t, "place" + plan.p(client) + " 1 " + (press % 2) + " 0 " + random.nextInt(6));
    }
    return t + 1;
  }
}
