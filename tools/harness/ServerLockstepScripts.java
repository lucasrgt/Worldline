import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Seeded generator of version-1 lockstep scripts (see LockstepScript). The same seed always yields
 * the same script text. Inputs target a 25 x 25 column square around the spawn point at heights
 * relative to the surface (~K), so most of them hit terrain: block writes, item use (placement,
 * ignition, bone meal, hoeing, seeds), digging, fluid sources, entity and item spawns.
 */
final class ServerLockstepScripts {
  /** Blocks written by "set": id, meta. Sand/gravel fall, fluids flow, fire spreads, leaves decay. */
  private static final int[][] BLOCKS = {{12, 0}, {13, 0}, {8, 0}, {10, 0}, {51, 0}, {18, 0}, {17, 0},
      {5, 0}, {35, 3}, {46, 0}, {50, 5}, {55, 0}, {76, 5}, {79, 0}, {78, 0}, {81, 0}, {83, 0}, {6, 0},
      {60, 0}, {59, 0}, {2, 0}, {3, 0}, {0, 0}, {49, 0}, {20, 0}, {4, 0}, {1, 0}, {9, 0}, {11, 0}};
  /** Items for "use": id, damage, side. */
  private static final int[][] USES = {{259, 0, 1}, {6, 0, 1}, {50, 0, 1}, {351, 15, 1}, {290, 0, 1},
      {295, 0, 1}, {12, 0, 1}, {46, 0, 1}, {323, 0, 1}, {331, 0, 1}, {69, 0, 1}, {77, 0, 2}, {4, 0, 1},
      {65, 0, 2}, {54, 0, 1}, {61, 0, 1}, {23, 0, 1}, {29, 0, 1}, {33, 0, 1}, {96, 0, 1}, {324, 0, 1}};
  private static final String[] MOBS = {"Pig", "Cow", "Sheep", "Chicken", "Zombie", "Skeleton", "Creeper",
      "Spider", "Slime", "Squid", "PrimedTnt", "Wolf"};
  private static final int[] ITEMS = {264, 265, 4, 3, 12, 296, 344, 352, 288, 263};

  private ServerLockstepScripts() {
  }

  /**
   * Writes the script a {@code world-SEED[-TICKS]} (version-2 generator, 400 ticks) or
   * {@code generate-SEED[-TICKS]} (version 1, 200 ticks) selector names; null for other selectors.
   * The script is named generated-SEED-TICKS so its outputs never collide with evidence.
   */
  static Path selected(Path root, Path out, Path classes,
      String selector, String gameId) throws Exception {
    if (!selector.matches("(world|generate)-\\d+(-\\d+)?"))
      return null;
    boolean world = selector.startsWith("world-");
    String[] parts = selector.split("-");
    if (parts.length != 2 && parts.length != 3)
      throw new IllegalArgumentException("use " + parts[0] + "-SEED or " + parts[0] + "-SEED-TICKS");
    long seed = Long.parseLong(parts[1]);
    int ticks = parts.length == 3 ? Integer.parseInt(parts[2]) : world ? 400 : 200;
    Path script = out.resolve("generated-" + seed + "-" + ticks + ".script");
    Files.writeString(script, world ? world(classes, seed, ticks, gameId) : generate(seed, ticks),
        StandardCharsets.UTF_8);
    return script;
  }

  /** {@code suite-SEED-N-TICKS}: writes N generated evidence scripts, each with its level.dat spawn. */
  static void suite(Path root, Path out, Path classes, ServerLockstepGame game, String selector,
      ServerLockstepSpawn.Launcher spawn) throws Exception {
    String[] parts = selector.split("-");
    if (parts.length != 4)
      throw new IllegalArgumentException("use suite-SEED-N-TICKS");
    long seed = Long.parseLong(parts[1]);
    int count = Integer.parseInt(parts[2]), ticks = Integer.parseInt(parts[3]);
    Files.createDirectories(game.evidence(root));
    for (int index = 0; index < count; index++) {
      Path target = game.evidence(root).resolve("generated-" + (seed + index) + ".script");
      Files.writeString(target, ServerLockstepSpawn.withSpawn(out, world(classes, seed + index, ticks, game.id),
          spawn), StandardCharsets.UTF_8);
      System.out.println("  wrote " + root.relativize(target));
    }
  }

