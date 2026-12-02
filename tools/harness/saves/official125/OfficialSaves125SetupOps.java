import java.io.File;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;

/** Initialization and deterministic Random role mapping for the official 1.2.5 server twin. */
final class OfficialSaves125SetupOps {
  private OfficialSaves125SetupOps() {
  }

  static gp[] createWorlds(MinecraftServer server, File runDirectory, long worldSeed) {
    ky.a();
    SavesSeeds.writeObject(server, MinecraftServer.class, "A", new un(server));
    server.d = new sv(new File(runDirectory, "server.properties"));
    SavesSeeds.writeObject(server, MinecraftServer.class, "y", server.d.a("server-ip", ""));
    server.n = server.d.a("online-mode", true);
    server.o = server.d.a("spawn-animals", true);
    server.p = server.d.a("spawn-npcs", true);
    server.q = server.d.a("pvp", true);
    server.r = server.d.a("allow-flight", false);
    server.s = server.d.a("motd", "A Minecraft Server");
    SavesSeeds.writeObject(server, MinecraftServer.class, "z", server.d.a("server-port", 25565));
    server.t = 256;
    server.c = OfficialSaves125Net.createListenSink(server);
    server.h = new jg(server);
    server.m[0] = new xa(server, 0);
    server.m[1] = new xa(server, -1);
    server.m[2] = new xa(server, 1);
    server.e = new gp[3];
    server.g = new long[3][100];
    ip settings = new ip(worldSeed, 0, true, false, ej.b);
    ux saveHandler = new ux(runDirectory, "world", true);
    gp ow = new gp(server, saveHandler, "world", 0, settings);
    initDim(server, 0, ow);
    gp nether = new hy(server, saveHandler, "world", -1, settings, ow);
    initDim(server, 1, nether);
    gp end = new hy(server, saveHandler, "world", 1, settings, ow);
    initDim(server, 2, end);
    return server.e;
  }

  private static void initDim(MinecraftServer server, int index, gp world) {
    server.e[index] = world;
    world.a(new gk(server, world));
    world.q = server.d.a("difficulty", 1);
    world.a(server.d.a("spawn-monsters", true), server.o);
    world.s().d(0);
    server.h.a(server.e);
  }

  static Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<String, String>();
    roles.put("ge", "world");
    roles.put("tv", "entity");
    roles.put("f", "block");
    roles.put("uf", "block");
    roles.put("zz", "block");
    roles.put("gd", "block");
    roles.put("id", "item");
    roles.put("bm", "tile");
    roles.put("db", "tile");
    roles.put("sb", "explosion");
    return roles;
  }
}
