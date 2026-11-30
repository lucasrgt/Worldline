/** Script episodes about the world: walking surfaces, fluids, climbing, mining, placing, the portal and terrain. */
final class ClientstepBlockEpisodes {
  private static final int A = ClientstepTimeline.A;
  private final ClientstepTimeline t;

  ClientstepBlockEpisodes(ClientstepTimeline timeline) {
    t = timeline;
  }

  void walk(String floor, int length) {
    t.arena(floor, 0F, 0F);
    if (floor.startsWith("30:") || floor.startsWith("26:") || floor.startsWith("70:") || floor.startsWith("72:")) {
      t.op(t.tick, "fill -5 " + (A - 1) + " -5 5 " + (A - 1) + " 5 1 0");
      t.op(t.tick, "fill -1 " + A + " 1 1 " + A + " 4 " + floor.replace(':', ' '));
    }
    t.wander(length);
  }

  /** 0 still water, 1 flowing water, 2 still lava, 3 flowing lava, 4 deep water, 5 water fall. */
  void fluid(int kind) {
    t.arena("1:0", 0F, 10F);
    int id = kind == 2 || kind == 3 ? 11 : 9;
    if (kind == 1 || kind == 3)
      t.op(t.tick, "set 0 " + A + " 3 " + (id - 1) + " 0");
    else if (kind == 4)
      t.op(t.tick, "fill -2 " + (A - 4) + " 1 2 " + (A - 1) + " 5 9 0");
    else if (kind == 5)
      t.op(t.tick, "set 0 " + (A + 3) + " 2 8 0");
    else
      t.op(t.tick, "fill -2 " + (A - 2) + " 1 2 " + (A - 1) + " 5 " + id + " 0");
    t.pass(5);
    t.press("forward", 8 + t.random.nextInt(10));
    t.wander(90);
  }

  /** 0 ladder, 1 cobweb corridor, 2 soul sand with ice. */
  void climb(int kind) {
    t.arena("1:0", 0F, 0F);
    if (kind == 0) {
      t.op(t.tick, "fill -1 " + A + " 2 1 " + (A + 6) + " 2 1 0");
      t.op(t.tick, "fill 0 " + A + " 1 0 " + (A + 5) + " 1 65 2");
    } else if (kind == 1) {
      t.op(t.tick, "fill 0 " + A + " 1 0 " + (A + 1) + " 5 30 0");
    } else {
      t.op(t.tick, "fill -1 " + (A - 1) + " 1 1 " + (A - 1) + " 3 88 0");
      t.op(t.tick, "fill -1 " + (A - 1) + " 4 1 " + (A - 1) + " 6 79 0");
    }
    t.hold("forward");
    if (t.random.nextBoolean())
      t.hold("jump");
    t.pass(40 + t.random.nextInt(40));
    t.release();
    t.wander(30);
  }

  void mine(String spec, int tier) {
    String[] part = spec.split(":");
    int kind = "psaw".indexOf(part[2]);
    int tool = part[2].equals("h") ? (tier > 0 ? 359 : 0)
        : kind < 0 ? 0 : ClientstepScriptCatalog.TOOLS[tier][kind];
    t.arena("1:0", 0F, 25F);
    t.op(t.tick, "set 0 " + A + " 1 1 0");
    t.op(t.tick, "set 0 " + (A + 1) + " 2 1 0");
    t.op(t.tick, "set 0 " + A + " 2 " + part[0] + " " + part[1]);
    if (part[0].equals("65") || part[0].equals("69") || part[0].equals("77") || part[0].equals("76")
        || part[0].equals("50"))
      t.op(t.tick, "set 0 " + A + " 3 1 0");
    t.give(0, tool, tool == 0 ? 0 : 1);
    t.op(t.tick, "tp 0.5 " + A + " 0.5");
    t.pass(2);
    int press = 10 + t.random.nextInt(60);
    t.mouse(0, press);
    t.pass(3);
    t.press("forward", 12);
    t.pass(10);
  }

  void place(String spec) {
    String[] part = spec.split(":");
    t.arena("2:0", 0F, 60F);
    switch (part[2]) {
      case "wall":
        t.op(t.tick, "fill -1 " + A + " 2 1 " + (A + 2) + " 2 1 0");
        t.op(t.tick, "look 0 20");
        break;
      case "sand":
        t.op(t.tick, "set 0 " + (A - 1) + " 1 12 0");
        break;
      case "farmland":
        t.op(t.tick, "set 0 " + (A - 1) + " 1 60 0");
        break;
      case "water":
        t.op(t.tick, "fill -1 " + (A - 1) + " 1 1 " + (A - 1) + " 3 9 0");
        break;
      case "rail":
        t.op(t.tick, "fill 0 " + A + " 1 0 " + A + " 6 66 0");
        t.op(t.tick, "look 0 55");
        break;
      case "cane":
        t.op(t.tick, "set 0 " + (A - 1) + " 1 12 0");
        t.op(t.tick, "set 1 " + (A - 1) + " 1 9 0");
        break;
      case "sapling":
        t.op(t.tick, "set 0 " + A + " 1 6 0");
        t.op(t.tick, "look 0 45");
        break;
      case "jukebox":
        t.op(t.tick, "set 0 " + A + " 1 84 0");
        t.op(t.tick, "look 0 45");
        break;
      case "arrows":
        t.give(1, 262, 16);
        t.op(t.tick, "look 0 -10");
        break;
      default:
        break;
    }
    t.give(0, Integer.parseInt(part[0]), part[0].equals("2256") ? 1 : 8, Integer.parseInt(part[1]));
    t.pass(2);
    t.click(1);
    t.pass(4);
    if (t.random.nextBoolean())
      t.click(1);
    if (part[0].equals("323"))
      t.op(t.tick + 2, "button 0"); // the sign editor's Done
    t.pass(4);
    t.op(t.tick, "respawn"); // closes a container a second click opened
    t.pass(4);
    t.click(0);
    t.pass(20);
  }

  /** Builds an obsidian frame, lights it with flint and steel, walks in and waits for the Nether. */
  void portal() {
    t.arena("1:0", 0F, 0F);
    t.op(t.tick, "fill -1 " + (A - 1) + " 3 2 " + (A + 3) + " 3 49 0");
    t.op(t.tick, "fill 0 " + A + " 3 1 " + (A + 2) + " 3 0 0");
    t.op(t.tick, "tp 0.5 " + A + " 1.5");
    t.op(t.tick, "look 0 45");
    t.give(0, 259, 1);
    t.pass(2);
    t.click(1);
    t.pass(5);
    t.op(t.tick, "look 0 0");
    t.press("forward", 6);
    t.pass(200);
    t.wander(100);
    t.pass(Math.max(0, t.limit - t.tick - 2));
  }

  /** Walks across generated terrain: forward with jumps (and swimming), turning now and then. */
  void explore() {
    t.hold("forward");
    while (t.room(40)) {
      t.press("jump", 2 + t.random.nextInt(6));
      t.pass(t.random.nextInt(30));
      if (t.random.nextInt(4) == 0)
        t.op(t.tick, "turn " + (t.random.nextInt(601) - 300) + " 0");
    }
    t.release();
  }
}
