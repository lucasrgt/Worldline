import java.util.Random;

/** Client mob activities: spawned targets attacked, and mobs interacted with a matching item. */
final class GeneratedMobs {
  private final GeneratorPlan plan;
  private final Random random;

  GeneratedMobs(GeneratorPlan plan) {
    this.plan = plan;
    random = plan.random;
  }

  int combat(GeneratorClient client, int tick) {
    String mob = GeneratedWorldInputs.MOBS[random.nextInt(GeneratedWorldInputs.MOBS.length - 2)];
    if (client.dimension == -1)
      mob = random.nextBoolean() ? "PigZombie" : "Ghast";
    int t = plan.hold(client, tick, random.nextInt(4) == 0 ? 278 : 276);
    if (random.nextInt(3) != 0)
      plan.at(t, "pspawn" + plan.p(client) + " " + (2 + random.nextInt(2)) + " 0 " + (random.nextInt(3) - 1) + " "
          + mob + " " + random.nextInt(360));
    String target = random.nextInt(4) == 0 ? "any" : random.nextInt(5) == 0 ? "Player" : mob;
    for (int hit = 0; hit < 1 + random.nextInt(6); hit++) {
      t += 1 + random.nextInt(12);
      plan.at(t, "swing" + plan.p(client));
      plan.at(t, "attack" + plan.p(client) + " " + target);
    }
    return t;
  }

  int interactMob(GeneratorClient client, int tick) {
    String[][] pairs = {{"Sheep", "359"}, {"Cow", "325"}, {"Wolf", "352"}, {"Pig", "329"}, {"Sheep", "351"},
        {"Chicken", "295"}, {"Creeper", "259"}, {"Slime", "276"}};
    String[] pair = pairs[random.nextInt(pairs.length)];
    int t = plan.hold(client, tick, Integer.parseInt(pair[1]));
    plan.at(t, "pspawn" + plan.p(client) + " 1 0 1 " + pair[0] + " " + random.nextInt(360));
    for (int i = 0; i < 1 + random.nextInt(4); i++)
      plan.at(t + 2 + i * 3, "interact" + plan.p(client) + " " + pair[0]);
    if (pair[0].equals("Pig") && random.nextBoolean()) {
      plan.at(t + 20, "steer" + plan.p(client) + " 0.1 0 0 0");
      plan.at(t + 22, "interact" + plan.p(client) + " Pig");
    }
    return t + 25;
  }
}
