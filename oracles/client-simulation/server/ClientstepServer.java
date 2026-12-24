import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.server.MinecraftServer;

/**
 * The untouched official Beta 1.7.3 dedicated server for the client lockstep's connect mode,
 * started inside WireLauncher (every game {@code new Random()} seeded by role through WireRandom,
 * with the script's seeds) and ticked by WireTickServer, the wire oracle's per-tick barrier, whose
 * writer model gives every packet the schedule of the game's own NetworkWriterThread.
 *
 * <p>As in the server lockstep's version-2 setup, a script with {@code spawn X,Y,Z} starts from a
 * level.dat: before {@code startServer} builds the worlds, a new world's WorldInfo with that spawn
 * (and {@code time T}) is written through the save handler, and every World constructor loads it.
 * Server ops ({@code @ TICK server OP ...}, absolute overworld coordinates) run on the server thread
 * before the server's tick TICK, which follows the client's tick TICK; tick 0 and 1 ops run once
 * {@code startServer} has returned, before the first tick.
 *
 * <p>Usage (through WireLauncher, in the run directory): {@code ClientstepServer SCRIPT STEP_PORT}.
 */
public final class ClientstepServer {
  private final Map<Integer, List<String[]>> ops = new TreeMap<>();
  private long seed;
  private long[] spawn;
  private long time;
  private MinecraftServer server;
  private int tick;