  /** Text of the world script LockstepGenerator writes for a seed and game version. */
  static String world(Path classes, long seed, int ticks, String gameId) throws Exception {
    try (var loader = new URLClassLoader(new URL[] {classes.resolve("generator").toUri().toURL()},
        ClassLoader.getPlatformClassLoader())) {
      Class<?> generator = loader.loadClass("LockstepGenerator");
      if (gameId.equals("b1.7.3"))
        return (String) generator.getMethod("generate", long.class, int.class).invoke(null, seed, ticks);
      return (String) generator.getMethod("generate", long.class, int.class, String.class)
          .invoke(null, seed, ticks, gameId);
    }
  }

  /**
   * Writes a deterministic version-3 script exercising a mod variant's registered namespaced ids
   * ({@code modgen-VARIANT-SEED[-TICKS]}). Namespaced ids come from {@code r} snapshot lines in
   * {@code WORLDLINE_LOCKSTEP_MOD_REGISTRY} or explicit lists in {@code WORLDLINE_LOCKSTEP_MOD_IDS}.
   */
  static Path modGenerated(Path root, Path out, Path classes, ServerLockstepGame game, String selector)
      throws Exception {
    String rest = selector.substring("modgen-".length());
    int last = rest.lastIndexOf('-');
    if (last <= 0)
      throw new IllegalArgumentException("use modgen-VARIANT-SEED[-TICKS]");
    String variantId;
    long seed;
    int ticks = 200;
    int prev = rest.lastIndexOf('-', last - 1);
    if (prev > 0 && rest.substring(prev + 1, last).matches("\\d+")) {
      variantId = rest.substring(0, prev);
      seed = Long.parseLong(rest.substring(prev + 1, last));
      ticks = Integer.parseInt(rest.substring(last + 1));
    } else {
      variantId = rest.substring(0, last);
      seed = Long.parseLong(rest.substring(last + 1));
    }
    ServerLockstepVariant variant = ServerLockstepVariant.load(root, game, variantId);
    List<String> loaders = new ArrayList<>(), mods = new ArrayList<>();
    for (ServerLockstepVariant.Archive archive : variant.archives)
      (archive.kind().equals("mod") ? mods : loaders).add(archive.id() + " " + archive.sha256());
    mods.sort(null);
    List<String> blocks = new ArrayList<>(), items = new ArrayList<>(), entities = new ArrayList<>();
    collectModIds(root, variant, blocks, items, entities);
    String scriptText;
    try (var loader = new URLClassLoader(new URL[] {classes.resolve("generator").toUri().toURL()},
        ClassLoader.getPlatformClassLoader())) {
      Class<?> generator = loader.loadClass("GeneratedModInputs");
      scriptText = (String) generator.getMethod("generate", long.class, int.class, List.class, List.class,
          String.class, List.class, List.class, List.class)
          .invoke(null, seed, ticks, loaders, mods, variant.value("mod.config.sha256"), blocks, items, entities);
    }
    String explicitOut = System.getenv("WORLDLINE_LOCKSTEP_SCRIPT_OUT");
    Path target = explicitOut != null && !explicitOut.isBlank()
        ? root.resolve(explicitOut.trim()).normalize()
        : out.resolve(variantId + "-generated-" + seed + "-" + ticks + ".script");
    Files.createDirectories(target.getParent());
    Files.writeString(target, scriptText, StandardCharsets.UTF_8);
    System.out.println("  wrote mod generated script: " + root.relativize(target) + " (blocks=" + blocks.size()
        + ", items=" + items.size() + ", entities=" + entities.size() + ")");
    return target;
  }

