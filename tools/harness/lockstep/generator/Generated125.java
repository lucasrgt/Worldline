import java.util.Random;

/**
 * Minecraft 1.2.5 world and client activities for lockstep-script 4 generation: Anvil y&gt;128
 * placement, 1.2.5 blocks 97..124, 1.2.5 mobs, hunger/sprinting/food, XP and enchanting tables,
 * brewing stands and drinkable/splash potions, charged bow draw/release and /gamemode toggling.
 */
final class Generated125 {
  private static final String[] MOBS_125 = {"Enderman", "CaveSpider", "Silverfish", "Blaze", "LavaSlime",
      "MushroomCow", "SnowMan", "Ozelot", "VillagerGolem", "Villager"};
  private static final String[] ENTITIES_125 = {"XPOrb", "ThrownEnderpearl", "EyeOfEnderSignal", "ThrownExpBottle"};
  /** Block ids 97..124 with highest valid metadata (excluding 119 end portal to avoid random dim jumps). */
  private static final int[][] BLOCKS_125 = {{97, 2}, {98, 3}, {99, 10}, {100, 10}, {101, 0}, {102, 0}, {103, 0},
      {104, 7}, {105, 7}, {106, 15}, {107, 7}, {108, 3}, {109, 3}, {110, 0}, {111, 0}, {112, 0}, {113, 0},
      {114, 3}, {115, 3}, {116, 0}, {117, 7}, {118, 3}, {120, 7}, {121, 0}, {122, 0}, {123, 0}, {124, 0}};
  /** 1.2.5 item ids and representative damage values (potions, foods, spawn eggs, brewing, end). */
  private static final int[][] ITEMS_125 = {{360, 0}, {361, 0}, {362, 0}, {363, 0}, {364, 0}, {365, 0}, {366, 0},
      {367, 0}, {368, 0}, {369, 0}, {370, 0}, {371, 0}, {372, 0}, {373, 0}, {373, 8193}, {373, 8194},
      {373, 8195}, {373, 8201}, {373, 16388}, {373, 16396}, {374, 0}, {375, 0}, {376, 0}, {377, 0}, {378, 0},
      {379, 0}, {380, 0}, {381, 0}, {382, 0}, {383, 90}, {383, 120}, {384, 0}, {385, 0}};

  private final GeneratorPlan plan;
  private final Random random;

  Generated125(GeneratorPlan plan) {
    this.plan = plan;
    random = plan.random;
  }

  /** Emits extra 1.2.5 world inputs: new blocks, 1.2.5 mobs/entities, Anvil y&gt;128 writes and items. */
  void world(int tick) {
    if (random.nextInt(3) != 0)
      return;
    int dim = 0;
    if (plan.nether && random.nextInt(5) == 0)
      dim = -1;
    int dx = random.nextInt(25) - 12, dz = random.nextInt(25) - 12;
    String y = dim == -1 ? Integer.toString(30 + random.nextInt(70))
        : random.nextInt(6) == 0 ? Integer.toString(135 + random.nextInt(60)) : "~" + (random.nextInt(4) - 2);
    String at = dx + " " + y + " " + dz;
    String suffix = dim == -1 ? " dim=-1" : "";
    int op = random.nextInt(100);
    if (op < 40) {
      int[] entry = BLOCKS_125[random.nextInt(BLOCKS_125.length)];
      int meta = entry[1] == 0 ? 0 : random.nextInt(entry[1] + 1);
      plan.at(tick, "set " + at + " " + entry[0] + " " + meta + suffix);
    } else if (op < 70) {
      String name = random.nextInt(4) == 0 ? ENTITIES_125[random.nextInt(ENTITIES_125.length)]
          : MOBS_125[random.nextInt(MOBS_125.length)];
      plan.at(tick, "spawn " + at + " " + name + " " + random.nextInt(360) + suffix);
    } else {
      int[] item = ITEMS_125[random.nextInt(ITEMS_125.length)];
      plan.at(tick, "item " + at + " " + item[0] + " " + (1 + random.nextInt(4)) + " " + item[1] + suffix);
    }
  }

  /** Dispatches one 1.2.5-specific client activity and returns its last tick. */
  int activity(GeneratorClient client, int tick) {
    switch (random.nextInt(7)) {
      case 0:
        return sprintAndEat(client, tick);
      case 1:
        return enchant(client, tick);
      case 2:
        return brewAndPotion(client, tick);
      case 3:
        return chargedBow(client, tick);
      case 4:
        return mobs125(client, tick);
      case 5:
        return anvilHighAndBlocks(client, tick);
      default:
        return gamemodeAndXp(client, tick);
    }
  }

  /** Sprints and jumps to burn exhaustion, then drinks a potion or eats golden apple / bread. */
  private int sprintAndEat(GeneratorClient client, int tick) {
    int t = tick;
    plan.at(t++, "sprint" + plan.p(client) + " 1");
    for (int step = 0; step < 8; step++)
      plan.at(t++, "move" + plan.p(client) + " 0.25 " + (step % 2 == 0 ? "0.42" : "0") + " 0 "
          + (step % 2 == 0 ? "0" : "1"));
    plan.at(t++, "sprint" + plan.p(client) + " 0");
    int item = random.nextBoolean() ? 322 : 373;
    int damage = item == 373 ? (random.nextBoolean() ? 8194 : 8193) : 0;
    plan.at(t, "slot" + plan.p(client) + " 0");
    plan.at(t + 1, "drop" + plan.p(client));
    client.inventory[0] = null;
    plan.at(t + 2, "pitem" + plan.p(client) + " 0 0 0 " + item + " 1 " + damage);
    plan.at(t + 15, "use-air" + plan.p(client));
    return t + 50;
  }

