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
 * <p>Usage: {@code <Twin>Main SCRIPT TRACE WORLD_DIR}, started through LockstepLauncher so every
 * game {@code new Random()} is seeded (LockstepRandom). The JVM needs
 * {@code --add-opens java.base/java.util=ALL-UNNAMED --add-opens java.base/java.lang=ALL-UNNAMED}
 * so the driver can seed Math.random() and read java.util.Random state. Each tick mirrors
 * MinecraftServer.doTick: World.tick, lighting drain, updateEntities (per ticked world), then the
 * script inputs for that tick (where the server handles network packets), then the player-manager
 * and entity-tracker tail. Version-2 scripts also run the real NetworkListenThread loop over
 * socketless client connections (LockstepClient) and the console command queue.
 */
final class LockstepDriver {
  private final LockstepGame game;
  private final LockstepScript script;
  private final LockstepTrace trace;
  private final List<LockstepClient> clients = new ArrayList<>();
  private int[] spawn, netherSpawn;

  private LockstepDriver(LockstepGame game, LockstepScript script, LockstepTrace trace) {
    this.game = game;
    this.script = script;
    this.trace = trace;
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
    boolean v2 = script.version == 2;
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
    preload(spawn);
    if (script.nether) {
      game.select(-1);
      preload(netherSpawn);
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
    LockstepObserver observer = new LockstepObserver(game, trace);
    LockstepObserver nether = script.nether ? new LockstepObserver(game, trace) : null;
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
          dig(client);
        for (LockstepClient client : clients)
          client.idle(game::cell);
        game.network();
      }
      game.tickTail();
      for (LockstepClient client : clients)
        client.read();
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
      for (LockstepClient client : clients)
        player(client);
    }
  }

  private void preload(int[] center) {
    for (int dx = -script.preload; dx <= script.preload; dx += 16)
      for (int dz = -script.preload; dz <= script.preload; dz += 16)
        game.preload(center[0] + dx >> 4, center[2] + dz >> 4);
  }

  private String apply(String[] input) {
    if (script.version == 2 && PLAYER_OPS.contains(input[0]))
      return playerOp(input);
    String[] op = input;
    int dimension = 0;
    if (op[op.length - 1].startsWith("dim=")) {
      LockstepScript.require(script.version == 2, "dim= needs a version-2 script");
      dimension = Integer.parseInt(op[op.length - 1].substring(4));
      LockstepScript.require(dimension == 0 || dimension == -1, "dim must be 0 or -1");
      op = Arrays.copyOf(op, op.length - 1);
    }
    int[] origin = dimension == 0 ? spawn : netherSpawn;
    game.select(dimension);
    try {
      int x = origin[0] + Integer.parseInt(op[1]), z = origin[2] + Integer.parseInt(op[3]);
      int y = op[2].startsWith("~") ? game.height(x, z) + Integer.parseInt(op[2].substring(1))
          : Integer.parseInt(op[2]);
      String suffix = dimension == 0 ? "" : " dim=" + dimension;
      String line = world(op, x, y, z, dimension);
      return line.substring(0, line.length() - 2) + suffix + line.substring(line.length() - 2);
    } finally {
      game.select(0);
    }
  }

  /** One world input at absolute coordinates in the selected world; returns its "i" line. */
  private String world(String[] op, int x, int y, int z, int dimension) {
    String at = op[0] + " " + x + " " + y + " " + z;
    switch (op[0]) {
      case "set":
        return echo(at + " " + op[4] + " " + op[5], game.set(x, y, z, i(op[4]), i(op[5])));
      case "fluid":
        int fluid = op[4].equals("water") ? 8 : op[4].equals("lava") ? 10 : -1;
        LockstepScript.require(fluid > 0, "fluid must be water or lava");
        return echo(at + " " + fluid, game.set(x, y, z, fluid, 0));
      case "use":
        LockstepScript.require(dimension == 0, "use acts through the overworld anchor");
        return echo(at + " " + op[4] + " " + op[5] + " " + op[6] + " " + op[7],
            game.use(x, y, z, i(op[4]), i(op[5]), i(op[6]), i(op[7])));
      case "ignite":
        LockstepScript.require(dimension == 0, "ignite acts through the overworld anchor");
        return echo(at + " " + op[4], game.use(x, y, z, i(op[4]), 259, 1, 0));
      case "break":
        LockstepScript.require(dimension == 0, "break acts through the overworld anchor");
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

  private static final List<String> PLAYER_OPS = List.of("login", "logout", "move", "look", "movelook",
      "flying", "steer", "slot", "dig-start", "dig-finish", "dig-status", "drop", "place", "use-air",
      "attack", "interact", "click", "close", "respawn", "chat", "sneak", "wake", "swing", "sign", "pset",
      "pitem", "pspawn");

  /** Version-2 client input: {@code OP P ARGS}; block offsets are relative to the client's feet cell. */
  private String playerOp(String[] op) {
    int index = i(op[1]);
    if (op[0].equals("login")) {
      LockstepScript.require(!op[2].equals("anchor"), "the name anchor is reserved");
      LockstepScript.require(index == clients.size(), "login " + index + " must be client " + clients.size());
      LockstepConnection connection = new LockstepConnection(index, op[2]);
      clients.add(new LockstepClient(connection));
      game.connect(connection, op[3].equals("1"));
      return "i login " + index + " " + op[2] + " " + op[3] + " 1";
    }
    LockstepScript.require(index >= 0 && index < clients.size(), "no client " + index);
    LockstepClient client = clients.get(index);
    StringBuilder line = new StringBuilder("i ").append(op[0]).append(' ').append(index);
    if (!client.playing())
      return line.append(" 0").toString();
    int bx = floor(client.x), by = floor(client.y), bz = floor(client.z);
    switch (op[0]) {
      case "logout":
        client.disconnect();
        break;
      case "move":
        client.move(client.x + d(op[2]), client.y + d(op[3]), client.z + d(op[4]), op[5].equals("1"));
        line.append(' ').append(LockstepObserver.bits(client.x)).append(' ')
            .append(LockstepObserver.bits(client.y)).append(' ').append(LockstepObserver.bits(client.z));
        break;
      case "look":
        client.look(Float.parseFloat(op[2]), Float.parseFloat(op[3]), op[4].equals("1"));
        break;
      case "movelook": {
        double x = client.x + d(op[2]), y = client.y + d(op[3]), z = client.z + d(op[4]);
        float yaw = Float.parseFloat(op[5]), pitch = Float.parseFloat(op[6]);
        client.x = x;
        client.y = y;
        client.z = z;
        client.yaw = yaw;
        client.pitch = pitch;
        client.moveLook(x, y, y + LockstepClient.EYE, z, yaw, pitch, op[7].equals("1"));
        line.append(' ').append(LockstepObserver.bits(x)).append(' ').append(LockstepObserver.bits(y))
            .append(' ').append(LockstepObserver.bits(z));
        break;
      }
      case "flying":
        client.flying(op[2].equals("1"));
        break;
      case "steer":
        client.steer(d(op[2]), d(op[3]), Float.parseFloat(op[4]), Float.parseFloat(op[5]));
        break;
      case "slot":
        client.selectSlot(i(op[2]));
        line.append(' ').append(op[2]);
        break;
      case "dig-start":
      case "dig-finish":
      case "dig-status": {
        int status = op[0].equals("dig-start") ? 0 : op[0].equals("dig-finish") ? 2 : i(op[2]);
        int first = op[0].equals("dig-status") ? 3 : 2;
        int x = bx + i(op[first]), y = by + i(op[first + 1]), z = bz + i(op[first + 2]), face = i(op[first + 3]);
        client.dig(status, x, y, z, face);
        if (status == 0)
          startDigging(client, x, y, z, face);
        else if (status == 2)
          digging[index] = null;
        line.append(' ').append(status).append(' ').append(x).append(' ').append(y).append(' ').append(z)
            .append(' ').append(face);
        break;
      }
      case "drop":
        client.dig(4, 0, 0, 0, 0);
        break;
      case "place": {
        int x = bx + i(op[2]), y = by + i(op[3]), z = bz + i(op[4]), face = i(op[5]);
        client.place(x, y, z, face, game.heldItem(client.connection));
        line.append(' ').append(x).append(' ').append(y).append(' ').append(z).append(' ').append(face);
        break;
      }
      case "use-air":
        client.place(-1, -1, -1, 255, game.heldItem(client.connection));
        break;
      case "attack":
      case "interact": {
        int target = game.nearestEntity(client.connection, op[2]);
        line.append(' ').append(op[2]).append(' ').append(target);
        if (target < 0)
          return line.append(" 0").toString();
        client.useEntity(target, op[0].equals("attack"));
        break;
      }
      case "click": {
        int slot = i(op[2]);
        boolean bad = op.length > 5 && op[5].equals("bad");
        int[] predicted = slot == -999 ? null : game.containerSlot(client.connection, slot);
        if (bad)
          predicted = predicted == null ? new int[] {1, 1, 0} : null;
        client.click(slot, i(op[3]), op[4].equals("1"), predicted);
        line.append(" w").append(client.window).append(' ').append(slot).append(' ').append(op[3]).append(' ')
            .append(op[4]).append(bad ? " bad" : "");
        break;
      }
      case "close":
        client.closeWindow();
        break;
      case "respawn":
        client.respawn();
        break;
      case "chat": {
        String message = String.join(" ", Arrays.copyOfRange(op, 2, op.length));
        client.chat(message);
        line.append(' ').append(message);
        break;
      }
      case "sneak":
        client.entityAction(op[2].equals("1") ? 1 : 2);
        line.append(' ').append(op[2]);
        break;
      case "wake":
        client.entityAction(3);
        break;
      case "swing":
        client.swing();
        break;
      case "sign": {
        int x = bx + i(op[2]), y = by + i(op[3]), z = bz + i(op[4]);
        String[] lines = new String[4];
        for (int row = 0; row < 4; row++)
          lines[row] = op.length > 5 + row && !op[5 + row].equals("-") ? op[5 + row] : "";
        client.sign(x, y, z, lines);
        line.append(' ').append(x).append(' ').append(y).append(' ').append(z);
        break;
      }
      case "pset":
      case "pitem":
      case "pspawn": {
        int x = bx + i(op[2]), y = by + i(op[3]), z = bz + i(op[4]);
        String[] world = new String[op.length - 1];
        world[0] = op[0].substring(1);
        System.arraycopy(op, 2, world, 1, op.length - 2);
        game.select(client.dimension);
        try {
          return "i " + op[0] + " " + index + world(world, x, y, z, client.dimension).substring(1 + world[0].length() + 1);
        } finally {
          game.select(0);
        }
      }
      default:
        throw new IllegalArgumentException("unknown player op: " + op[0]);
    }
    return line.append(" 1").toString();
  }

  /**
   * Client-side digging (PlayerControllerMP): after the start packet the client adds the block's
   * strength for its player every tick and sends the finish packet once the sum reaches 1. A
   * block strong enough to break on the first hit is broken by the start packet alone.
   */
  private float[][] digging = new float[64][];

  private void startDigging(LockstepClient client, int x, int y, int z, int face) {
    float strength = game.digStrength(client.connection, x, y, z);
    digging[client.connection.index] = strength <= 0F || strength >= 1F ? null
        : new float[] {x, y, z, face, 0F};
  }

  private void dig(LockstepClient client) {
    float[] state = digging[client.connection.index];
    if (state == null || !client.playing())
      return;
    int x = (int) state[0], y = (int) state[1], z = (int) state[2];
    float strength = game.digStrength(client.connection, x, y, z);
    if (strength <= 0F) {
      digging[client.connection.index] = null;
      return;
    }
    state[4] += strength;
    if (state[4] >= 1F) {
      client.dig(2, x, y, z, (int) state[3]);
      digging[client.connection.index] = null;
    }
  }

  /** {@code p} line: client view, then the server's EntityPlayerMP, then received packets. */
  private void player(LockstepClient client) {
    StringBuilder line = new StringBuilder("p ").append(client.connection.index).append(' ')
        .append(client.connection.name).append(' ').append(client.state.name().toLowerCase())
        .append(" cdim=").append(client.dimension).append(" cwin=").append(client.window).append(" chp=")
        .append(client.health);
    LockstepGame.PlayerView view = game.player(client.connection);
    if (view == null) {
      line.append(" -");
    } else {
      line.append(" eid=").append(view.entityId).append(" dim=").append(view.dimension).append(" pos=")
          .append(LockstepObserver.bits(view.x)).append(',').append(LockstepObserver.bits(view.y)).append(',')
          .append(LockstepObserver.bits(view.z)).append(" rot=").append(LockstepObserver.bits(view.yaw))
          .append(',').append(LockstepObserver.bits(view.pitch)).append(" hp=").append(view.health)
          .append(" dead=").append(view.dead ? 1 : 0).append(" ground=").append(view.ground ? 1 : 0)
          .append(" sleep=").append(view.sleeping ? 1 : 0).append(" air=").append(view.air).append(" fire=")
          .append(view.fire).append(" slot=").append(view.slot).append(" hot=").append(hotbar(view.inventory))
          .append(" inv=").append(stacks(view.inventory))
          .append(" win=").append(view.window).append(':').append(stacks(view.container)).append(" cursor=")
          .append(stack(view.cursor)).append(" moved=").append(view.moved ? 1 : 0).append(" closed=")
          .append(view.closed ? 1 : 0);
    }
    line.append(" pk=").append(client.receivedSummary());
    if (client.kick != null)
      line.append(" kick=").append(client.kick.replace(' ', '_'));
    trace.line(line.toString());
  }

  /** First 16 hex digits of SHA-256 over "id:count:damage;" (or "-;") per slot. */
  private static String stacks(int[][] slots) {
    StringBuilder text = new StringBuilder();
    for (int[] slot : slots)
      text.append(stack(slot)).append(';');
    return HexDigest.hex(HexDigest.sha256().digest(text.toString().getBytes(StandardCharsets.UTF_8)))
        .substring(0, 16);
  }

  /** The nine hotbar slots (mainInventory 0..8) spelled out, comma separated. */
  private static String hotbar(int[][] inventory) {
    StringBuilder text = new StringBuilder();
    for (int index = 0; index < 9; index++)
      text.append(index == 0 ? "" : ",").append(stack(inventory[index]));
    return text.toString();
  }

  private static String stack(int[] slot) {
    return slot == null ? "-" : slot[0] + ":" + slot[1] + ":" + slot[2];
  }

  private static String echo(String text, boolean result) {
    return "i " + text + " " + (result ? 1 : 0);
  }

  private static int floor(double value) {
    int truncated = (int) value;
    return value < truncated ? truncated - 1 : truncated;
  }

  private static double d(String value) {
    return Double.parseDouble(value);
  }

  private static int i(String value) {
    return Integer.parseInt(value);
  }
}
