import java.util.Random;

/** Client movement activities: walks, hazards, vehicles, beds, reconnects and the portal trip. */
final class GeneratedMovement {
  private final GeneratorPlan plan;
  private final Random random;

  GeneratedMovement(GeneratorPlan plan) {
    this.plan = plan;
    random = plan.random;
  }

  int walk(GeneratorClient client, int tick) {
    int steps = 4 + random.nextInt(20);
    int direction = random.nextInt(4);
    if (Math.abs(client.x) > 14 || Math.abs(client.z) > 14)
      direction = Math.abs(client.x) > Math.abs(client.z) ? (client.x > 0 ? 1 : 0) : (client.z > 0 ? 3 : 2);
    double dx = direction == 0 ? 0.2 : direction == 1 ? -0.2 : 0,
        dz = direction == 2 ? 0.2 : direction == 3 ? -0.2 : 0;
    int yaw = new int[] {270, 90, 0, 180}[direction];
    for (int step = 0; step < steps; step++) {
      int t = tick + step;
      if (random.nextInt(12) == 0)
        plan.at(t, "move" + plan.p(client) + " 0 0.42 0 0");
      else if (step == 0 || random.nextInt(6) == 0)
        plan.at(t, "movelook" + plan.p(client) + " " + dx + " 0 " + dz + " " + yaw + " " + random.nextInt(60) + " 1");
      else
        plan.at(t, "move" + plan.p(client) + " " + dx + " 0 " + dz + " 1");
    }
    client.x += (int) Math.round(dx * steps);
    client.z += (int) Math.round(dz * steps);
    if (random.nextInt(5) == 0)
      plan.at(tick + steps, "sneak" + plan.p(client) + " " + random.nextInt(2));
    return tick + steps;
  }

  int hazard(GeneratorClient client, int tick) {
    switch (random.nextInt(5)) {
      case 0: // fall into a pit
        for (int dy = 1; dy <= 4 + random.nextInt(6); dy++)
          plan.at(tick, "pset" + plan.p(client) + " 0 " + (-dy) + " 0 0 0");
        return tick + 20;
      case 1: // drown
        plan.at(tick, "pset" + plan.p(client) + " 0 0 0 9 0");
        plan.at(tick, "pset" + plan.p(client) + " 0 1 0 9 0");
        return tick + 30;
      case 2: // burn
        plan.at(tick, "pset" + plan.p(client) + " 0 0 0 " + (random.nextBoolean() ? 11 : 51) + " 0");
        return tick + 20;
      case 3: // cactus and a creeper
        plan.at(tick, "pset" + plan.p(client) + " 1 0 0 81 0");
        plan.at(tick, "pspawn" + plan.p(client) + " -2 0 0 Creeper 0");
        return tick + 40;
      default: // jump and fall
        plan.at(tick, "move" + plan.p(client) + " 0 1.2 0 0");
        plan.at(tick + 1, "move" + plan.p(client) + " 0 1.2 0 0");
        return tick + 12;
    }
  }

  int vehicle(GeneratorClient client, int tick) {
    int t = tick;
    if (random.nextBoolean()) { // rail and minecart
      t = plan.hold(client, t, 66);
      plan.at(t, "place" + plan.p(client) + " 1 -1 0 1");
      plan.at(t, "place" + plan.p(client) + " 2 -1 0 1");
      t = plan.hold(client, t + 1, 328);
      plan.at(t, "place" + plan.p(client) + " 1 0 0 1");
      plan.consume(client, 328);
    } else { // a pool and a boat
      for (int x = 1; x <= 3; x++)
        for (int z = -1; z <= 1; z++)
          plan.at(t, "pset" + plan.p(client) + " " + x + " -1 " + z + " 9 0");
      t = plan.hold(client, t + 1, 333);
      plan.at(t, "look" + plan.p(client) + " 270 60 1");
      plan.at(t + 1, "use-air" + plan.p(client));
      plan.consume(client, 333);
      t += 1;
    }
    String vehicle = random.nextBoolean() ? "Minecart" : "Boat";
    plan.at(t + 2, "interact" + plan.p(client) + " " + vehicle);
    for (int i = 0; i < 3 + random.nextInt(8); i++)
      plan.at(t + 3 + i, "steer" + plan.p(client) + " " + (random.nextInt(3) - 1) * 0.1 + " "
          + (random.nextInt(3) - 1) * 0.1 + " " + random.nextInt(360) + " 0");
    plan.at(t + 14, "interact" + plan.p(client) + " " + vehicle);
    plan.at(t + 16, "attack" + plan.p(client) + " " + vehicle);
    return t + 18;
  }

  int sleep(GeneratorClient client, int tick) {
    int t = tick;
    if (client.op && plan.night == 0) {
      plan.at(t, "chat" + plan.p(client) + " /time set 14000");
      plan.night = 1;
      t++;
    }
    t = plan.look(client, t, random.nextInt(4) * 90, 30);
    t = plan.hold(client, t, 355);
    plan.at(t, "place" + plan.p(client) + " 0 -1 -2 1");
    plan.at(t + 2, "place" + plan.p(client) + " 0 0 -2 1");
    plan.consume(client, 355);
    plan.at(t + 10 + random.nextInt(30), "wake" + plan.p(client));
    return t + 45;
  }

