import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.server.MinecraftServer;

/**
 * Generates the deterministic vanilla Beta 1.7.3 fixture world used by the Wire-Transcript Oracle
 * using the untouched official server JAR with seeded randomness. Never commits binary save data;
 * regenerated on demand under {@code .worldline/wire/fixture/}.
 */
public final class OfficialWireFixture {
  private OfficialWireFixture() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 1) {
      throw new IllegalArgumentException("usage: OfficialWireFixture OUTPUT_DIR");
    }
    Path dir = Path.of(arguments[0]).toAbsolutePath().normalize();
    Files.createDirectories(dir);
    Files.writeString(dir.resolve("server.properties"),
        "level-name=world\nlevel-seed=" + WireRandom.WORLD_SEED + "\nview-distance=3\n"
            + "allow-nether=true\nspawn-monsters=false\nspawn-animals=false\n",
        StandardCharsets.UTF_8);
    WireRandom.seedMathRandom();
    buildWorld(dir);
    Files.deleteIfExists(dir.resolve("world/level.dat_old"));
    Files.deleteIfExists(dir.resolve("world/session.lock"));
    System.exit(0);
  }

  private static void buildWorld(Path dir) throws Exception {
    MinecraftServer server = new MinecraftServer();
    server.d = new ky(dir.resolve("server.properties").toFile());
    server.m = false;
    server.f = new fc(server);
    server.k[0] = new nl(server, 0);
    server.k[1] = new nl(server, -1);
    server.e = new dp[2];
    ie save = new ie(dir.toFile(), "world", true);
    dp overworld = new dp(server, save, "world", 0, WireRandom.WORLD_SEED);
    server.e[0] = overworld;
    overworld.a(new dm(server, overworld));
    overworld.q = 1;
    overworld.a(false, false);
    dp nether = new eg(server, save, "world", -1, WireRandom.WORLD_SEED, overworld);
    server.e[1] = nether;
    nether.a(new dm(server, nether));
    nether.q = 1;
    nether.a(false, false);
    server.f.a(server.e);

    preload(overworld, -4, 4);
    preload(nether, -4, 4);
    overworld.a(6000L);
    overworld.q().a(0, 70, 0);
    buildOverworldArena(overworld);
    buildNetherLanding(nether);
    drainLighting(overworld);
    drainLighting(nether);
    seedPlayer(server, overworld);

    server.f.d();
    nether.a(true, null);
    overworld.a(true, null);
    kq.a();
  }

  private static void preload(dp world, int minChunk, int maxChunk) {
    for (int cx = minChunk; cx <= maxChunk; cx++) {
      for (int cz = minChunk; cz <= maxChunk; cz++) {
        world.C.c(cx, cz);
        drainLighting(world);
      }
    }
  }

  private static void drainLighting(dp world) {
    while (world.f()) {
    }
  }

  private static void buildOverworldArena(dp w) {
    for (int x = -14; x <= 14; x++) {
      for (int z = -14; z <= 14; z++) {
        for (int y = 67; y <= 69; y++) {
          w.b(x, y, z, 1, 0);
        }
        for (int y = 70; y <= 78; y++) {
          w.b(x, y, z, 0, 0);
        }
      }
    }
    w.b(2, 70, 0, 3, 0); // Dirt block to dig and pick up
    w.b(0, 70, -2, 58, 0); // Crafting table
    w.b(-1, 70, -3, 26, 2); // Bed foot (facing North -Z)
    w.b(-1, 70, -4, 26, 10); // Bed head (deterministic respawn anchor)

    // 2-block-deep 1x1 stone pit at (0, 68..69, 3) holding one Pig
    w.b(0, 68, 3, 0, 0);
    w.b(0, 69, 3, 0, 0);
    hl pig = (hl) ga.a("Pig", w);
    pig.c(0.5D, 68.0D, 3.5D, 180.0F, 0.0F);
    pig.ab = 10;
    if (!w.b(pig)) {
      throw new IllegalStateException("failed to spawn fixture Pig");
    }

    // Unlit 4x5 Obsidian Nether portal frame at x = -4, z = -1..2 (base flush at y = 69)
    for (int z = -1; z <= 2; z++) {
      w.b(-4, 69, z, 49, 0);
      w.b(-4, 73, z, 49, 0);
    }
    for (int y = 70; y <= 72; y++) {
      w.b(-4, y, -1, 49, 0);
      w.b(-4, y, 2, 49, 0);
    }
  }

  private static void buildNetherLanding(dp w) {
    for (int x = -4; x <= 4; x++) {
      for (int z = -4; z <= 4; z++) {
        w.b(x, 62, z, 87, 0);
        w.b(x, 63, z, 87, 0);
        for (int y = 64; y <= 70; y++) {
          w.b(x, y, z, 0, 0);
        }
      }
    }
    for (int z = -1; z <= 2; z++) {
      w.b(0, 63, z, 49, 0);
      w.b(0, 67, z, 49, 0);
    }
    for (int y = 64; y <= 66; y++) {
      w.b(0, y, -1, 49, 0);
      w.b(0, y, 2, 49, 0);
    }
    w.o = true;
    for (int y = 64; y <= 66; y++) {
      w.b(0, y, 0, 90, 0);
      w.b(0, y, 1, 90, 0);
    }
    w.o = false;
  }

  private static void seedPlayer(MinecraftServer server, dp overworld) {
    dl player = new dl(server, overworld, "WirePlayer", new pu(overworld));
    player.a = WireRandom.allocateWithoutConstructor(NoopNetHandler.class);
    player.c(0.5D, 70.0D, 0.5D, 0.0F, 0.0F);
    player.ba = true;
    player.ab = 20;
    player.a(new ay(-1, 70, -4));
    player.i.a[0] = new fy(277, 1, 0); // Diamond Shovel
    player.i.a[1] = new fy(4, 8, 0); // Cobblestone x8
    player.i.a[2] = new fy(17, 4, 0); // Oak Log x4
    player.i.a[3] = new fy(272, 1, 0); // Stone Sword
    player.i.a[4] = new fy(259, 1, 0); // Flint & Steel
    server.f.c(player);
  }

  private static final class NoopNetHandler extends ha {
    private NoopNetHandler() {
      super(null, null, null);
    }

    @Override
    public void b(gt packet) {
    }

    @Override
    public int b() {
      return 0;
    }

    @Override
    public void a(double x, double y, double z, float yaw, float pitch) {
    }
  }
}
