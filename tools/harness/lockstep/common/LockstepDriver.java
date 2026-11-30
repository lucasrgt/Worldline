import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Deterministic single-threaded server lockstep loop shared by the mapped and official twins.
 *
 * <p>Usage: {@code <Twin>Main SCRIPT TRACE WORLD_DIR}, started through LockstepLauncher under
 * LockstepAgent so every game {@code new Random()} is seeded (LockstepRandom). The JVM needs
 * {@code --add-opens java.base/java.util=ALL-UNNAMED --add-opens java.base/java.lang=ALL-UNNAMED}
 * so the driver can seed Math.random() and read java.util.Random state. Each tick mirrors
 * MinecraftServer.doTick: World.tick, lighting drain, updateEntities (per ticked world), then the
 * script inputs for that tick (where the server handles network packets), then the player-manager
 * and entity-tracker tail. Version-2 scripts also run the real NetworkListenThread loop over
 * socketless client connections (LockstepClient) and the console command queue.
 *
 * <p>World inputs run through LockstepWorldInputs, client inputs through LockstepPlayerInputs
 * and LockstepDigging; LockstepPlayerLine writes each client's {@code p} line.
 */
final class LockstepDriver {
  private final LockstepGame game;
  private final LockstepScript script;
  private final LockstepTrace trace;
  private final List<LockstepClient> clients = new ArrayList<>();
  private final LockstepDigging digging;
  private int[] spawn, netherSpawn;
  private LockstepWorldInputs worlds;
  private LockstepPlayerInputs players;

  private LockstepDriver(LockstepGame game, LockstepScript script, LockstepTrace trace) {
    this.game = game;
    this.script = script;
    this.trace = trace;
    digging = new LockstepDigging(game);
  }

  static void run(String[] arguments, LockstepGame game) throws Exception {
    LockstepScript.require(arguments.length == 3, "usage: SCRIPT TRACE WORLD_DIR");
    String text = new String(Files.readAllBytes(Path.of(arguments[0])), StandardCharsets.UTF_8);
    LockstepScript script = LockstepScript.parse(text);
    LockstepSeeds.configure(script);
    LockstepRandom.configure(script, game);
    try (LockstepTrace trace = new LockstepTrace(Path.of(arguments[1]), script.version)) {
      new LockstepDriver(game, script, trace).run(text, new File(arguments[2]));
      System.out.println("LOCKSTEP_TRACE_SHA256=" + trace.finish());
    }
  }

