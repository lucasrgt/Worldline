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
  static final int MAX_TICKS = 20000; // past tick 6000 the login check meets ClientstepPaidCheck
  long seed, randSeed, distSeed, mathSeed, entitySeed, containerSeed, displaySeed, modSeed;
  String world, render, modConfig;
  /** Connect mode: the session name; spawn and time are the server's level.dat (ClientstepServer). */
  String player = "Worldline";
  int difficulty, ticks, digestEvery, radius;
  int trace = 1;
  String soundSeam = "off";
  boolean awtSeam;
  boolean occlusion;
  boolean modded, observeSoundParams;
  final List<String> loaders = new ArrayList<String>();
  final List<String> mods = new ArrayList<String>();
  private final Map<Integer, List<String[]>> inputs = new TreeMap<Integer, List<String[]>>();

  static ClientstepScript parse(String text) {
    ClientstepScript script = new ClientstepScript();
    Map<String, String> header = new TreeMap<String, String>();
    boolean first = true;
    for (String raw : text.split("\n")) {
      int hash = raw.indexOf('#');
      String line = (hash >= 0 ? raw.substring(0, hash) : raw).trim();
      if (line.isEmpty())
        continue;
      if (first) {
        require(line.equals("client-script 1") || line.equals("client-script 2"),
            "first line must be 'client-script 1' or 'client-script 2'");
        script.modded = line.equals("client-script 2");
        first = false;
        continue;
      }
      String[] part = line.split("\\s+");
      if (part[0].equals("@")) {
        require(part.length >= 3, "input needs a tick and an op: " + line);
        int tick = Integer.parseInt(part[1]);
        String[] op = new String[part.length - 2];
        System.arraycopy(part, 2, op, 0, op.length);
        List<String[]> list = script.inputs.get(Integer.valueOf(tick));
        if (list == null) {
          list = new ArrayList<String[]>();
          script.inputs.put(Integer.valueOf(tick), list);
        }
        list.add(op);
      } else if (part[0].equals("loader") || part[0].equals("mod")) {
        require(script.modded, part[0] + " header needs client-script 2");
        require(part.length == 3 && part[2].matches("[0-9a-f]{64}"),
            part[0] + " header must be '" + part[0] + " id sha256': " + line);
        (part[0].equals("loader") ? script.loaders : script.mods).add(part[1] + " " + part[2]);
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
    String soundParams = header.remove("observe-sound-params");
    if (soundParams != null) {
      require(soundParams.equals("0") || soundParams.equals("1"), "observe-sound-params is 0 or 1");
      script.observeSoundParams = soundParams.equals("1");
    }
    String soundSeam = header.remove("sound-seam");
    if (soundSeam != null) {
      require(soundSeam.equals("off") || soundSeam.equals("above")
          || soundSeam.equals("below") || soundSeam.equals("both"),
          "sound-seam is off, above, below or both");
      script.soundSeam = soundSeam;
    }
    String occlusion = header.remove("occlusion");
    if (occlusion != null) {
      require(occlusion.equals("on"), "occlusion is on or left out");
      script.occlusion = true;
    }
    String awtSeam = header.remove("awt-seam");
    if (awtSeam != null) {
      require(awtSeam.equals("on") || awtSeam.equals("off"), "awt-seam is on or off");
      script.awtSeam = awtSeam.equals("on");
    }
    if (script.modded) {
      require(!script.loaders.isEmpty(), "client-script 2 needs at least one loader line");
      script.modConfig = text(header, "mod-config");
      require(script.modConfig.matches("[0-9a-f]{64}"), "mod-config must be a sha256 hex digest");
      script.modSeed = number(header, "mod-seed");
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

  boolean soundAbove() {
    return soundSeam.equals("above") || soundSeam.equals("both");
  }

  boolean soundBelow() {
    return soundSeam.equals("below") || soundSeam.equals("both");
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
