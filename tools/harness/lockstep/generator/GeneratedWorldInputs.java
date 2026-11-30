import java.util.Random;

/** World inputs of a generated script: blocks with valid metadata, fluids, entities, items, anchor use. */
final class GeneratedWorldInputs {
  static final String[] MOBS = {"Creeper", "Skeleton", "Spider", "Giant", "Zombie", "Slime", "Ghast",
      "PigZombie", "Pig", "Sheep", "Cow", "Chicken", "Squid", "Wolf", "Monster", "Mob"};
  private static final String[] ENTITIES = {"Arrow", "Snowball", "PrimedTnt", "Minecart", "Boat"};
  /** Highest valid metadata per block id 0..96 for world "set" inputs. */
  private static final int[] META = {0, 0, 0, 0, 0, 0, 15, 0, 15, 15, 15, 15, 0, 0, 0, 0, 0, 2, 15, 0, 0, 0, 0, 5,
      0, 0, 15, 15, 15, 13, 0, 2, 0, 13, 13, 15, 0, 0, 0, 0, 0, 0, 0, 3, 3, 0, 0, 0, 0, 0, 5, 15, 0, 3, 5, 15, 0, 0,
      0, 7, 7, 5, 5, 15, 15, 5, 9, 3, 5, 14, 1, 15, 1, 0, 0, 5, 5, 12, 7, 0, 0, 15, 15, 0, 0, 0, 3, 0, 0, 0, 2, 3,
      5, 15, 15, 0, 7};

  private final GeneratorPlan plan;
  private final Random random;

  GeneratedWorldInputs(GeneratorPlan plan) {
    this.plan = plan;
    random = plan.random;
  }

  void world(int tick) {
    int count = random.nextInt(10) < 4 ? 1 : random.nextInt(10) == 0 ? 2 : 0;
    for (int n = 0; n < count; n++) {
      boolean hell = plan.nether && random.nextInt(4) == 0;
      String at = (random.nextInt(25) - 12) + " "
          + (hell ? Integer.toString(30 + random.nextInt(70)) : "~" + (random.nextInt(4) - 2)) + " "
          + (random.nextInt(25) - 12);
      String suffix = hell ? " dim=-1" : "";
      int op = random.nextInt(100);
      if (op < 45) {
        int id = random.nextInt(97);
        plan.at(tick, "set " + at + " " + id + " " + meta(id) + suffix);
      } else if (op < 55) {
        plan.at(tick, "fluid " + at + " " + (random.nextBoolean() ? "water" : "lava") + suffix);
      } else if (op < 67) {
        String name = random.nextInt(5) == 0 ? ENTITIES[random.nextInt(ENTITIES.length)]
            : MOBS[random.nextInt(MOBS.length)];
        plan.at(tick, "spawn " + at + " " + name + " " + random.nextInt(360) + suffix);
      } else if (op < 77) {
        int id = random.nextInt(3) == 0 ? 1 + random.nextInt(96) : 256 + random.nextInt(104);
        if (random.nextInt(20) == 0)
          id = 2256 + random.nextInt(2);
        plan.at(tick, "item " + at + " " + id + " " + (1 + random.nextInt(8)) + " " + random.nextInt(4) + suffix);
      } else if (!hell && op < 87) {
        int item = random.nextInt(3) == 0 ? 1 + random.nextInt(96) : 256 + random.nextInt(104);
        plan.at(tick, "use " + at + " " + random.nextInt(6) + " " + item + " " + (1 + random.nextInt(4)) + " "
            + random.nextInt(16));
      } else if (!hell && op < 93) {
        plan.at(tick, "ignite " + at + " " + random.nextInt(6));
      } else if (!hell) {
        plan.at(tick, "break " + at);
      }
    }
  }

  /**
   * A metadata value the block accepts. Directional blocks index arrays with their low bits, so an
   * invalid facing (a piston facing 6, say) throws inside the game, as it would on a real server.
   */
  private int meta(int id) {
    switch (id) {
      case 29: case 33: case 34: return random.nextInt(6) | random.nextInt(2) * 8;
      case 27: case 28: return random.nextInt(6) | random.nextInt(2) * 8;
      case 69: return 1 + random.nextInt(6) | random.nextInt(2) * 8;
      case 77: return 1 + random.nextInt(4) | random.nextInt(2) * 8;
      case 50: case 75: case 76: return 1 + random.nextInt(5);
      case 23: case 54: case 61: case 62: case 65: case 68: return 2 + random.nextInt(4);
      case 53: case 67: return random.nextInt(4);
      case 66: return random.nextInt(10);
      default: return random.nextInt(META[id] + 1);
    }
  }
}
