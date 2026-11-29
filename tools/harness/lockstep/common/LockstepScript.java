import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Version-1 lockstep input script. Header lines are {@code key value}; input lines are
 * {@code @ TICK OP ARGS...}. Input x/z are relative to the world spawn point; y is absolute or
 * {@code ~K} for World.getHeightValue(x, z) + K, resolved when the input is applied.
 */
final class LockstepScript {
  static final String MAGIC = "lockstep-script 1";
  final long seed, randSeed, distSeed, mathSeed, entitySeed, containerSeed;
  final int preload, ticks, digestEvery;
  final boolean mobs, anchored;
  final double[] anchor;
  final String text;
  private final Map<Integer, List<String[]>> inputs = new TreeMap<>();

  private LockstepScript(String text, Map<String, String> header) {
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
    if (anchored) {
      require(anchorValue.length == 3, "anchor needs dx y dz or none");
      for (int index = 0; index < 3; index++)
        anchor[index] = Double.parseDouble(anchorValue[index]);
    }
    require(preload >= 0 && preload <= 196, "preload must be 0..196 blocks (the server uses 196)");
    require(ticks >= 0 && digestEvery > 0, "ticks and digest-every are out of range");
  }

  static LockstepScript parse(String text) {
    String[] lines = text.split("\n");
    require(lines.length > 0 && lines[0].trim().equals(MAGIC), "missing " + MAGIC + " header");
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
    LockstepScript script = new LockstepScript(text, header);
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
