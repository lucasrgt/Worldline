import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.server.MinecraftServer;

/**
 * The untouched official Minecraft 1.2.5 dedicated server for the client lockstep's connect mode,
 * started inside WireLauncher (seeded via {@code WireRandom}) and ticked by {@code WireTickServer}
 * with {@code ThreadedFileIOBase} drained after startup and after every tick.
 *
 * <p>Usage (through WireLauncher, in the run directory): {@code ClientstepServer125 SCRIPT STEP_PORT}.
 */
public final class ClientstepServer125 {
  private final Map<Integer, List<String[]>> ops = new TreeMap<Integer, List<String[]>>();
  private long seed;
  private long[] spawn;
  private long time;
  private int gamemode;
  private MinecraftServer server;
  private int tick;

  private ClientstepServer125(Path script) throws Exception {
    for (String raw : Files.readAllLines(script, StandardCharsets.UTF_8)) {
      int hash = raw.indexOf('#');
      String[] part = (hash >= 0 ? raw.substring(0, hash) : raw).trim().split("\\s+");
      if (part.length >= 4 && "@".equals(part[0]) && "server".equals(part[2])) {
        String[] op = new String[part.length - 3];
        System.arraycopy(part, 3, op, 0, op.length);
        List<String[]> list = ops.get(Integer.valueOf(Integer.parseInt(part[1])));
        if (list == null) {
          list = new ArrayList<String[]>();
          ops.put(Integer.valueOf(Integer.parseInt(part[1])), list);
        }
        list.add(op);
      } else if (part.length == 2 && "seed".equals(part[0])) {
        seed = Long.parseLong(part[1]);
      } else if (part.length == 2 && "time".equals(part[0])) {
        time = Long.parseLong(part[1]);
      } else if (part.length == 2 && "gamemode".equals(part[0])) {
        gamemode = Integer.parseInt(part[1]);
      } else if (part.length == 2 && "spawn".equals(part[0])) {
        String[] xyz = part[1].split(",");
        spawn = new long[] {Long.parseLong(xyz[0]), Long.parseLong(xyz[1]), Long.parseLong(xyz[2])};
      }
    }
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 2) {
      throw new IllegalArgumentException("usage: ClientstepServer125 SCRIPT STEP_PORT");
    }
    ClientstepServer125 host = new ClientstepServer125(Paths.get(arguments[0]));
    WireRandom.seedMathRandom();
    host.levelDat();
    WireTickServer.run("ky", "s", "w", "v", Integer.parseInt(arguments[1]), host::started, host::ticked);
  }

  private void levelDat() {
    if (spawn == null) {
      return;
    }
    ip settings = new ip(seed, gamemode, false, false, ej.b); // WorldSettings(..., DEFAULT)
    fj info = new fj(settings, "world"); // WorldInfo
    info.a((int) spawn[0], (int) spawn[1], (int) spawn[2]); // setSpawnPosition
    info.a(time); // setWorldTime
    info.d(gamemode); // setGameType
    new ux(new File("."), "world", true).a(info, new ArrayList<Object>()); // AnvilSaveHandler
  }

  private void started(Object value) {
    server = (MinecraftServer) value;
    apply(0);
    apply(1);
    dk.a.a(); // ThreadedFileIOBase.waitForFinish
  }

  private void ticked() {
    tick++;
    apply(tick + 1);
    dk.a.a();
  }

  private void apply(int at) {
    gp world = server.e[0]; // worldMngr[0]
    List<String[]> list = ops.get(Integer.valueOf(at));
    for (String[] op : list == null ? Collections.<String[]>emptyList() : list) {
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
          gi p = player(op[1], "give", at);
          p.k.a[n[2]] = n[3] == 0 ? null : new kp(n[3], n[4], n[5]);
          break;
        }
        case "armor": {
          gi p = player(op[1], "armor", at);
          p.k.b[n[2]] = n[3] == 0 ? null : new kp(n[3], n[4], n[5]);
          break;
        }
        case "spawn": {
          tv entity = kr.a(op[1], world); // EntityList.createEntityByName
          if (entity == null) {
            throw new IllegalArgumentException("unknown server entity: " + op[1]);
          }
          entity.c(n[2] + 0.5D, n[3], n[4] + 0.5D, 0.0F, 0.0F);
          world.b(entity); // spawnEntityInWorld
          break;
        }
        case "item": {
          ja drop = new ja(world, n[1] + 0.5D, n[2] + 0.5D, n[3] + 0.5D, new kp(n[4], n[5], n[6]));
          drop.c = 10; // delayBeforeCanPickup
          world.b(drop);
          break;
        }
        case "xporb":
          world.b(new de(world, n[1] + 0.5D, n[2] + 0.5D, n[3] + 0.5D, n[4]));
          break;
        case "tp": {
          gi p = player(op[1], "tp", at);
          p.a.a(n[2] + 0.5D, n[3], n[4] + 0.5D, p.bs, p.bt); // teleportTo
          break;
        }
        case "time":
          world.a((long) n[1]);
          break;
        case "weather": {
          fj info = world.s(); // getWorldInfo
          int dur = op.length >= 3 ? n[2] : 12000;
          boolean rain = "rain".equals(op[1]) || "thunder".equals(op[1]);
          boolean thunder = "thunder".equals(op[1]);
          info.b(rain);
          info.c(dur);
          info.a(thunder);
          info.b(dur);
          break;
        }
        case "lightning":
          world.a(new d(world, n[1] + 0.5D, n[2], n[3] + 0.5D)); // addWeatherEffect
          break;
        case "kick": {
          gi p = server.h.i(op[1]);
          if (p != null) {
            String reason = op.length >= 3
                ? String.join(" ", Arrays.copyOfRange(op, 2, op.length)) : "kicked";
            p.a.a(reason); // kickPlayer
          }
          break;
        }
        case "xp":
          player(op[1], "xp", at).g(n[2]); // addExperience
          break;
        case "potion":
          player(op[1], "potion", at).e(new zv(n[2], n[3], n[4])); // addPotionEffect
          break;
        case "gamemode": {
          gi p = player(op[1], "gamemode", at);
          int mode = ip.a(n[2]); // WorldSettings.validGameType
          if (p.c.a() != mode) {
            p.c.a(mode); // ItemInWorldManager.toggleGameType
            p.a.b(new cu(3, mode)); // Packet70Bed
          }
          break;
        }
        default:
          throw new IllegalArgumentException("unknown server op " + op[0]);
      }
    }
  }

  private gi player(String name, String op, int at) {
    gi p = server.h.i(name); // ServerConfigurationManager.getPlayerEntity
    if (p == null) {
      throw new IllegalStateException(op + ": " + name + " is not logged in at tick " + at);
    }
    return p;
  }

  private static int[] numbers(String[] op) {
    int[] values = new int[op.length];
    for (int i = 1; i < op.length; i++) {
      values[i] = op[i].matches("-?\\d+") ? Integer.parseInt(op[i]) : 0;
    }
    return values;
  }
}
