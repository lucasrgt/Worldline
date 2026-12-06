import java.util.Arrays;

/**
 * World inputs of a lockstep script ({@code set}, {@code fill}, {@code fluid}, {@code use},
 * {@code ignite}, {@code break}, {@code spawn}, {@code item}) at offsets from the spawn of their dimension; each
 * returns its {@code i} trace line ending in the input's result.
 */
final class LockstepWorldInputs {
  private final LockstepGame game;
  private final LockstepScript script;
  private final int[] spawn, netherSpawn, endSpawn;

  LockstepWorldInputs(LockstepGame game, LockstepScript script, int[] spawn, int[] netherSpawn,
      int[] endSpawn) {
    this.game = game;
    this.script = script;
    this.spawn = spawn;
    this.netherSpawn = netherSpawn;
    this.endSpawn = endSpawn;
  }

  /** One scripted world input; a trailing {@code dim=-1} (v2+) or {@code dim=1} (v4) selects dimension. */
  String apply(String[] input) {
    String[] op = input;
    int dimension = 0;
    if (op[op.length - 1].startsWith("dim=")) {
      LockstepScript.require(script.version >= 2, "dim= needs a version-2 script");
      dimension = Integer.parseInt(op[op.length - 1].substring(4));
      LockstepScript.require(dimension == 0 || dimension == -1 || dimension == 1 && script.version >= 4,
          "unsupported dim: " + dimension);
      op = Arrays.copyOf(op, op.length - 1);
    }
    int[] origin = dimension == 0 ? spawn : dimension == -1 ? netherSpawn : endSpawn;
    game.select(dimension);
    try {
      int x = origin[0] + Integer.parseInt(op[1]), z = origin[2] + Integer.parseInt(op[3]);
      int y = op[2].startsWith("~") ? game.height(x, z) + Integer.parseInt(op[2].substring(1))
          : Integer.parseInt(op[2]);
      String suffix = dimension == 0 ? "" : " dim=" + dimension;
      String line = op[0].equals("fill") ? fill(op, x, y, z, origin) : world(op, x, y, z, dimension);
      return line.substring(0, line.length() - 2) + suffix + line.substring(line.length() - 2);
    } finally {
      game.select(0);
    }
  }

  /** One world input at absolute coordinates in the selected world; returns its "i" line. */
  String world(String[] op, int x, int y, int z, int dimension) {
    String at = op[0] + " " + x + " " + y + " " + z;
    switch (op[0]) {
      case "set":
        int block = LockstepRegistry.id("block", op[4]);
        return echo(at + " " + block + " " + op[5], game.set(x, y, z, block, i(op[5])));
      case "fluid":
        int fluid = op[4].equals("water") ? 8 : op[4].equals("lava") ? 10 : -1;
        LockstepScript.require(fluid > 0, "fluid must be water or lava");
        return echo(at + " " + fluid, game.set(x, y, z, fluid, 0));
      case "use":
        LockstepScript.require(dimension == 0, "use acts through the overworld anchor");
        int used = LockstepRegistry.id("item", op[5]);
        return echo(at + " " + op[4] + " " + used + " " + op[6] + " " + op[7],
            game.use(x, y, z, i(op[4]), used, i(op[6]), i(op[7])));
      case "ignite":
        LockstepScript.require(dimension == 0, "ignite acts through the overworld anchor");
        return echo(at + " " + op[4], game.use(x, y, z, i(op[4]), 259, 1, 0));
      case "break":
        LockstepScript.require(dimension == 0, "break acts through the overworld anchor");
        return echo(at, game.dig(x, y, z));
      case "spawn":
        String entity = LockstepRegistry.entity(op[4]);
        return echo(at + " " + entity + " " + op[5],
            game.spawnEntity(entity, x + 0.5D, y, z + 0.5D, Float.parseFloat(op[5])));
      case "item":
        int item = LockstepRegistry.id("item", op[4]);
        return echo(at + " " + item + " " + op[5] + " " + op[6],
            game.spawnItem(x + 0.5D, y + 0.5D, z + 0.5D, item, i(op[5]), i(op[6])));
      default:
        throw new IllegalArgumentException("unknown input op: " + op[0]);
    }
  }

  /**
   * {@code fill dx1 y1 dz1 dx2 y2 dz2 id meta}: {@code set} on every cell of the box, x outermost,
   * then z, then y, each ascending; echoes the absolute box and how many cells changed.
   */
  private String fill(String[] op, int x1, int y1, int z1, int[] origin) {
    int x2 = origin[0] + i(op[4]), y2 = i(op[5]), z2 = origin[2] + i(op[6]);
    LockstepScript.require(x1 <= x2 && y1 <= y2 && z1 <= z2, "fill corners go from low to high");
    LockstepScript.require((long) (x2 - x1 + 1) * (y2 - y1 + 1) * (z2 - z1 + 1) <= 65536,
        "fill box over 65536 cells");
    int block = LockstepRegistry.id("block", op[7]), meta = i(op[8]), changed = 0;
    for (int x = x1; x <= x2; x++)
      for (int z = z1; z <= z2; z++)
        for (int y = y1; y <= y2; y++)
          if (game.set(x, y, z, block, meta))
            changed++;
    return echo("fill " + x1 + " " + y1 + " " + z1 + " " + x2 + " " + y2 + " " + z2 + " " + block + " " + meta
        + " " + changed, changed > 0);
  }

  private static String echo(String text, boolean result) {
    return "i " + text + " " + (result ? 1 : 0);
  }

  private static int i(String value) {
    return Integer.parseInt(value);
  }
}
