package net.minecraft.src;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Parsed {@code client-script 1} (docs/reference/client-simulation.md). Header lines are {@code key value};
 * input lines are {@code @ TICK OP ARGS...}; {@code #} starts a comment. Tick 0 inputs are world
 * setup applied after the world is loaded and before the first tick.
 */
final class ClientstepScript {
  static final int MAX_TICKS = 5999; // Minecraft.runTick starts ThreadCheckHasPaid at ticksRan 6000
  long seed, randSeed, distSeed, mathSeed, entitySeed, containerSeed, displaySeed;
  String world, render;
  /** Connect mode: the session name; spawn and time are the server's level.dat (ClientstepServer). */
  String player = "Worldline";
  int difficulty, ticks, digestEvery, radius;
  int trace = 1;
  private final Map<Integer, List<String[]>> inputs = new TreeMap<>();

  static ClientstepScript parse(String text) {
    ClientstepScript script = new ClientstepScript();
    Map<String, String> header = new TreeMap<>();
    boolean first = true;
    for (String raw : text.split("\n")) {
      int hash = raw.indexOf('#');
      String line = (hash >= 0 ? raw.substring(0, hash) : raw).trim();
      if (line.isEmpty())
        continue;
      if (first) {
        require(line.equals("client-script 1"), "first line must be 'client-script 1'");
        first = false;
        continue;
      }
      String[] part = line.split("\\s+");
      if (part[0].equals("@")) {
        require(part.length >= 3, "input needs a tick and an op: " + line);
        int tick = Integer.parseInt(part[1]);
        String[] op = new String[part.length - 2];
        System.arraycopy(part, 2, op, 0, op.length);
        script.inputs.computeIfAbsent(tick, key -> new ArrayList<>()).add(op);
      } else {
        require(part.length == 2, "header line must be 'key value': " + line);
        require(header.put(part[0], part[1]) == null, "duplicate header key " + part[0]);
      }
    }
    require(!first, "empty script");
    script.seed = number(header, "seed");
    script.world = text(header, "world");
    require(script.world.equals("flat") || script.world.equals("generated") || script.world.equals("connect"),
        "world is flat, generated or connect");
    if (script.connect()) {
      String name = header.remove("player");
      if (name != null)
        script.player = name;
      String fixture = header.remove("fixture");
      require(fixture == null || fixture.equals("wire"), "fixture is wire");
      String nether = header.remove("nether");
      require(nether == null || nether.equals("true") || nether.equals("false"), "nether is true or false");
      String monsters = header.remove("monsters");
      require(monsters == null || monsters.equals("true") || monsters.equals("false"), "monsters is true or false");
      String gamemode = header.remove("gamemode");
      require(gamemode == null || gamemode.equals("0") || gamemode.equals("1"), "gamemode is 0 or 1");
      String spawn = header.remove("spawn"), time = header.remove("time");
      require(spawn == null || spawn.matches("-?\\d+,-?\\d+,-?\\d+"), "spawn is X,Y,Z");
      require(time == null || spawn != null && time.matches("\\d+"), "time needs a spawn (a level.dat)");
    }
    script.render = text(header, "render");
    require(script.render.equals("frames") || script.render.equals("none"), "render is frames or none");
    script.randSeed = number(header, "rand-seed");
    script.distSeed = number(header, "dist-seed");
    script.mathSeed = number(header, "math-seed");
    script.entitySeed = number(header, "entity-seed");
    script.containerSeed = number(header, "container-seed");
    script.displaySeed = number(header, "display-seed");
    script.difficulty = (int) number(header, "difficulty");
    script.ticks = (int) number(header, "ticks");
    script.digestEvery = (int) number(header, "digest-every");
    script.radius = (int) number(header, "entity-radius");
    String traceVersion = header.remove("trace");
    if (traceVersion != null) {
      script.trace = Integer.parseInt(traceVersion);
      require(script.trace >= 1 && script.trace <= 5, "trace is 1 to 5");
    }
    require(script.difficulty >= 0 && script.difficulty <= 3, "difficulty is 0..3");
    require(script.ticks >= 1 && script.ticks <= MAX_TICKS, "ticks is 1.." + MAX_TICKS);
    require(script.digestEvery >= 1, "digest-every must be positive");
    require(header.isEmpty(), "unknown header keys " + header.keySet());
    for (int tick : script.inputs.keySet())
      require(tick >= 0 && tick <= script.ticks, "input tick out of range: " + tick);
    return script;
  }

  /** {@code world connect}: the client joins the official dedicated server instead of a save. */
  boolean connect() {
    return world.equals("connect");
  }

  List<String[]> inputs(int tick) {
    return inputs.getOrDefault(tick, Collections.emptyList());
  }

  private static long number(Map<String, String> header, String key) {
    return Long.parseLong(text(header, key));
  }

  private static String text(Map<String, String> header, String key) {
    String value = header.remove(key);
    require(value != null, "missing header key " + key);
    return value;
  }

  static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalArgumentException(message);
  }
}
