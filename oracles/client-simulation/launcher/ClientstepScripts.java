import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

/**
 * Generator of {@code client-script 1} input sequences. A script is a run of episodes; every
 * episode rebuilds a fixture arena in the air above the spawn point (so terrain never interferes),
 * resets the player into it, and then plays seeded random or systematic inputs through the real
 * keyboard and mouse queues. Held keys and buttons are released and screens closed before the
 * next episode. The tables live in ClientstepScriptCatalog, the input primitives in
 * ClientstepTimeline and the episodes in ClientstepBlockEpisodes and ClientstepPlayerEpisodes.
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
  private static final String[] SURFACES = ClientstepScriptCatalog.SURFACES;
  private static final String[] MINEABLE = ClientstepScriptCatalog.MINEABLE;
  private static final String[] PLACEABLE = ClientstepScriptCatalog.PLACEABLE;
  private static final String[] FOOD = ClientstepScriptCatalog.FOOD;
  private static final String[] MOBS = ClientstepScriptCatalog.MOBS;
  private static final int[] WEAPONS = ClientstepScriptCatalog.WEAPONS;
  private final ClientstepTimeline t;
  private final ClientstepBlockEpisodes world;
  private final ClientstepPlayerEpisodes player;

  private ClientstepScripts(long seed, int limit) {
    t = new ClientstepTimeline(seed, limit);
    world = new ClientstepBlockEpisodes(t);
    player = new ClientstepPlayerEpisodes(t);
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
    Files.write(java.nio.file.Paths.get(arguments[2]),
        generate(seed, ticks, theme, render).getBytes(StandardCharsets.UTF_8));
  }

  static String generate(long seed, int ticks, String theme, String render) {
    if (ticks < 100 || ticks > 5999)
      throw new IllegalArgumentException("TICKS is 100..5999");
    ClientstepScripts script = new ClientstepScripts(seed, ticks);
    script.episodes(theme);
    StringBuilder text = new StringBuilder("client-script 1\n# generated: ClientstepScripts ")
        .append(seed).append(' ').append(ticks).append(' ').append(theme).append('\n');
    Random seeds = new Random(seed ^ 0x5DEECE66DL);
    text.append("seed ").append(seed).append(theme.equals("exploring") ? "\nworld generated" : "\nworld flat")
        .append("\nrender ").append(render).append('\n');
    for (String key : new String[] {"rand-seed", "dist-seed", "math-seed", "entity-seed", "container-seed",
        "display-seed"})
      text.append(key).append(' ').append(seeds.nextInt(1 << 30)).append('\n');
    text.append("difficulty ").append(theme.equals("combat") || theme.equals("mixed") ? 2 : 1)
        .append("\nticks ").append(Math.min(ticks, script.t.tick + 1))
        .append("\ndigest-every 100\nentity-radius 12\n");
    return text.append(script.t.out).toString();
  }

  private void episodes(String theme) {
    int tier = java.util.Arrays.asList(ClientstepScriptCatalog.TIERS).indexOf(theme);
    if (tier >= 0) {
      for (String block : MINEABLE)
        if (t.room(100))
          world.mine(block, tier);
      return;
    }
    switch (theme) {
      case "walking-surfaces":
        for (String floor : SURFACES)
          if (t.room(80))
            world.walk(floor, 60);
        return;
      case "fluids":
        for (int index = 0; t.room(150); index++)
          world.fluid(index % 6);
        return;
      case "placing":
        for (String item : PLACEABLE)
          if (t.room(60))
            world.place(item);
        return;
      case "combat":
        for (int index = 0; t.room(200); index++)
          player.combat(MOBS[index % MOBS.length], WEAPONS[t.random.nextInt(WEAPONS.length)]);
        return;
      case "gui":
        for (int index = 0; t.room(400); index++)
          player.gui(index % 5);
        return;
      case "vehicles":
        for (int index = 0; t.room(300); index++)
          player.vehicle(index % 2);
        return;
      case "beds":
        for (int index = 0; t.room(400); index++)
          player.bed(index % 2 == 0);
        return;
      case "portal":
        world.portal();
        return;
      case "exploring":
        world.explore();
        return;
      case "mixed":
        while (t.room(400)) {
          int kind = t.random.nextInt(11);
          if (kind == 0)
            world.walk(SURFACES[t.random.nextInt(SURFACES.length)], 40 + t.random.nextInt(80));
          else if (kind == 1)
            world.fluid(t.random.nextInt(6));
          else if (kind == 2)
            world.climb(t.random.nextInt(3));
          else if (kind == 3)
            world.mine(MINEABLE[t.random.nextInt(MINEABLE.length)], t.random.nextInt(6));
          else if (kind == 4)
            world.place(PLACEABLE[t.random.nextInt(PLACEABLE.length)]);
          else if (kind == 5)
            player.combat(MOBS[t.random.nextInt(MOBS.length)], WEAPONS[t.random.nextInt(WEAPONS.length)]);
          else if (kind == 6)
            player.gui(t.random.nextInt(5));
          else if (kind == 7)
            player.vehicle(t.random.nextInt(2));
          else if (kind == 8)
            player.eat(FOOD[t.random.nextInt(FOOD.length)]);
          else if (kind == 9)
            player.hotbar();
          else
            player.bed(t.random.nextBoolean());
        }
        return;
      default:
        throw new IllegalArgumentException("unknown theme " + theme);
    }
  }
}
