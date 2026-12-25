import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Lockstep input script, version 1, 2, 3 or 4. Header lines are {@code key value}; input lines are
 * {@code @ TICK OP ARGS...}. Input x/z are relative to the world spawn point; y is absolute or
 * {@code ~K} for World.getHeightValue(x, z) + K, resolved when the input is applied. Version 2
 * adds socketless client players, both dimensions and initial world-info keys; a version-1
 * script runs exactly as before and produces a version-1 trace. Version 3 is version 2 plus the
 * loader and mod set ({@code loader}, {@code mod}, {@code mod-config}, {@code mod-seed}) and
 * namespaced ids in inputs. Version 4 is the Minecraft 1.2.5 script: the End seeds and world
 * options ({@code end}, {@code structures}, {@code level-type}, {@code gamemode}, {@code difficulty})
 * and its own input ops; it is modded when it names a loader. An unknown header key fails the parse in
 * every version. The comment line {@code # lockstep: publish-trace} is a directive the harness reads
 * itself ({@code ServerLockstep}): the evidence run also publishes the full trace beside the script.
 */
final class LockstepScript {
  static final String MAGIC = "lockstep-script 1", MAGIC_2 = "lockstep-script 2",
      MAGIC_3 = "lockstep-script 3", MAGIC_4 = "lockstep-script 4";
  final int version;
  final long seed, randSeed, distSeed, mathSeed, entitySeed, containerSeed;
  final long netherRandSeed, netherDistSeed, endRandSeed, endDistSeed;
  final int preload, ticks, digestEvery, observeEvery, gamemode, difficulty, maxPlayers, viewDistance;
  final boolean observeLight, observeTiles, mobs, animals, anchored, nether, end, pvp, structures,
      modded, whiteList, onlineMode;
  /** {@code start server}: the twin calls the game's own startServer; {@code level-seed none}: an empty seed. */
  final boolean ownStart, noSeed;
  /** {@code prior-run 1}: the same server started, saved its start region and stopped before this run. */
  final boolean priorRun;
  /** The server JVM gets less than the 512 MB startServer warns about (ServerLockstep reads it too). */
  final boolean lowMemory;
  final String levelType;
  /**
   * Initial world info, read from a level.dat the driver writes before the worlds are built
   * (version 2 and later); null when absent. {@code spawn} is the level.dat spawn: a world that
   * loads a level.dat never searches for one.
   */
  final long[] time, rain, thunder, spawn;
  final double[] anchor;
  /** Base seed of the mod Random role (LockstepRandom.createMod); null before version 3. */
  final Long modSeed;
  /** Version 3: {@code ID SHA256} of each loader and mod (mods sorted by id), and the config hash. */
  final List<String> loaders, mods;
  final String modConfig;
  final String text;
  private final Map<Integer, List<String[]>> inputs = new TreeMap<>();

  private LockstepScript(int version, String text, Map<String, String> header, List<String> loaders,
      List<String> mods) {
    this.version = version;
    this.text = text;
    this.loaders = java.util.Collections.unmodifiableList(new ArrayList<>(loaders));
    this.mods = java.util.Collections.unmodifiableList(new ArrayList<>(mods));
    seed = Long.parseLong(required(header, "seed"));
    randSeed = Long.parseLong(required(header, "rand-seed"));
    distSeed = Long.parseLong(required(header, "dist-seed"));
    mathSeed = Long.parseLong(required(header, "math-seed"));
    entitySeed = Long.parseLong(required(header, "entity-seed"));
    containerSeed = Long.parseLong(required(header, "container-seed"));
    observeLight = flag(header.getOrDefault("observe-light-updates", "0"));
    observeTiles = flag(header.getOrDefault("observe-tiles", "0"));
    mobs = flag(required(header, "mobs"));
    animals = version >= 2 && header.containsKey("animals") ? flag(header.get("animals")) : mobs;
    preload = Integer.parseInt(required(header, "preload"));
    ticks = Integer.parseInt(required(header, "ticks"));
    digestEvery = Integer.parseInt(required(header, "digest-every"));
    String observeValue = header.get("observe-every");
    observeEvery = observeValue == null ? 1 : Integer.parseInt(observeValue);
    String[] anchorValue = required(header, "anchor").split(" ");
    anchored = !anchorValue[0].equals("none");
    anchor = new double[3];
    if (version >= 2)
      require(anchorValue.length == 1 && (anchorValue[0].equals("none") || anchorValue[0].equals("client")),
          "a version-2 anchor is none or client (an op client logged in through NetLoginHandler)");
    else if (anchored) {
      require(anchorValue.length == 3, "anchor needs dx y dz or none");
      for (int index = 0; index < 3; index++)
        anchor[index] = Double.parseDouble(anchorValue[index]);
    }
    if (version >= 2) {
      netherRandSeed = Long.parseLong(required(header, "nether-rand-seed"));
      netherDistSeed = Long.parseLong(required(header, "nether-dist-seed"));
      nether = flag(header.getOrDefault("nether", "0"));
      pvp = flag(header.getOrDefault("pvp", "1"));
      whiteList = flag(header.getOrDefault("white-list", "0"));
      maxPlayers = Integer.parseInt(header.getOrDefault("max-players", "20"));
      require(maxPlayers >= 1 && maxPlayers <= 256, "max-players must be 1..256");
      viewDistance = Integer.parseInt(header.getOrDefault("view-distance", "10"));
      onlineMode = flag(header.getOrDefault("online-mode", "0"));
      String startValue = header.getOrDefault("start", "twin"), seedValue = header.getOrDefault("level-seed", "seed");
      require(startValue.equals("twin") || startValue.equals("server"), "start is twin or server");
      require(seedValue.equals("seed") || seedValue.equals("none"), "level-seed is seed or none");
      ownStart = startValue.equals("server");
      noSeed = seedValue.equals("none");
      priorRun = flag(header.getOrDefault("prior-run", "0"));
      lowMemory = flag(header.getOrDefault("low-memory", "0"));
      require(ownStart || !lowMemory, "low-memory needs start server, which looks at the memory");
      require(ownStart || !noSeed, "level-seed none needs start server, which draws the seed");
      require(version == 2 || !ownStart && !priorRun && !onlineMode && viewDistance == 10,
          "start, prior-run, online-mode and view-distance need lockstep-script 2");
      time = longs(header.get("time"), 1);
      rain = longs(header.get("rain"), 2);
      thunder = longs(header.get("thunder"), 2);
      spawn = longs(header.get("spawn"), 3);
      // A new world starts at time 0 with zero weather timers (new WorldInfo(seed, name)); any
      // other start is a level.dat, and the World constructor then takes the spawn from it.
      require(spawn != null || rain == null && thunder == null && (time == null || time[0] == 0),
          "time, rain and thunder other than a new world's come from a level.dat: add spawn X Y Z");
      require(!ownStart || spawn == null, "start server finds no level.dat: drop spawn");
    } else {
      netherRandSeed = netherDistSeed = 0L;
      nether = pvp = whiteList = onlineMode = ownStart = noSeed = priorRun = lowMemory = false;
      maxPlayers = 20;
      viewDistance = 10;
      time = rain = thunder = spawn = null;
    }
    if (version >= 4) {
      endRandSeed = Long.parseLong(required(header, "end-rand-seed"));
      endDistSeed = Long.parseLong(required(header, "end-dist-seed"));
      end = flag(header.getOrDefault("end", "0"));
      structures = flag(header.getOrDefault("structures", "1"));
      levelType = header.getOrDefault("level-type", "default");
      require(java.util.Arrays.asList("default", "flat", "default_1_1").contains(levelType),
          "level-type must be default, flat or default_1_1: " + levelType);
      gamemode = Integer.parseInt(header.getOrDefault("gamemode", "0"));
      require(gamemode == 0 || gamemode == 1, "gamemode must be 0 or 1");
      difficulty = Integer.parseInt(header.getOrDefault("difficulty", mobs ? "1" : "0"));
      require(difficulty >= 0 && difficulty <= 3, "difficulty must be 0..3");
      // 1.2.5 startServer keeps its random seed when level-seed parses to 0
      require(seed != 0, "a 1.2.5 server turns level-seed 0 into a random seed");
    } else {
      endRandSeed = endDistSeed = 0L;
      end = false;
      structures = true;
      levelType = "default";
      gamemode = 0;
      // Beta 1.7.3 has no difficulty property: initWorld sets difficultySetting to
      // spawn-monsters ? 1 : 0 and nothing else writes it.
      require(!header.containsKey("difficulty"),
          "a Beta 1.7.3 server's difficulty is spawn-monsters ? 1 : 0; drop the difficulty key");
      difficulty = mobs ? 1 : 0;
    }
    modded = version == 3 || version >= 4 && !loaders.isEmpty();
    modSeed = modded ? Long.valueOf(Long.parseLong(required(header, "mod-seed"))) : null;
    modConfig = modded ? required(header, "mod-config") : null;
    require(modded || loaders.isEmpty() && mods.isEmpty(),
        "loader and mod lines need lockstep-script 3 or modded lockstep-script 4");
    if (modded) {
      require(!loaders.isEmpty(), "a modded script names its loader");
      require(modConfig.matches("[0-9a-f]{64}"), "mod-config is a sha256");
      for (String entry : concat(loaders, mods))
        require(entry.matches("[a-z0-9.+-]+ [0-9a-f]{64}"), "loader and mod lines are ID SHA256: " + entry);
      List<String> sortedMods = new ArrayList<>(mods);
      java.util.Collections.sort(sortedMods);
      require(sortedMods.equals(mods), "mod lines are sorted by id");
    }
    for (String key : header.keySet())
      require(keys(version).contains(key), "unknown version-" + version + " header key: " + key);
    require(version == 1 || preload == 196, "a version-2 script preloads 196 blocks, as initWorld does");
    require(preload >= 0 && preload <= 196, "preload must be 0..196 blocks (the server uses 196)");
    require(ticks >= 0 && digestEvery > 0 && observeEvery > 0,
        "ticks, digest-every and observe-every are out of range");
  }

  private static final java.util.Set<String> V1_KEYS = keySet("seed", "rand-seed", "dist-seed",
      "math-seed", "entity-seed", "container-seed", "mobs", "preload", "anchor", "ticks", "digest-every",
      "observe-every");
  /** Keys each version adds; a header key no version up to the script's own adds fails the parse. */
  private static final java.util.Set<String> V2_KEYS = keySet("nether-rand-seed", "nether-dist-seed",
      "nether", "pvp", "animals", "time", "rain", "thunder", "spawn", "max-players", "white-list", "view-distance",
      "online-mode", "start", "level-seed", "prior-run", "low-memory"),
      V3_KEYS = keySet("mod-config", "mod-seed"),
      V4_KEYS = keySet("end-rand-seed", "end-dist-seed", "end", "structures", "level-type", "gamemode",
          "difficulty");

  private static java.util.Set<String> keySet(String... values) {
    return Collections.unmodifiableSet(new java.util.HashSet<>(java.util.Arrays.asList(values)));
  }

  /** Every single-valued header key of a version ({@code loader} and {@code mod} are repeatable lines). */
  static java.util.Set<String> keys(int version) {
    java.util.Set<String> keys = new java.util.HashSet<>(V1_KEYS);
    if (version <= 2) {
      keys.add("observe-light-updates");
      keys.add("observe-tiles");
    }
    if (version >= 2)
      keys.addAll(V2_KEYS);
    if (version >= 3)
      keys.addAll(V3_KEYS);
    if (version >= 4)
      keys.addAll(V4_KEYS);
    return keys;
  }

  static LockstepScript parse(String text) {
    String[] lines = text.split("\n");
    require(lines.length > 0, "empty script");
    String magic = lines[0].trim();
    require(magic.equals(MAGIC) || magic.equals(MAGIC_2) || magic.equals(MAGIC_3) || magic.equals(MAGIC_4),
        "missing lockstep-script 1, 2, 3 or 4");
    Map<String, String> header = new TreeMap<>();
    List<String> loaders = new ArrayList<>(), mods = new ArrayList<>();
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
      if (line.startsWith("loader ") || line.startsWith("mod ")) { // repeatable version-3 keys
        (line.startsWith("loader ") ? loaders : mods).add(line.substring(space + 1).trim());
        continue;
      }
      require(header.put(line.substring(0, space), line.substring(space + 1).trim()) == null,
          "duplicate header key: " + line);
    }
    int parsed = magic.equals(MAGIC) ? 1 : magic.equals(MAGIC_2) ? 2 : magic.equals(MAGIC_3) ? 3 : 4;
    LockstepScript script = new LockstepScript(parsed, text, header, loaders, mods);
    for (String[] row : rows) {
      int[] ticks = range(row[0], true);
      String[] op = new String[row.length - 1];
      System.arraycopy(row, 1, op, 0, op.length);
      for (int tick = ticks[0]; tick <= ticks[1]; tick += ticks[2]) {
        // tick 0: the save-file fault inputs that run before any World reads the level.dat
        boolean setup = tick == 0 && op.length > 0 && (op[0].equals("nbt") || op[0].equals("fault-file"));
        require(setup || tick >= 1 && tick <= script.ticks, "input tick out of range: " + tick);
        List<String[]> list = script.inputs.computeIfAbsent(tick, key -> new ArrayList<>());
        // a client range: world inputs never have one, their first argument is an x offset
        if (script.version < 2 || op.length < 2 || !op[1].contains("..")) {
          list.add(op);
          continue;
        }
        int[] players = range(op[1], false);
        for (int player = players[0]; player <= players[1]; player++) {
          String[] each = op.clone();
          each[1] = Integer.toString(player);
          if (op[0].equals("login"))
            each[2] = op[2] + player;
          list.add(each);
        }
      }
    }
    return script;
  }

  /**
   * A tick or client field: {@code N}, {@code A..B} or, for ticks, {@code A..B/S}. A range expands
   * to one input per value in ascending order, in the file position of its line; a client range
   * of {@code login} appends each index to the name. Returns first, last and step.
   */
  private static int[] range(String field, boolean tick) {
    int dots = field.indexOf("..");
    if (dots < 0) {
      int value = Integer.parseInt(field);
      return new int[] {value, value, 1};
    }
    int slash = field.indexOf('/');
    require(tick || slash < 0, "a client range has no step: " + field);
    int first = Integer.parseInt(field.substring(0, dots));
    int last = Integer.parseInt(field.substring(dots + 2, slash < 0 ? field.length() : slash));
    int step = slash < 0 ? 1 : Integer.parseInt(field.substring(slash + 1));
    require(first <= last && step > 0, "empty range: " + field);
    return new int[] {first, last, step};
  }

  List<String[]> inputs(int tick) {
    List<String[]> rows = inputs.get(tick);
    return rows == null ? Collections.<String[]>emptyList() : rows;
  }

  private static List<String> concat(List<String> left, List<String> right) {
    List<String> all = new ArrayList<>(left);
    all.addAll(right);
    return all;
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