  private ClientstepServer(Path script) throws Exception {
    for (String raw : Files.readAllLines(script, StandardCharsets.UTF_8)) {
      int hash = raw.indexOf('#');
      String[] part = (hash >= 0 ? raw.substring(0, hash) : raw).trim().split("\\s+");
      if (part.length >= 4 && part[0].equals("@") && part[2].equals("server")) {
        String[] op = new String[part.length - 3];
        System.arraycopy(part, 3, op, 0, op.length);
        ops.computeIfAbsent(Integer.parseInt(part[1]), key -> new ArrayList<>()).add(op);
      } else if (part.length == 2 && part[0].equals("seed")) {
        seed = Long.parseLong(part[1]);
      } else if (part.length == 2 && part[0].equals("time")) {
        time = Long.parseLong(part[1]);
      } else if (part.length == 2 && part[0].equals("spawn")) {
        String[] xyz = part[1].split(",");
        spawn = new long[] {Long.parseLong(xyz[0]), Long.parseLong(xyz[1]), Long.parseLong(xyz[2])};
      }
    }
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 2) {
      throw new IllegalArgumentException("usage: ClientstepServer SCRIPT STEP_PORT");
    }
    ClientstepServer host = new ClientstepServer(Paths.get(arguments[0]));
    WireRandom.seedMathRandom();
    host.levelDat();
    WireTickServer.run("gg", "c", "h", "g", Integer.parseInt(arguments[1]), host::started, host::ticked);
  }

  /** The level.dat startServer finds: a new world's WorldInfo with the script's spawn and time. */
  private void levelDat() {
    if (spawn == null) {
      return;
    }
    ct info = new ct(seed, "world"); // WorldInfo
    info.a((int) spawn[0], (int) spawn[1], (int) spawn[2]); // setSpawnPosition
    info.a(time); // setWorldTime
    new ie(new File("."), "world", true).a(info, new ArrayList<>()); // SaveOldDir.func_22095_a
  }

  private void started(Object value) {
    server = (MinecraftServer) value;
    apply(0);
    apply(1);
  }

  /** After server tick N (and once more after stopServer): the ops of tick N + 1. */
  private void ticked() {
    tick++;
    apply(tick + 1);
  }

  private void apply(int at) {
    dp world = server.e[0]; // worldMngr[0]
    for (String[] op : ops.getOrDefault(at, Collections.emptyList())) {
      int[] n = numbers(op);
      switch (op[0]) {
        case "set":
          world.b(n[1], n[2], n[3], n[4], n[5]); // setBlockAndMetadataWithNotify
          break;
        case "fill":
          for (int y = Math.max(n[2], n[5]); y >= Math.min(n[2], n[5]); y--) {
            for (int x = Math.min(n[1], n[4]); x <= Math.max(n[1], n[4]); x++) {
              for (int z = Math.min(n[3], n[6]); z <= Math.max(n[3], n[6]); z++) {
                world.b(x, y, z, n[7], n[8]);
              }
            }
          }
          break;
        case "give": {
          dl player = server.f.i(op[1]); // ServerConfigurationManager.getPlayerEntity
          if (player == null) {
            throw new IllegalStateException("give: " + op[1] + " is not logged in at tick " + at);
          }
          player.i.a[n[2]] = n[3] == 0 ? null : new fy(n[3], n[4], n[5]); // inventory.mainInventory
          break;
        }
        case "spawn": {
          lq entity = ga.a(op[1], world); // EntityList.createEntityInWorld
          entity.c(n[2] + 0.5D, n[3], n[4] + 0.5D, 0.0F, 0.0F); // setLocationAndAngles
          world.b(entity); // entityJoinedWorld
          break;
        }
        case "fling": { // fling NAME X Y Z MX MY MZ: an entity in flight, at rest for none of its ticks
          lq thrown = "Egg".equals(op[1]) ? new nu(world, 0.0D, 0.0D, 0.0D)
              : "FallingSand".equals(op[1]) ? new gl(world, 0.0D, 0.0D, 0.0D, 12) : ga.a(op[1], world);
          thrown.c(real(op[2]), real(op[3]), real(op[4]), 0.0F, 0.0F); // setLocationAndAngles
          thrown.aS = real(op[5]); // motionX, motionY, motionZ
          thrown.aT = real(op[6]);
          thrown.aU = real(op[7]);
          world.b(thrown); // entityJoinedWorld
          break;
        }
        case "wolf": { // wolf OWNER X Y Z: a tamed wolf
          eh wolf = new eh(world);
          wolf.d(true); // setIsTamed
          wolf.a(op[1]); // setOwner
          wolf.c(real(op[2]), real(op[3]), real(op[4]), 0.0F, 0.0F);
          world.b(wolf);
          break;
        }
        case "tp": {
          dl player = server.f.i(op[1]);
          player.a.a(n[2] + 0.5D, n[3], n[4] + 0.5D, player.aV, player.aW); // NetServerHandler.teleportTo
          break;
        }
        case "time":
          world.a((long) n[1]); // setWorldTime
          break;
        case "armor": {
          dl player = server.f.i(op[1]);
          if (player == null) {
            throw new IllegalStateException("armor: " + op[1] + " is not logged in at tick " + at);
          }
          player.i.b[n[2]] = n[3] == 0 ? null : new fy(n[3], n[4], n[5]); // inventory.armorInventory
          break;
        }
        case "item": {
          ez drop = new ez(world, n[1] + 0.5D, n[2] + 0.5D, n[3] + 0.5D, new fy(n[4], n[5], n[6]));
          drop.c = 10; // delayBeforeCanPickup
          world.b(drop); // entityJoinedWorld
          break;
        }
        case "weather": {
          ct info = world.q(); // getWorldInfo
          int dur = op.length >= 3 ? n[2] : 12000;
          boolean rain = "rain".equals(op[1]) || "thunder".equals(op[1]);
          boolean thunder = "thunder".equals(op[1]);
          info.b(rain); // setIsRaining
          info.c(dur); // setRainTime
          info.a(thunder); // setIsThundering
          info.b(dur); // setThunderTime
          break;
        }
        case "lightning":
          world.a(new c(world, n[1] + 0.5D, n[2], n[3] + 0.5D)); // addWeatherEffect
          break;
        case "kick": {
          dl player = server.f.i(op[1]);
          if (player != null) {
            String reason = op.length >= 3
                ? String.join(" ", java.util.Arrays.copyOfRange(op, 2, op.length)) : "kicked";
            player.a.a(reason); // NetServerHandler.kickPlayer
          }
          break;
        }
        default:
          if (!ClientstepServerFaults.apply(server, op)) {
            throw new IllegalArgumentException("unknown server op " + op[0]);
          }
          break;
      }
    }
  }

  private static double real(String value) {
    return Double.parseDouble(value);
  }

  /** Every argument that is an integer, at its own index (names stay 0). */
  private static int[] numbers(String[] op) {
    int[] values = new int[op.length];
    for (int i = 1; i < op.length; i++) {
      values[i] = op[i].matches("-?\\d+") ? Integer.parseInt(op[i]) : 0;
    }
    return values;
  }
}