  /** Logout and later re-login under the same name (player data read back from its file). */
  int reconnect(GeneratorClient client, int tick) {
    if (plan.clients.size() >= 6 || random.nextInt(3) != 0)
      return walk(client, tick);
    plan.at(tick, "logout" + plan.p(client));
    client.online = false;
    GeneratorClient again = new GeneratorClient(plan.clients.size() + 1, client.name, client.op);
    plan.clients.add(again);
    int back = tick + 5 + random.nextInt(20);
    plan.at(back, "login " + again.index + " " + again.name + " " + (again.op ? 1 : 0));
    System.arraycopy(client.inventory, 0, again.inventory, 0, 36);
    again.free = back + 6;
    again.from = back;
    again.x = client.x;
    again.z = client.z;
    return tick + 1;
  }

  /** Builds an obsidian portal around the client and lights it after timeUntilPortal ran out. */
  int portal(GeneratorClient client, int tick) {
    int[][] frame = {{0, -1, 0}, {0, -1, 1}, {0, 3, 0}, {0, 3, 1}, {0, 0, -1}, {0, 1, -1}, {0, 2, -1}, {0, 0, 2},
        {0, 1, 2}, {0, 2, 2}};
    for (int[] cell : frame)
      plan.at(tick, "pset" + plan.p(client) + " " + cell[0] + " " + cell[1] + " " + cell[2] + " 49 0");
    for (int[] cell : new int[][] {{0, 0, 1}, {0, 1, 1}, {0, 2, 1}, {0, 1, 0}, {0, 2, 0}})
      plan.at(tick, "pset" + plan.p(client) + " " + cell[0] + " " + cell[1] + " " + cell[2] + " 0 0");
    plan.at(tick + 2, "pset" + plan.p(client) + " 0 0 0 51 0");
    client.portal = true;
    client.dimension = -1;
    return tick + 95;
  }

  /** Sloped and curved powered/detector rail track with riding, furnace or storage carts. */
  int railTrack(GeneratorClient client, int tick) {
    String p = plan.p(client);
    for (int dx = 1; dx <= 5; dx++)
      for (int dz = -1; dz <= 1; dz++) {
        plan.at(tick, "pset" + p + " " + dx + " -1 " + dz + " 1 0");
        plan.at(tick, "pset" + p + " " + dx + " 0 " + dz + " 0 0");
      }
    plan.at(tick, "pset" + p + " 1 0 -1 1 0");
    plan.at(tick, "pset" + p + " 5 0 0 1 0");
    plan.at(tick + 1, "pset" + p + " 2 0 -1 27 9");
    plan.at(tick + 1, "pset" + p + " 3 0 -1 28 1");
    plan.at(tick + 1, "pset" + p + " 4 0 -1 66 0");
    plan.at(tick + 1, "pset" + p + " 4 0 0 66 0");
    plan.at(tick + 1, "pset" + p + " 4 0 1 66 0");
    plan.at(tick + 1, "pset" + p + " 3 0 1 66 0");
    plan.at(tick + 1, "pset" + p + " 2 0 1 66 0");
    plan.at(tick + 1, "pset" + p + " 2 0 0 66 0");
    plan.at(tick + 1, "pset" + p + " 5 1 0 66 0");
    int cart = new int[] {328, 342, 343}[random.nextInt(3)];
    plan.at(tick + 2, "slot" + p + " 0");
    plan.at(tick + 3, "drop" + p);
    client.inventory[0] = null;
    plan.at(tick + 4, "pitem" + p + " 0 0 0 " + cart + " 1 0");
    plan.at(tick + 16, "place" + p + " 2 0 -1 1");
    plan.at(tick + 18, "interact" + p + " Minecart");
    for (int i = 0; i < 6; i++)
      plan.at(tick + 20 + i, "steer" + p + " 0.2 0 270 0");
    plan.at(tick + 28, "interact" + p + " Minecart");
    return tick + 32;
  }

  /** Water pool with a steered boat crash and a fishing cast into the water. */
  int boatAndFish(GeneratorClient client, int tick) {
    String p = plan.p(client);
    for (int dx = 1; dx <= 5; dx++)
      for (int dz = -2; dz <= 2; dz++) {
        plan.at(tick, "pset" + p + " " + dx + " -1 " + dz + " 9 0");
        plan.at(tick, "pset" + p + " " + dx + " 0 " + dz + " 0 0");
      }
    plan.at(tick, "pset" + p + " 6 0 0 1 0");
    plan.at(tick, "pset" + p + " 4 0 1 78 0");
    int t = plan.hold(client, tick + 1, 333);
    plan.at(t, "look" + p + " 270 55 1");
    plan.at(t + 1, "use-air" + p);
    plan.consume(client, 333);
    plan.at(t + 3, "interact" + p + " Boat");
    for (int i = 0; i < 10; i++)
      plan.at(t + 4 + i, "steer" + p + " 0.35 0 270 0");
    t = plan.hold(client, t + 16, 346);
    plan.at(t, "look" + p + " 270 35 1");
    plan.at(t + 1, "use-air" + p);
    plan.at(t + 26, "use-air" + p);
    return t + 28;
  }
}