  /** Places an enchanting table with bookshelves, grants XP and sends Packet108EnchantItem. */
  private int enchant(GeneratorClient client, int tick) {
    int t = tick;
    if (client.op)
      plan.at(t++, "chat" + plan.p(client) + " /xp " + client.name + " 600");
    plan.at(t, "pset" + plan.p(client) + " 2 0 0 116 0");
    plan.at(t, "pset" + plan.p(client) + " 4 0 -1 47 0");
    plan.at(t, "pset" + plan.p(client) + " 4 0 0 47 0");
    plan.at(t, "pset" + plan.p(client) + " 4 0 1 47 0");
    plan.at(t + 1, "place" + plan.p(client) + " 2 0 0 1");
    int sword = plan.slotOf(client, 276, 1);
    plan.at(t + 3, "click" + plan.p(client) + " " + sword + " 0 0");
    plan.at(t + 4, "click" + plan.p(client) + " 0 0 0");
    plan.at(t + 5, "enchant" + plan.p(client) + " " + random.nextInt(3));
    plan.at(t + 6, "click" + plan.p(client) + " 0 0 0");
    plan.at(t + 7, "click" + plan.p(client) + " " + sword + " 0 0");
    plan.at(t + 8, "close" + plan.p(client));
    return t + 10;
  }

  /** Opens a brewing stand, loads bottle + nether wart, and throws a splash potion. */
  private int brewAndPotion(GeneratorClient client, int tick) {
    int t = tick;
    plan.at(t, "pset" + plan.p(client) + " 2 0 1 117 0");
    plan.at(t, "slot" + plan.p(client) + " 0");
    plan.at(t + 1, "drop" + plan.p(client));
    client.inventory[0] = null;
    plan.at(t + 2, "pitem" + plan.p(client) + " 0 0 0 373 1 16396");
    plan.at(t + 14, "look" + plan.p(client) + " 90 25 1");
    plan.at(t + 15, "use-air" + plan.p(client));
    plan.at(t + 17, "place" + plan.p(client) + " 2 0 1 1");
    plan.at(t + 20, "close" + plan.p(client));
    return t + 22;
  }

  /** Draws a 1.2.5 bow with use-air and releases it with Packet14 status 5 (stop-use). */
  private int chargedBow(GeneratorClient client, int tick) {
    int t = plan.hold(client, tick, 261);
    t = plan.look(client, t, random.nextInt(360), -15 - random.nextInt(25));
    plan.at(t, "use-air" + plan.p(client));
    t += 12 + random.nextInt(14);
    plan.at(t, "stop-use" + plan.p(client));
    return t + 2;
  }

  /** Spawns and interacts with or attacks 1.2.5 mobs (Ozelot, MushroomCow, Villager, SnowMan, Golem). */
  private int mobs125(GeneratorClient client, int tick) {
    String mob = MOBS_125[random.nextInt(MOBS_125.length)];
    int t = plan.hold(client, tick, 276);
    plan.at(t, "pspawn" + plan.p(client) + " 2 0 0 " + mob + " " + random.nextInt(360));
    plan.at(t + 3, "interact" + plan.p(client) + " " + mob);
    plan.at(t + 6, "swing" + plan.p(client));
    plan.at(t + 6, "attack" + plan.p(client) + " " + mob);
    plan.at(t + 14, "attack" + plan.p(client) + " " + mob);
    return t + 18;
  }

  /** Places blocks above y=128 in Anvil sections and toggles fence gate / cauldron / redstone lamp. */
  private int anvilHighAndBlocks(GeneratorClient client, int tick) {
    int t = tick;
    int y = 140 + random.nextInt(50);
    plan.at(t, "set 0 " + y + " 0 98 0");
    plan.at(t + 1, "set 0 " + (y + 1) + " 0 123 0");
    plan.at(t + 2, "set 1 " + (y + 1) + " 0 76 5");
    plan.at(t + 3, "pset" + plan.p(client) + " 1 0 1 107 0");
    plan.at(t + 4, "place" + plan.p(client) + " 1 0 1 1");
    plan.at(t + 5, "pset" + plan.p(client) + " 1 0 -1 118 2");
    plan.at(t + 6, "place" + plan.p(client) + " 1 0 -1 1");
    return t + 8;
  }

  /** Tests 1.2.5 /gamemode 1, creative-slot, /xp and returning to survival mode. */
  private int gamemodeAndXp(GeneratorClient client, int tick) {
    int t = tick;
    if (!client.op)
      return t + 2;
    plan.at(t++, "chat" + plan.p(client) + " /xp " + client.name + " 120");
    plan.at(t++, "chat" + plan.p(client) + " /gamemode " + client.name + " 1");
    plan.at(t + 2, "creative-slot" + plan.p(client) + " 36 98 16 1");
    plan.at(t + 4, "abilities" + plan.p(client) + " 1 0 1 1");
    plan.at(t + 6, "chat" + plan.p(client) + " /gamemode " + client.name + " 0");
    return t + 8;
  }
}
