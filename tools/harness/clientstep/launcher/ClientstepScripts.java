import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Generator of {@code client-script 1} input sequences. A script is a run of episodes; every
 * episode rebuilds a fixture arena in the air above the spawn point (so terrain never interferes),
 * resets the player into it, and then plays seeded random or systematic inputs through the real
 * keyboard and mouse queues. Held keys and buttons are released and screens closed before the
 * next episode.
 *
 * <p>Usage: {@code ClientstepScripts SEED TICKS OUT [THEME [RENDER]]}. THEME is {@code mixed} (default:
 * seeded random episodes of every kind), {@code walking-surfaces}, {@code fluids},
 * {@code mining-hand}, {@code mining-wood-tools}, {@code mining-stone-tools},
 * {@code mining-iron-tools}, {@code mining-gold-tools}, {@code mining-diamond-tools} (every block
 * type with that tier's matching tool), {@code placing} (every placeable item), {@code combat},
 * {@code gui}, {@code vehicles}, {@code beds}, {@code portal} or {@code exploring} (the only
 * theme on a generated world: a long walk across terrain). TICKS caps the script length.
 * RENDER is the script's {@code render} mode, {@code frames} by default.
 */
public final class ClientstepScripts {
  private static final int A = 24; // arena feet level above the spawn point
  /** Floors walked on: id:meta. */
  static final String[] SURFACES = {"1:0", "2:0", "3:0", "4:0", "5:0", "7:0", "12:0", "13:0", "17:0",
      "18:0", "19:0", "20:0", "24:0", "35:0", "35:14", "41:0", "42:0", "43:0", "44:0", "45:0", "47:0",
      "48:0", "49:0", "53:0", "57:0", "58:0", "60:0", "67:2", "78:0", "79:0", "80:0", "81:0", "82:0",
      "85:0", "86:0", "87:0", "88:0", "89:0", "91:0", "92:0", "96:0", "30:0", "26:0", "70:0", "72:0"};
  /** Blocks mined: id:meta:tool-kind (p pickaxe, s shovel, a axe, w sword, h shears, x none). */
  static final String[] MINEABLE = {"1:0:p", "2:0:s", "3:0:s", "4:0:p", "5:0:a", "7:0:p", "12:0:s",
      "13:0:s", "14:0:p", "15:0:p", "16:0:p", "17:0:a", "17:1:a", "18:0:h", "19:0:x", "20:0:p",
      "21:0:p", "22:0:p", "23:0:p", "24:0:p", "25:0:a", "30:0:w", "35:0:h", "35:5:h", "41:0:p",
      "42:0:p", "43:0:p", "45:0:p", "46:0:x", "47:0:a", "48:0:p", "49:0:p", "52:0:p", "53:0:a",
      "54:0:a", "56:0:p", "57:0:p", "58:0:a", "60:0:s", "61:0:p", "67:0:p", "73:0:p", "78:0:s",
      "79:0:p", "80:0:s", "81:0:x", "82:0:s", "84:0:a", "85:0:a", "86:0:a", "87:0:p", "88:0:s",
      "89:0:x", "91:0:a", "92:0:x", "50:5:x", "37:0:x", "38:0:x", "39:0:x", "6:0:x", "65:3:a",
      "66:0:p", "69:5:x", "70:1:p", "72:1:a", "76:5:x", "77:3:p", "83:0:x", "93:0:x", "96:0:a"};
  /** Mining themes, one per tool tier, in TOOLS order. */
  static final String[] TIERS = {"mining-hand", "mining-wood-tools", "mining-stone-tools",
      "mining-iron-tools", "mining-gold-tools", "mining-diamond-tools"};
  /** Tools per tier: pickaxe, shovel, axe, sword; tier 0 is the empty hand. */
  static final int[][] TOOLS = {{0, 0, 0, 0}, {270, 269, 271, 268}, {274, 273, 275, 272},
      {257, 256, 258, 267}, {285, 284, 286, 283}, {278, 277, 279, 276}};
  /** Items placed or used on the floor ahead: id:damage:context. */
  static final String[] PLACEABLE = {"1:0:-", "2:0:-", "3:0:-", "4:0:-", "5:0:-", "6:0:-", "12:0:-",
      "13:0:-", "17:0:-", "18:0:-", "19:0:-", "20:0:-", "21:0:-", "22:0:-", "23:0:-", "24:0:-",
      "25:0:-", "27:0:-", "28:0:-", "29:0:-", "30:0:-", "31:1:-", "32:0:-", "33:0:-", "35:3:-",
      "37:0:-", "38:0:-", "39:0:-", "40:0:-", "41:0:-", "42:0:-", "44:2:-", "45:0:-", "46:0:-",
      "47:0:-", "48:0:-", "49:0:-", "50:0:-", "53:0:-", "54:0:-", "57:0:-", "58:0:-", "61:0:-",
      "65:0:wall", "66:0:-", "67:0:-", "69:0:-", "70:0:-", "72:0:-", "76:0:-", "77:0:wall", "79:0:-",
      "80:0:-", "81:0:sand", "82:0:-", "84:0:-", "85:0:-", "86:0:-", "87:0:-", "88:0:-", "89:0:-",
      "91:0:-", "96:0:-", "259:0:-", "290:0:-", "291:0:-", "295:0:farmland", "321:0:wall",
      "323:0:-", "324:0:-", "325:0:water", "326:0:-", "327:0:-", "328:0:rail", "330:0:-",
      "331:0:-", "333:0:water", "338:0:cane", "342:0:rail", "343:0:rail", "351:15:sapling",
      "354:0:-", "355:0:-", "356:0:-", "332:0:-", "344:0:-", "346:0:-", "261:0:arrows", "345:0:-",
      "347:0:-", "358:0:-", "2256:0:jukebox", "359:0:-"};
  static final String[] FOOD = {"260", "282", "297", "319", "320", "322", "349", "350", "357"};
  static final String[] MOBS = {"Pig", "Sheep", "Cow", "Chicken", "Zombie", "Skeleton", "Spider",
      "Creeper", "Slime", "PigZombie", "Wolf", "Squid", "Monster"};
  static final int[] WEAPONS = {0, 268, 272, 267, 283, 276, 261, 359, 352, 325, 351, 271};
  private static final String[] MOVES = {"forward", "back", "left", "right", "jump", "sneak"};

  private final Random random;
  private final int limit;
  private final StringBuilder out = new StringBuilder();
  private final List<String> held = new ArrayList<>();
  private int tick = 1;

  private ClientstepScripts(long seed, int limit) {
    random = new Random(seed);
    this.limit = limit;
  }

  public static void main(String[] arguments) throws IOException {
    if (arguments.length < 3 || arguments.length > 5)
      throw new IllegalArgumentException("usage: ClientstepScripts SEED TICKS OUT [THEME [frames|none]]");
    long seed = Long.parseLong(arguments[0]);
    int ticks = Integer.parseInt(arguments[1]);
    String theme = arguments.length >= 4 ? arguments[3] : "mixed";
    String render = arguments.length == 5 ? arguments[4] : "frames";
    if (!render.equals("frames") && !render.equals("none"))
      throw new IllegalArgumentException("render is frames or none");
    Files.writeString(Path.of(arguments[2]), generate(seed, ticks, theme, render), StandardCharsets.UTF_8);
  }

  static String generate(long seed, int ticks, String theme, String render) {
    if (ticks < 100 || ticks > 5999)
      throw new IllegalArgumentException("TICKS is 100..5999");
    ClientstepScripts script = new ClientstepScripts(seed, ticks);
    script.episodes(theme);
    StringBuilder text = new StringBuilder("client-script 1\n# generated: ClientstepScripts ")
        .append(seed).append(' ').append(ticks).append(' ').append(theme).append('\n');
    Random seeds = new Random(seed ^ 0x5DEECE66DL);
    text.append("seed ").append(seed).append(theme.equals("exploring") ? "\nworld generated" : "\nworld flat").append("\nrender ").append(render).append('\n');
    for (String key : new String[] {"rand-seed", "dist-seed", "math-seed", "entity-seed", "container-seed", "display-seed"})
      text.append(key).append(' ').append(seeds.nextInt(1 << 30)).append('\n');
    text.append("difficulty ").append(theme.equals("combat") || theme.equals("mixed") ? 2 : 1)
        .append("\nticks ").append(Math.min(ticks, script.tick + 1)).append("\ndigest-every 100\nentity-radius 12\n");
    return text.append(script.out).toString();
  }

  private void episodes(String theme) {
    int tier = java.util.Arrays.asList(TIERS).indexOf(theme);
    if (tier >= 0) {
      for (String block : MINEABLE)
        if (room(100))
          mine(block, tier);
      return;
    }
    switch (theme) {
      case "walking-surfaces":
        for (String floor : SURFACES)
          if (room(80))
            walk(floor, 60);
        return;
      case "fluids":
        for (int index = 0; room(150); index++)
          fluid(index % 6);
        return;
      case "placing":
        for (String item : PLACEABLE)
          if (room(60))
            place(item);
        return;
      case "combat":
        for (int index = 0; room(200); index++)
          combat(MOBS[index % MOBS.length], WEAPONS[random.nextInt(WEAPONS.length)]);
        return;
      case "gui":
        for (int index = 0; room(400); index++)
          gui(index % 5);
        return;
      case "vehicles":
        for (int index = 0; room(300); index++)
          vehicle(index % 2);
        return;
      case "beds":
        for (int index = 0; room(400); index++)
          bed(index % 2 == 0);
        return;
      case "portal":
        portal();
        return;
      case "exploring":
        explore();
        return;
      case "mixed":
        while (room(400)) {
          int kind = random.nextInt(11);
          if (kind == 0)
            walk(SURFACES[random.nextInt(SURFACES.length)], 40 + random.nextInt(80));
          else if (kind == 1)
            fluid(random.nextInt(6));
          else if (kind == 2)
            climb(random.nextInt(3));
          else if (kind == 3)
            mine(MINEABLE[random.nextInt(MINEABLE.length)], random.nextInt(6));
          else if (kind == 4)
            place(PLACEABLE[random.nextInt(PLACEABLE.length)]);
          else if (kind == 5)
            combat(MOBS[random.nextInt(MOBS.length)], WEAPONS[random.nextInt(WEAPONS.length)]);
          else if (kind == 6)
            gui(random.nextInt(5));
          else if (kind == 7)
            vehicle(random.nextInt(2));
          else if (kind == 8)
            eat(FOOD[random.nextInt(FOOD.length)]);
          else if (kind == 9)
            hotbar();
          else
            bed(random.nextBoolean());
        }
        return;
      default:
        throw new IllegalArgumentException("unknown theme " + theme);
    }
  }

  // ---- episodes ------------------------------------------------------------------------------

  private void walk(String floor, int length) {
    arena(floor, 0F, 0F);
    if (floor.startsWith("30:") || floor.startsWith("26:") || floor.startsWith("70:") || floor.startsWith("72:")) {
      op(tick, "fill -5 " + (A - 1) + " -5 5 " + (A - 1) + " 5 1 0");
      op(tick, "fill -1 " + A + " 1 1 " + A + " 4 " + floor.replace(':', ' '));
    }
    wander(length);
  }

  /** 0 still water, 1 flowing water, 2 still lava, 3 flowing lava, 4 deep water, 5 water fall. */
  private void fluid(int kind) {
    arena("1:0", 0F, 10F);
    int id = kind == 2 || kind == 3 ? 11 : 9;
    if (kind == 1 || kind == 3)
      op(tick, "set 0 " + A + " 3 " + (id - 1) + " 0");
    else if (kind == 4)
      op(tick, "fill -2 " + (A - 4) + " 1 2 " + (A - 1) + " 5 9 0");
    else if (kind == 5)
      op(tick, "set 0 " + (A + 3) + " 2 8 0");
    else
      op(tick, "fill -2 " + (A - 2) + " 1 2 " + (A - 1) + " 5 " + id + " 0");
    wait(5);
    press("forward", 8 + random.nextInt(10));
    wander(90);
  }

  /** 0 ladder, 1 cobweb corridor, 2 soul sand with ice. */
  private void climb(int kind) {
    arena("1:0", 0F, 0F);
    if (kind == 0) {
      op(tick, "fill -1 " + A + " 2 1 " + (A + 6) + " 2 1 0");
      op(tick, "fill 0 " + A + " 1 0 " + (A + 5) + " 1 65 2");
    } else if (kind == 1) {
      op(tick, "fill 0 " + A + " 1 0 " + (A + 1) + " 5 30 0");
    } else {
      op(tick, "fill -1 " + (A - 1) + " 1 1 " + (A - 1) + " 3 88 0");
      op(tick, "fill -1 " + (A - 1) + " 4 1 " + (A - 1) + " 6 79 0");
    }
    hold("forward");
    if (random.nextBoolean())
      hold("jump");
    wait(40 + random.nextInt(40));
    release();
    wander(30);
  }

  private void mine(String spec, int tier) {
    String[] part = spec.split(":");
    int kind = "psaw".indexOf(part[2]);
    int tool = part[2].equals("h") ? (tier > 0 ? 359 : 0) : kind < 0 ? 0 : TOOLS[tier][kind];
    arena("1:0", 0F, 25F);
    op(tick, "set 0 " + A + " 1 1 0");
    op(tick, "set 0 " + (A + 1) + " 2 1 0");
    op(tick, "set 0 " + A + " 2 " + part[0] + " " + part[1]);
    if (part[0].equals("65") || part[0].equals("69") || part[0].equals("77") || part[0].equals("76") || part[0].equals("50"))
      op(tick, "set 0 " + A + " 3 1 0");
    give(0, tool, tool == 0 ? 0 : 1);
    op(tick, "tp 0.5 " + A + " 0.5");
    wait(2);
    int press = 10 + random.nextInt(60);
    mouse(0, press);
    wait(3);
    press("forward", 12);
    wait(10);
  }

  private void place(String spec) {
    String[] part = spec.split(":");
    arena("2:0", 0F, 60F);
    switch (part[2]) {
      case "wall":
        op(tick, "fill -1 " + A + " 2 1 " + (A + 2) + " 2 1 0");
        op(tick, "look 0 20");
        break;
      case "sand":
        op(tick, "set 0 " + (A - 1) + " 1 12 0");
        break;
      case "farmland":
        op(tick, "set 0 " + (A - 1) + " 1 60 0");
        break;
      case "water":
        op(tick, "fill -1 " + (A - 1) + " 1 1 " + (A - 1) + " 3 9 0");
        break;
      case "rail":
        op(tick, "fill 0 " + A + " 1 0 " + A + " 6 66 0");
        op(tick, "look 0 55");
        break;
      case "cane":
        op(tick, "set 0 " + (A - 1) + " 1 12 0");
        op(tick, "set 1 " + (A - 1) + " 1 9 0");
        break;
      case "sapling":
        op(tick, "set 0 " + A + " 1 6 0");
        op(tick, "look 0 45");
        break;
      case "jukebox":
        op(tick, "set 0 " + A + " 1 84 0");
        op(tick, "look 0 45");
        break;
      case "arrows":
        give(1, 262, 16);
        op(tick, "look 0 -10");
        break;
      default:
        break;
    }
    give(0, Integer.parseInt(part[0]), part[0].equals("2256") ? 1 : 8, Integer.parseInt(part[1]));
    wait(2);
    click(1);
    wait(4);
    if (random.nextBoolean())
      click(1);
    if (part[0].equals("323"))
      op(tick + 2, "button 0"); // the sign editor's Done
    wait(4);
    op(tick, "respawn"); // closes a container a second click opened
    wait(4);
    click(0);
    wait(20);
  }

  private void combat(String mob, int weapon) {
    arena("2:0", 0F, 8F);
    op(tick, "fill -5 " + A + " -5 5 " + (A + 2) + " -5 85 0");
    op(tick, "fill -5 " + A + " 5 5 " + (A + 2) + " 5 85 0");
    op(tick, "spawn " + mob + " 0 " + A + " 3");
    give(0, weapon, weapon == 261 ? 1 : weapon == 351 ? 8 : 1, weapon == 351 ? 1 : 0);
    if (weapon == 261)
      give(1, 262, 32);
    wait(2);
    for (int hit = 0; hit < 12 && tick < limit - 10; hit++) {
      click(random.nextInt(4) == 0 ? 1 : 0);
      wait(2 + random.nextInt(8));
      if (random.nextInt(3) == 0)
        op(tick, "turn " + (random.nextInt(81) - 40) + " " + (random.nextInt(21) - 10));
    }
    wander(40);
  }

  /** 0 inventory with 2x2 crafting, 1 workbench, 2 chest, 3 furnace smelting, 4 dispenser. */
  private void gui(int kind) {
    arena("1:0", 0F, 45F);
    give(0, 17, 16);
    give(1, 5, 64);
    give(2, 280, 32);
    give(3, 15, 8);
    give(4, 263, 8);
    give(5, 4, 32);
    give(9, 35, 20);
    give(10, 332, 16);
    int[] block = {0, 58, 54, 61, 23};
    if (kind == 0) {
      press("inventory", 1);
      wait(2);
      clickSlot(36, 0); // hotbar 0: logs to the cursor
      clickSlot(1, 1); // one log into the crafting grid
      clickSlot(36, 0);
      clickSlot(0, 0); // take planks
      clickSlot(9, 0); // drop them into the main inventory
    } else {
      op(tick, "set 0 " + A + " 1 " + block[kind] + " 0");
      wait(2);
      click(1);
      wait(3);
      if (kind == 1) { // wooden pickaxe: planks 1,2,3, sticks 5,8
        clickSlot(38, 0);
        for (int slot : new int[] {1, 2, 3})
          clickSlot(slot, 1);
        clickSlot(38, 0);
        clickSlot(39, 0);
        clickSlot(5, 1);
        clickSlot(8, 1);
        clickSlot(39, 0);
        clickSlot(0, 0);
        clickSlot(12, 0);
      } else if (kind == 3) { // iron ore and coal, then wait for the smelt
        clickSlot(33, 0);
        clickSlot(0, 0);
        clickSlot(34, 0);
        clickSlot(1, 0);
        wait(450);
        clickSlot(2, 0);
        clickSlot(5, 0);
      }
    }
    int slots = kind == 0 ? 45 : kind == 1 ? 46 : kind == 2 ? 63 : kind == 3 ? 39 : 45;
    for (int click = 0; click < 20 && tick < limit - 20; click++) {
      boolean shift = random.nextInt(4) == 0;
      if (shift)
        op(tick, "key sneak down");
      wait(1);
      if (random.nextInt(10) == 0)
        op(tick, "outside " + random.nextInt(2));
      else
        op(tick, "slot " + random.nextInt(slots) + " " + random.nextInt(2));
      wait(1);
      if (shift)
        op(tick, "key sneak up");
    }
    press("escape", 1);
    wait(10);
    if (kind == 4) { // fire the dispenser with redstone next to it
      op(tick, "set 1 " + A + " 1 76 5");
      wait(10);
    }
  }

  /** 0 minecart on rails, 1 boat on water. */
  private void vehicle(int kind) {
    arena("1:0", 0F, 50F);
    if (kind == 0) {
      op(tick, "fill 0 " + A + " 1 0 " + A + " 5 66 0");
      op(tick, "fill 0 " + A + " 6 0 " + A + " 10 27 0");
      op(tick, "fill 1 " + A + " 6 1 " + A + " 10 76 5");
      give(0, 328, 1);
    } else {
      op(tick, "fill -3 " + (A - 2) + " 1 3 " + (A - 1) + " 5 9 0");
      give(0, 333, 1);
    }
    wait(2);
    click(1);
    wait(5);
    click(1); // mount
    wait(3);
    hold("forward");
    wait(30 + random.nextInt(60));
    release();
    turn();
    hold(random.nextBoolean() ? "left" : "back");
    wait(30);
    release();
    click(1);
    wander(40);
  }

  private void bed(boolean night) {
    arena("1:0", 0F, 60F);
    give(0, 355, 1);
    op(tick, night ? "time 13800" : "time 6000");
    wait(2);
    click(1);
    wait(3);
    click(1);
    wait(night ? 140 : 20);
    wander(30);
  }

  private void eat(String food) {
    arena("1:0", 0F, 0F);
    op(tick, "health " + (4 + random.nextInt(10)));
    give(0, Integer.parseInt(food), 2);
    wait(2);
    click(1);
    wait(3);
    click(1);
    wait(10);
  }

  private void hotbar() {
    arena("1:0", 0F, 30F);
    for (int slot = 0; slot < 9; slot++)
      give(slot, 1 + slot, 4 + slot);
    for (int step = 0; step < 15; step++) {
      int choice = random.nextInt(3);
      if (choice == 0)
        press("h" + (1 + random.nextInt(9)), 1);
      else if (choice == 1)
        op(tick, "wheel " + (random.nextBoolean() ? 120 : -120));
      else
        press("drop", 1);
      wait(1 + random.nextInt(4));
    }
    wander(20);
  }

  /** Builds an obsidian frame, lights it with flint and steel, walks in and waits for the Nether. */
  private void portal() {
    arena("1:0", 0F, 0F);
    op(tick, "fill -1 " + (A - 1) + " 3 2 " + (A + 3) + " 3 49 0");
    op(tick, "fill 0 " + A + " 3 1 " + (A + 2) + " 3 0 0");
    op(tick, "tp 0.5 " + A + " 1.5");
    op(tick, "look 0 45");
    give(0, 259, 1);
    wait(2);
    click(1);
    wait(5);
    op(tick, "look 0 0");
    press("forward", 6);
    wait(200);
    wander(100);
    wait(Math.max(0, limit - tick - 2));
  }

  /** Walks across generated terrain: forward with jumps (and swimming), turning now and then. */
  private void explore() {
    hold("forward");
    while (room(40)) {
      press("jump", 2 + random.nextInt(6));
      wait(random.nextInt(30));
      if (random.nextInt(4) == 0)
        op(tick, "turn " + (random.nextInt(601) - 300) + " 0");
    }
    release();
  }

  // ---- input helpers ------------------------------------------------------------------------

  /** Episode start: closes screens, respawns, clears the arena and builds its floor. */
  private void arena(String floor, float yaw, float pitch) {
    release();
    op(tick, "respawn");
    tick += 2;
    op(tick, "kill 24");
    op(tick, "fill -6 " + (A - 6) + " -6 6 " + (A + 8) + " 6 0 0");
    op(tick, "fill -5 " + (A - 6) + " -5 5 " + (A - 2) + " 5 1 0");
    op(tick, "fill -5 " + (A - 1) + " -5 5 " + (A - 1) + " 5 " + floor.replace(':', ' '));
    op(tick, "clear");
    op(tick, "health 20");
    op(tick, "tp 0.5 " + A + " 0.5");
    op(tick, "look " + yaw + " " + pitch);
    op(tick, "key h1 down");
    op(tick + 1, "key h1 up");
    tick += 2;
  }

  private void wander(int length) {
    int end = Math.min(tick + length, limit - 2);
    while (tick < end) {
      int choice = random.nextInt(10);
      if (choice < 6) {
        String key = MOVES[random.nextInt(MOVES.length)];
        if (held.contains(key)) {
          op(tick, "key " + key + " up");
          held.remove(key);
        } else
          hold(key);
      } else if (choice < 8)
        turn();
      tick += 1 + random.nextInt(6);
    }
    release();
  }

  private void turn() {
    op(tick, "turn " + (random.nextInt(401) - 200) + " " + (random.nextInt(81) - 40));
  }

  private void hold(String key) {
    op(tick, "key " + key + " down");
    held.add(key);
  }

  private void release() {
    for (String key : held)
      op(tick, "key " + key + " up");
    held.clear();
    tick++;
  }

  private void press(String key, int length) {
    op(tick, "key " + key + " down");
    op(tick + length, "key " + key + " up");
    tick += length + 1;
  }

  private void mouse(int button, int length) {
    op(tick, "mouse " + button + " down");
    op(tick + length, "mouse " + button + " up");
    tick += length + 1;
  }

  private void click(int button) {
    mouse(button, 1);
  }

  private void clickSlot(int slot, int button) {
    op(tick, "slot " + slot + " " + button);
    tick += 2;
  }

  private void give(int slot, int id, int count) {
    give(slot, id, count, 0);
  }

  private void give(int slot, int id, int count, int damage) {
    op(tick, "give " + slot + " " + id + " " + count + " " + damage);
  }

  private void wait(int ticks) {
    tick += ticks;
  }

  private boolean room(int ticks) {
    return tick + ticks < limit;
  }

  private void op(int at, String text) {
    if (at < limit)
      out.append("@ ").append(at).append(' ').append(text).append('\n');
  }
}