  private void run(String text, File directory) throws Exception {
    boolean v2 = script.version >= 2;
    trace.line("script " + HexDigest.sha256Hex(text.getBytes(StandardCharsets.UTF_8)));
    trace.line("seeds world=" + script.seed + " rand=" + script.randSeed + " dist="
        + script.distSeed + " math=" + script.mathSeed + " entity=" + script.entitySeed
        + " container=" + script.containerSeed);
    if (v2)
      trace.line("seeds2 nether-rand=" + script.netherRandSeed + " nether-dist=" + script.netherDistSeed);
    trace.line("config mobs=" + (script.mobs ? 1 : 0) + " preload=" + script.preload + " ticks="
        + script.ticks + " digest-every=" + script.digestEvery);
    if (v2)
      trace.line("config2 nether=" + (script.nether ? 1 : 0) + " pvp=" + (script.pvp ? 1 : 0) + " time="
          + Arrays.toString(script.time) + " rain=" + Arrays.toString(script.rain) + " thunder="
          + Arrays.toString(script.thunder));
    if (script.version == 3) {
      LockstepScript.require(LockstepLoaderHooks.pinned().equals(LockstepLoaderHooks.pinned(script)),
          "the script's loader and mod lines differ from the run's pinned archives " + LockstepLoaderHooks.pinned());
      script.loaders.forEach(loader -> trace.line("loader " + loader));
      script.mods.forEach(mod -> trace.line("mod " + mod));
      trace.line("mod-config " + script.modConfig);
      trace.line("mod-seed " + script.modSeed);
    }
    if (v2) // read by the twin through PropertyManager, as MinecraftServer.startServer does
      Files.writeString(directory.toPath().resolve("server.properties"), "level-name=world\nlevel-seed="
          + script.seed + "\nonline-mode=false\nallow-nether=" + script.nether + "\npvp=" + script.pvp
          + "\nspawn-monsters=" + script.mobs + "\nspawn-animals=" + script.mobs
          + "\nallow-flight=false\nview-distance=10\nmax-players=20\nwhite-list=false\nserver-ip=\n"
          + "server-port=25565\n", StandardCharsets.UTF_8);
    game.create(script, directory);
    spawn = game.spawn();
    trace.line("spawn " + spawn[0] + " " + spawn[1] + " " + spawn[2]);
    if (v2) {
      game.select(-1);
      netherSpawn = game.spawn();
      trace.line("spawn-1 " + netherSpawn[0] + " " + netherSpawn[1] + " " + netherSpawn[2]);
      game.select(0);
    }
    worlds = new LockstepWorldInputs(game, script, spawn, netherSpawn);
    players = new LockstepPlayerInputs(game, clients, worlds, digging);
    preload(spawn);
    if (script.nether) {
      game.select(-1);
      preload(netherSpawn);
      for (int dimension : game.extraDimensions()) {
        game.select(dimension);
        preload(game.spawn());
      }
      game.select(0);
    }
    if (script.anchored && v2) {
      // the anchor is an op client like any other, accepted before the first tick
      LockstepConnection connection = new LockstepConnection(clients.size(), "anchor");
      clients.add(new LockstepClient(connection));
      game.connect(connection, true);
      game.actor(connection);
    } else if (script.anchored) {
      double x = spawn[0] + script.anchor[0], y = script.anchor[1], z = spawn[2] + script.anchor[2];
      int id = game.anchor(x, y, z);
      trace.line("anchor " + id + " " + LockstepObserver.bits(x) + " " + LockstepObserver.bits(y)
          + " " + LockstepObserver.bits(z));
    }
    if (script.version == 3)
      LockstepRegistry.snapshot(game, trace);
    LockstepObserver observer = new LockstepObserver(game, trace, script.version == 3);
    LockstepObserver nether = script.nether ? new LockstepObserver(game, trace, script.version == 3) : null;
    trace.line("setup " + observer.summary());
    observer.observe();
    observer.chunkHashes();
    observer.digest(0);
    if (nether != null) {
      game.select(-1);
      trace.line("w -1 " + nether.summary());
      nether.observe();
      nether.chunkHashes();
      nether.digest(0);
      game.select(0);
    }
    for (int tick = 1; tick <= script.ticks; tick++) {
      game.tickWorld();
      List<String> applied = new ArrayList<>();
      for (String[] input : script.inputs(tick))
        applied.add(apply(input));
      if (v2) {
        for (LockstepClient client : clients)
          digging.tick(client);
        for (LockstepClient client : clients)
          client.idle(game::cell);
        game.network();
      }
      game.tickTail();
      for (LockstepClient client : clients) {
        if (script.version == 3 && client.modPackets == null)
          client.modPackets = new ArrayList<>();
        client.read();
      }
      boolean digest = tick % script.digestEvery == 0 || tick == script.ticks;
      trace.line("t " + tick + " " + observer.summary());
      applied.forEach(trace::line);
      observer.observe();
      if (digest)
        observer.digest(tick);
      if (nether != null) {
        game.select(-1);
        trace.line("w -1 " + nether.summary());
        nether.observe();
        if (digest)
          nether.digest(tick);
        game.select(0);
      }
      for (LockstepClient client : clients) {
        trace.line(LockstepPlayerLine.line(client, game));
        if (client.modPackets != null) {
          client.modPackets.forEach(trace::line);
          client.modPackets.clear();
        }
      }
    }
  }

  private void preload(int[] center) {
    for (int dx = -script.preload; dx <= script.preload; dx += 16)
      for (int dz = -script.preload; dz <= script.preload; dz += 16)
        game.preload(center[0] + dx >> 4, center[2] + dz >> 4);
  }

  private String apply(String[] input) {
    if (script.version >= 2 && LockstepPlayerInputs.OPS.contains(input[0]))
      return players.apply(input);
    return worlds.apply(input);
  }
}