  private static void collectModIds(Path root, ServerLockstepVariant variant, List<String> blocks,
      List<String> items, List<String> entities) throws Exception {
    Set<String> modOwners = variant.mods().stream().map(ServerLockstepVariant.Archive::id)
        .collect(Collectors.toSet());
    String registryPath = System.getenv("WORLDLINE_LOCKSTEP_MOD_REGISTRY");
    if (registryPath != null && !registryPath.isBlank()) {
      Map<String, Integer> blockCounts = new LinkedHashMap<>(), itemCounts = new LinkedHashMap<>(),
          entityCounts = new LinkedHashMap<>(), allItemCounts = new LinkedHashMap<>();
      Map<String, Integer> blockRaw = new LinkedHashMap<>();
      for (String line : Files.readAllLines(root.resolve(registryPath.trim()), StandardCharsets.UTF_8)) {
        if (!line.startsWith("r "))
          continue;
        String[] parts = line.split(" ");
        if (parts.length < 4 || !parts[3].contains(":"))
          continue;
        if (parts[1].equals("item"))
          allItemCounts.merge(parts[3], 1, Integer::sum);
        String owner = parts[3].substring(0, parts[3].indexOf(':'));
        if (!modOwners.contains(owner))
          continue;
        if (parts[1].equals("block")) {
          blockCounts.merge(parts[3], 1, Integer::sum);
          if (parts[2].matches("\\d+"))
            blockRaw.put(parts[3], Integer.parseInt(parts[2]));
        } else if (parts[1].equals("item"))
          itemCounts.merge(parts[3], 1, Integer::sum);
        else if (parts[1].equals("entity"))
          entityCounts.merge(parts[3], 1, Integer::sum);
      }
      blockCounts.forEach((id, count) -> {
        if (count != 1)
          return;
        blocks.add(id);
        String blockItem = "minecraft:tile." + id.substring(id.indexOf(':') + 1);
        if (allItemCounts.getOrDefault(blockItem, 0) == 1)
          items.add(blockItem);
        else if (blockRaw.getOrDefault(id, 256) < 256)
          items.add(id);
      });
      itemCounts.forEach((id, count) -> { if (count == 1 && !items.contains(id)) items.add(id); });
      entityCounts.forEach((id, count) -> { if (count == 1) entities.add(id); });
    }
    String explicit = System.getenv("WORLDLINE_LOCKSTEP_MOD_IDS");
    if (explicit != null && !explicit.isBlank())
      for (String group : explicit.split(";")) {
        int eq = group.indexOf('=');
        if (eq <= 0 || eq + 1 >= group.length())
          continue;
        String kind = group.substring(0, eq).trim();
        List<String> dest = kind.equals("blocks") ? blocks : kind.equals("items") ? items
            : kind.equals("entities") ? entities : null;
        if (dest == null)
          continue;
        for (String token : group.substring(eq + 1).split(","))
          if (!token.isBlank() && !dest.contains(token.trim()))
            dest.add(token.trim());
      }
  }

  static String generate(long seed, int ticks) {
    Random random = new Random(seed);
    StringBuilder text = new StringBuilder("lockstep-script 1\n# generated by ServerLockstepScripts seed ")
        .append(seed).append('\n');
    text.append("seed ").append(random.nextLong()).append('\n');
    for (String key : new String[] {"rand-seed", "dist-seed", "math-seed", "entity-seed", "container-seed"})
      text.append(key).append(' ').append(random.nextLong()).append('\n');
    boolean mobs = random.nextBoolean();
    text.append("mobs ").append(mobs ? 1 : 0).append('\n');
    text.append("preload 36\nanchor 0.5 64 0.5\n");
    text.append("ticks ").append(ticks).append("\ndigest-every 20\n");
    for (int tick = 1; tick <= ticks; tick++)
      for (int count = inputs(random); count > 0; count--)
        text.append("@ ").append(tick).append(' ').append(input(random)).append('\n');
    return text.toString();
  }

  private static int inputs(Random random) {
    int roll = random.nextInt(10);
    return roll < 6 ? 0 : roll < 9 ? 1 : 2;
  }

  private static String input(Random random) {
    String at = (random.nextInt(25) - 12) + " ~" + (random.nextInt(4) - 2) + " " + (random.nextInt(25) - 12);
    int op = random.nextInt(100);
    if (op < 35) {
      int[] block = BLOCKS[random.nextInt(BLOCKS.length)];
      return "set " + at + " " + block[0] + " " + block[1];
    }
    if (op < 60) {
      int[] use = USES[random.nextInt(USES.length)];
      return "use " + at + " " + use[2] + " " + use[0] + " " + (1 + random.nextInt(3)) + " " + use[1];
    }
    if (op < 72)
      return "break " + at;
    if (op < 78)
      return "ignite " + at + " " + random.nextInt(6);
    if (op < 84)
      return "fluid " + at + " " + (random.nextBoolean() ? "water" : "lava");
    if (op < 93)
      return "spawn " + at + " " + MOBS[random.nextInt(MOBS.length)] + " " + random.nextInt(360);
    return "item " + at + " " + ITEMS[random.nextInt(ITEMS.length)] + " " + (1 + random.nextInt(3)) + " 0";
  }
}
