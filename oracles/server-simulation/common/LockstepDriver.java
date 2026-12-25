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
  private int[] spawn, netherSpawn, endSpawn;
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
    String text = new String(Files.readAllBytes(java.nio.file.Paths.get(arguments[0])),
        StandardCharsets.UTF_8);
    LockstepScript script = LockstepScript.parse(text);
    if (script.observeLight) LockstepLightSteps.enable(game.lightAccess());
    LockstepSeeds.configure(script);
    LockstepRandom.configure(script, game);
    try (LockstepTrace trace = new LockstepTrace(java.nio.file.Paths.get(arguments[1]),
        script.version)) {
      try {
        new LockstepDriver(game, script, trace).run(text, new File(arguments[2]));
      } finally {
        game.finish();
      }
      System.out.println("LOCKSTEP_TRACE_SHA256=" + trace.finish());
    }
  }

  private void run(String text, File directory) throws Exception {
    boolean v2 = script.version >= 2, v4 = script.version >= 4;
    trace.line("script " + HexDigest.sha256Hex(text.getBytes(StandardCharsets.UTF_8)));
    trace.line("seeds world=" + script.seed + " rand=" + script.randSeed + " dist="
        + script.distSeed + " math=" + script.mathSeed + " entity=" + script.entitySeed
        + " container=" + script.containerSeed);
    if (v2)
      trace.line("seeds2 nether-rand=" + script.netherRandSeed + " nether-dist=" + script.netherDistSeed
          + (v4 ? " end-rand=" + script.endRandSeed + " end-dist=" + script.endDistSeed : ""));
    trace.line("config mobs=" + (script.mobs ? 1 : 0)
        + (script.animals != script.mobs ? " animals=" + (script.animals ? 1 : 0) : "")
        + " preload=" + script.preload + " ticks=" + script.ticks + " digest-every=" + script.digestEvery
        + (script.observeEvery > 1 ? " observe-every=" + script.observeEvery : ""));
    if (v4)
      trace.line("config2 nether=" + (script.nether ? 1 : 0) + " end=" + (script.end ? 1 : 0) + " pvp="
          + (script.pvp ? 1 : 0) + " level-type=" + script.levelType + " structures="
          + (script.structures ? 1 : 0) + " gamemode=" + script.gamemode + " difficulty=" + script.difficulty
          + " time=" + Arrays.toString(script.time) + " rain=" + Arrays.toString(script.rain) + " thunder="
          + Arrays.toString(script.thunder) + propertiesSuffix());
    else if (v2)
      trace.line("config2 nether=" + (script.nether ? 1 : 0) + " pvp=" + (script.pvp ? 1 : 0) + " time="
          + Arrays.toString(script.time) + " rain=" + Arrays.toString(script.rain) + " thunder="
          + Arrays.toString(script.thunder) + propertiesSuffix());
    if (script.modded) {
      LockstepScript.require(LockstepLoaderHooks.pinned().equals(LockstepLoaderHooks.pinned(script)),
          "the script's loader and mod lines differ from the run's pinned archives " + LockstepLoaderHooks.pinned());
      script.loaders.forEach(loader -> trace.line("loader " + loader));
      script.mods.forEach(mod -> trace.line("mod " + mod));
      trace.line("mod-config " + script.modConfig);
      trace.line("mod-seed " + script.modSeed);
    }
    if (v2) // read by the twin through PropertyManager, as MinecraftServer.startServer does
      Files.write(directory.toPath().resolve("server.properties"),
          serverProperties(v4).getBytes(StandardCharsets.UTF_8));
    LockstepFaults.configure(script, directory);
    if (script.onlineMode)
      LockstepLoginService.start();
    if (!create(directory))
      return;
    spawn = game.spawn();
    trace.line("spawn " + spawn[0] + " " + spawn[1] + " " + spawn[2]);
    if (v2) {
      game.select(-1);
      netherSpawn = game.spawn();
      trace.line("spawn-1 " + netherSpawn[0] + " " + netherSpawn[1] + " " + netherSpawn[2]);
      if (v4) {
        game.select(1);
        endSpawn = game.spawn();
        trace.line("spawn1 " + endSpawn[0] + " " + endSpawn[1] + " " + endSpawn[2]);
      }
      game.select(0);
    }
    worlds = new LockstepWorldInputs(game, script, spawn, netherSpawn, endSpawn);
    players = new LockstepPlayerInputs(game, clients, worlds, digging);
    for (int dimension : game.preloadDimensions(script)) {
      if (dimension != 0)
        game.select(dimension);
      preload(dimension == 0 ? spawn : dimension == -1 ? netherSpawn
          : dimension == 1 && endSpawn != null ? endSpawn : game.spawn());
      if (dimension != 0)
        game.select(0);
    }
    if (script.anchored && v2) {
      // the anchor is an op client like any other, accepted before the first tick
      LockstepConnection connection = new LockstepConnection(clients.size(), "anchor");
      clients.add(new LockstepClient(connection, game.protocol(), game::itemHasWireNbt));
      game.connect(connection, true);
      game.actor(connection);
    } else if (script.anchored) {
      double x = spawn[0] + script.anchor[0], y = script.anchor[1], z = spawn[2] + script.anchor[2];
      int id = game.anchor(x, y, z);
      trace.line("anchor " + id + " " + LockstepObserver.bits(x) + " " + LockstepObserver.bits(y)
          + " " + LockstepObserver.bits(z));
    }
    if (script.modded)
      LockstepRegistry.snapshot(game, trace);
    boolean modTrace = script.modded, tiles = script.version >= 3 || script.observeTiles;
    LockstepObserver observer = new LockstepObserver(game, trace, modTrace, tiles);
    LockstepObserver nether = script.nether ? new LockstepObserver(game, trace, modTrace, tiles) : null;
    LockstepObserver endObs = script.end ? new LockstepObserver(game, trace, modTrace, tiles) : null;
    trace.line("setup " + observer.summary());
    LockstepFaults.setupEchoes().forEach(trace::line);
    observer.observe();
    observer.chunkHashes();
    observer.digest(0);
    observeDim(nether, -1, true, 0);
    observeDim(endObs, 1, true, 0);
    LockstepLoaderHooks.worldLoadTick(game.getClass().getClassLoader());
    for (int tick = 1; tick <= script.ticks; tick++) {
      for (LockstepClient client : clients)
        client.connection.newTick();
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
        if (script.onlineMode)
          LockstepLoginService.finish(game);
      }
      game.tickTail();
      for (LockstepClient client : clients)
        client.connection.endTick(); // the writer threads after the tick (NetworkWriterSchedule)
      for (LockstepClient client : clients) {
        if (modTrace && client.modPackets == null)
          client.modPackets = new ArrayList<>();
        client.read();
      }
      boolean digest = tick % script.digestEvery == 0 || tick == script.ticks;
      if (!digest && tick % script.observeEvery != 0 && applied.isEmpty())
        continue;
      trace.line("t " + tick + " " + observer.summary());
      if (script.observeLight) LockstepLightSteps.write(trace);
      applied.forEach(trace::line);
      observer.observe();
      if (digest)
        observer.digest(tick);
      observeDim(nether, -1, false, digest ? tick : -1);
      observeDim(endObs, 1, false, digest ? tick : -1);
      for (LockstepClient client : clients) {
        trace.line(LockstepPlayerLine.line(client, game, v4));
        if (client.modPackets != null) {
          client.modPackets.forEach(trace::line);
          client.modPackets.clear();
        }
      }
    }
  }

  /** Builds the server; false after a start that ends in the game's own refusal of its view distance. */
  private boolean create(File directory) throws Exception {
    LockstepOwnStart log = script.ownStart ? LockstepOwnStart.listen() : null;
    boolean refused = script.viewDistance < 3 || script.viewDistance > 15;
    try {
      if (script.priorRun)
        priorRun(directory);
      game.create(script, directory);
    } catch (IllegalArgumentException error) { // the PlayerManager constructor
      if (!refused)
        throw error;
      trace.line("start refused " + error.getMessage());
      return false;
    }
    LockstepScript.require(!refused, "the server took view distance " + script.viewDistance);
    if (log != null)
      log.lines().forEach(trace::line);
    return true;
  }

  /** A server that stood before this one: it generates its start region, saves it and stops. */
  private void priorRun(File directory) throws Exception {
    LockstepScript.require(script.inputs(0).isEmpty(), "tick-0 inputs edit a save that no server wrote yet");
    game.create(script, directory);
    preload(game.spawn());
    game.stop();
    LockstepRandom.restart();
  }

  private void observeDim(LockstepObserver obs, int dim, boolean setup, int digestTick) throws Exception {
    if (obs == null)
      return;
    game.select(dim);
    trace.line("w " + dim + " " + obs.summary());
    obs.observe();
    if (setup)
      obs.chunkHashes();
    if (digestTick >= 0)
      obs.digest(digestTick);
    game.select(0);
  }

  private String part(String name) {
    try {
      return game.part(name);
    } catch (java.io.IOException error) {
      throw new java.io.UncheckedIOException(error);
    }
  }

  /** Properties other than the values every earlier script has end the config2 line. */
  private String propertiesSuffix() {
    return (script.maxPlayers != 20 ? " max-players=" + script.maxPlayers : "")
        + (script.whiteList ? " white-list=1" : "")
        + (script.viewDistance != 10 ? " view-distance=" + script.viewDistance : "")
        + (script.onlineMode ? " online-mode=1" : "") + (script.ownStart ? " start=server" : "")
        + (script.priorRun ? " prior-run=1" : "") + (script.noSeed ? " level-seed=none" : "")
        + (script.lowMemory ? " low-memory=1" : "");
  }

  private String serverProperties(boolean v4) {
    String base = "level-name=world\nlevel-seed=" + (script.noSeed ? "" : script.seed) + "\nonline-mode="
        + script.onlineMode + "\nallow-nether="
        + script.nether + "\npvp=" + script.pvp + "\nspawn-monsters=" + script.mobs + "\nspawn-animals="
        + script.animals + "\nallow-flight=false\nview-distance=" + script.viewDistance + "\nmax-players="
        + script.maxPlayers + "\nwhite-list=" + script.whiteList + "\n"
        + "server-ip=\nserver-port=" + (script.ownStart ? 0 : 25565) + "\n"; // 0: any free port
    if (!v4)
      return base;
    return base + "level-type=" + script.levelType.toUpperCase(java.util.Locale.ROOT)
        + "\ngenerate-structures=" + script.structures + "\ngamemode=" + script.gamemode + "\ndifficulty="
        + script.difficulty + "\nspawn-npcs=" + script.mobs + "\nmax-build-height=256\nmotd=Worldline\n"
        + "enable-query=false\nenable-rcon=false\n";
  }

  private void preload(int[] center) {
    for (int dx = -script.preload; dx <= script.preload; dx += 16)
      for (int dz = -script.preload; dz <= script.preload; dz += 16)
        game.preload(center[0] + dx >> 4, center[2] + dz >> 4);
  }

  private String apply(String[] input) {
    if ((script.version == 2 || script.version == 3) && LockstepFaults.OPS.contains(input[0]))
      return LockstepFaults.apply(input, spawn);
    if (script.onlineMode && input[0].equals("login-service"))
      return LockstepLoginService.answer(input[1]);
    if (script.version >= 2 && input[0].equals("console")) { // a line typed at the server's own console
      String command = String.join(" ", Arrays.copyOfRange(input, 1, input.length)).replace('_', ' ');
      game.console(command);
      return "i console " + command + " 1";
    }
    if (script.version == 2 && input[0].equals("part"))
      return "i part " + input[1] + " " + part(String.join(" ", Arrays.copyOfRange(input, 1, input.length)));
    if (script.version >= 2 && LockstepPlayerInputs.OPS.contains(input[0]))
      return players.apply(input);
    return worlds.apply(input);
  }
}
