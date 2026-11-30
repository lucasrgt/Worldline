import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Lockstep input script, version 1 or 2. Header lines are {@code key value}; input lines are
 * {@code @ TICK OP ARGS...}. Input x/z are relative to the world spawn point; y is absolute or
 * {@code ~K} for World.getHeightValue(x, z) + K, resolved when the input is applied. Version 2
 * adds socketless client players, both dimensions and initial world-info keys; a version-1
 * script runs exactly as before and produces a version-1 trace.
 */
final class LockstepScript {
  static final String MAGIC = "lockstep-script 1", MAGIC_2 = "lockstep-script 2";
  final int version;
  final long seed, randSeed, distSeed, mathSeed, entitySeed, containerSeed;
  final long netherRandSeed, netherDistSeed;
  final int preload, ticks, digestEvery;
  final boolean mobs, anchored, nether, pvp;
  /** Initial world info of both worlds, as a level.dat would carry it; null when absent. */
  final long[] time, rain, thunder;
  final double[] anchor;
  /** Base seed of the mod Random role (LockstepRandom.createMod); null without loaders. */
  final Long modSeed;
  final String text;
  private final Map<Integer, List<String[]>> inputs = new TreeMap<>();

  private LockstepScript(int version, String text, Map<String, String> header) {
    this.version = version;
    this.text = text;
    seed = Long.parseLong(required(header, "seed"));
    randSeed = Long.parseLong(required(header, "rand-seed"));
    distSeed = Long.parseLong(required(header, "dist-seed"));
    mathSeed = Long.parseLong(required(header, "math-seed"));
    entitySeed = Long.parseLong(required(header, "entity-seed"));
    containerSeed = Long.parseLong(required(header, "container-seed"));
    mobs = flag(required(header, "mobs"));
    preload = Integer.parseInt(required(header, "preload"));
    ticks = Integer.parseInt(required(header, "ticks"));
    digestEvery = Integer.parseInt(required(header, "digest-every"));
    String[] anchorValue = required(header, "anchor").split(" ");
    anchored = !anchorValue[0].equals("none");
    anchor = new double[3];
    if (version == 2)
      require(anchorValue.length == 1 && (anchorValue[0].equals("none") || anchorValue[0].equals("client")),
          "a version-2 anchor is none or client (an op client logged in through NetLoginHandler)");
    else if (anchored) {
      require(anchorValue.length == 3, "anchor needs dx y dz or none");
      for (int index = 0; index < 3; index++)
        anchor[index] = Double.parseDouble(anchorValue[index]);
    }
    if (version == 2) {
      netherRandSeed = Long.parseLong(required(header, "nether-rand-seed"));
      netherDistSeed = Long.parseLong(required(header, "nether-dist-seed"));
      nether = flag(header.getOrDefault("nether", "0"));
      pvp = flag(header.getOrDefault("pvp", "1"));
      time = longs(header.get("time"), 1);
      rain = longs(header.get("rain"), 2);
      thunder = longs(header.get("thunder"), 2);
    } else {
      for (String key : header.keySet())
        require(V1_KEYS.contains(key), "unknown version-1 header key: " + key);
      netherRandSeed = netherDistSeed = 0L;
      nether = pvp = false;
      time = rain = thunder = null;
    }
    modSeed = null;
    require(version == 1 || preload == 196, "a version-2 script preloads 196 blocks, as initWorld does");
    require(preload >= 0 && preload <= 196, "preload must be 0..196 blocks (the server uses 196)");
    require(ticks >= 0 && digestEvery > 0, "ticks and digest-every are out of range");
  }

  private static final java.util.Set<String> V1_KEYS = java.util.Set.of("seed", "rand-seed", "dist-seed",
      "math-seed", "entity-seed", "container-seed", "mobs", "preload", "anchor", "ticks", "digest-every");

  static LockstepScript parse(String text) {
    String[] lines = text.split("\n");
    require(lines.length > 0, "empty script");
    String magic = lines[0].trim();
    require(magic.equals(MAGIC) || magic.equals(MAGIC_2), "missing " + MAGIC + " or " + MAGIC_2 + " header");
    Map<String, String> header = new TreeMap<>();
    List<String[]> rows = new ArrayList<>();
    for (int index = 1; index < lines.length; index++) {
      String line = lines[index].trim();
      if (line.isEmpty() || line.startsWith("#"))
        continue;
      if (line.startsWith("@ ")) {
        rows.add(line.substring(2).trim().split(" +"));
        continue;
      }
      int space = line.indexOf(' ');
      require(space > 0, "malformed header line: " + line);
      require(header.put(line.substring(0, space), line.substring(space + 1).trim()) == null,
          "duplicate header key: " + line);
    }
    LockstepScript script = new LockstepScript(magic.equals(MAGIC) ? 1 : 2, text, header);
    for (String[] row : rows) {
      int tick = Integer.parseInt(row[0]);
      require(tick >= 1 && tick <= script.ticks, "input tick out of range: " + tick);
      String[] op = new String[row.length - 1];
      System.arraycopy(row, 1, op, 0, op.length);
      script.inputs.computeIfAbsent(tick, key -> new ArrayList<>()).add(op);
    }
    return script;
  }

  List<String[]> inputs(int tick) {
    List<String[]> rows = inputs.get(tick);
    return rows == null ? Collections.<String[]>emptyList() : rows;
  }

  private static long[] longs(String value, int count) {
    if (value == null)
      return null;
    String[] parts = value.trim().split(" +");
    require(parts.length == count, "expected " + count + " numbers: " + value);
    long[] result = new long[count];
    for (int index = 0; index < count; index++)
      result[index] = Long.parseLong(parts[index]);
    return result;
  }

  private static boolean flag(String value) {
    require(value.equals("0") || value.equals("1"), "flag must be 0 or 1: " + value);
    return value.equals("1");
  }

  private static String required(Map<String, String> header, String key) {
    String value = header.get(key);
    require(value != null, "script header is missing " + key);
    return value;
  }

  static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalArgumentException(message);
  }
}
