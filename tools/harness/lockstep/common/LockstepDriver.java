import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic single-threaded server lockstep loop shared by the mapped and official twins.
 *
 * <p>Usage: {@code <Twin>Main SCRIPT TRACE WORLD_DIR}, started through LockstepLauncher so every
 * game {@code new Random()} is seeded (LockstepRandom). The JVM needs
 * {@code --add-opens java.base/java.util=ALL-UNNAMED --add-opens java.base/java.lang=ALL-UNNAMED}
 * so the driver can seed Math.random() and read java.util.Random state. Each tick mirrors
 * MinecraftServer.doTick for the overworld: World.tick, lighting drain, updateEntities, then the
 * script inputs for that tick (where the server handles network packets), then the player-manager
 * and entity-tracker tail.
 */
final class LockstepDriver {
  private LockstepDriver() {
  }

  static void run(String[] arguments, LockstepGame game) throws Exception {
    LockstepScript.require(arguments.length == 3, "usage: SCRIPT TRACE WORLD_DIR");
    String text = new String(Files.readAllBytes(Path.of(arguments[0])), StandardCharsets.UTF_8);
    LockstepScript script = LockstepScript.parse(text);
    LockstepSeeds.configure(script);
    LockstepRandom.configure(script, game);
    try (LockstepTrace trace = new LockstepTrace(Path.of(arguments[1]))) {
      trace.line("script " + HexDigest.sha256Hex(text.getBytes(StandardCharsets.UTF_8)));
      trace.line("seeds world=" + script.seed + " rand=" + script.randSeed + " dist="
          + script.distSeed + " math=" + script.mathSeed + " entity=" + script.entitySeed
          + " container=" + script.containerSeed);
      trace.line("config mobs=" + (script.mobs ? 1 : 0) + " preload=" + script.preload + " ticks="
          + script.ticks + " digest-every=" + script.digestEvery);
      game.create(script, new File(arguments[2]));
      int[] spawn = game.spawn();
      trace.line("spawn " + spawn[0] + " " + spawn[1] + " " + spawn[2]);
      for (int dx = -script.preload; dx <= script.preload; dx += 16)
        for (int dz = -script.preload; dz <= script.preload; dz += 16)
          game.preload(spawn[0] + dx >> 4, spawn[2] + dz >> 4);
      if (script.anchored) {
        double x = spawn[0] + script.anchor[0], y = script.anchor[1], z = spawn[2] + script.anchor[2];
        int id = game.anchor(x, y, z);
        trace.line("anchor " + id + " " + LockstepObserver.bits(x) + " " + LockstepObserver.bits(y)
            + " " + LockstepObserver.bits(z));
      }
      LockstepObserver observer = new LockstepObserver(game, trace);
      trace.line("setup " + observer.summary());
      observer.observe();
      observer.chunkHashes();
      observer.digest(0);
      for (int tick = 1; tick <= script.ticks; tick++) {
        game.tickWorld();
        List<String> applied = new ArrayList<>();
        for (String[] input : script.inputs(tick))
          applied.add(apply(game, spawn, input));
        game.tickTail();
        trace.line("t " + tick + " " + observer.summary());
        applied.forEach(trace::line);
        observer.observe();
        if (tick % script.digestEvery == 0 || tick == script.ticks)
          observer.digest(tick);
      }
      System.out.println("LOCKSTEP_TRACE_SHA256=" + trace.finish());
    }
  }

  private static String apply(LockstepGame game, int[] spawn, String[] op) {
    int x = spawn[0] + Integer.parseInt(op[1]), z = spawn[2] + Integer.parseInt(op[3]);
    int y = op[2].startsWith("~") ? game.height(x, z) + Integer.parseInt(op[2].substring(1))
        : Integer.parseInt(op[2]);
    String at = op[0] + " " + x + " " + y + " " + z;
    switch (op[0]) {
      case "set":
        return echo(at + " " + op[4] + " " + op[5], game.set(x, y, z, i(op[4]), i(op[5])));
      case "fluid":
        int fluid = op[4].equals("water") ? 8 : op[4].equals("lava") ? 10 : -1;
        LockstepScript.require(fluid > 0, "fluid must be water or lava");
        return echo(at + " " + fluid, game.set(x, y, z, fluid, 0));
      case "use":
        return echo(at + " " + op[4] + " " + op[5] + " " + op[6] + " " + op[7],
            game.use(x, y, z, i(op[4]), i(op[5]), i(op[6]), i(op[7])));
      case "ignite":
        return echo(at + " " + op[4], game.use(x, y, z, i(op[4]), 259, 1, 0));
      case "break":
        return echo(at, game.dig(x, y, z));
      case "spawn":
        return echo(at + " " + op[4] + " " + op[5],
            game.spawnEntity(op[4], x + 0.5D, y, z + 0.5D, Float.parseFloat(op[5])));
      case "item":
        return echo(at + " " + op[4] + " " + op[5] + " " + op[6],
            game.spawnItem(x + 0.5D, y + 0.5D, z + 0.5D, i(op[4]), i(op[5]), i(op[6])));
      default:
        throw new IllegalArgumentException("unknown input op: " + op[0]);
    }
  }

  private static String echo(String text, boolean result) {
    return "i " + text + " " + (result ? 1 : 0);
  }

  private static int i(String value) {
    return Integer.parseInt(value);
  }
}
