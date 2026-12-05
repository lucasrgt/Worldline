import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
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
    if (arguments.length < 1 || arguments.length > 2) {
      throw new IllegalArgumentException("usage: OfficialWireFixture OUTPUT_DIR [--multi|--crowd]");
    }
    boolean crowd = arguments.length == 2 && "--crowd".equals(arguments[1]);
    boolean multi = crowd || arguments.length == 2 && "--multi".equals(arguments[1]);
    Path dir = Paths.get(arguments[0]).toAbsolutePath().normalize();
    Files.createDirectories(dir);
    String props = "level-name=world\nlevel-seed=" + WireRandom.WORLD_SEED + "\nview-distance=3\n"
        + "allow-nether=true\nspawn-monsters=false\nspawn-animals=true\n";
    Files.write(dir.resolve("server.properties"), props.getBytes(StandardCharsets.UTF_8));
    WireRandom.seedMathRandom();
    buildWorld(dir, multi, crowd, arguments.length == 2 && "--furnace".equals(arguments[1]));
    Files.deleteIfExists(dir.resolve("world/level.dat_old"));
    Files.deleteIfExists(dir.resolve("world/session.lock"));
    System.exit(0);
  }

  private static void buildWorld(Path dir, boolean multi, boolean crowd, boolean furnace) throws Exception {
    gg.a(); // StatList.func_27092_a: MinecraftServer.main offset 0 (Block, Item <clinit>)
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

    preload(overworld, -4, 5);
    preload(nether, -4, 4);
    overworld.a(6000L);
    overworld.q().a(8, 70, 8);
    stabilizeChunks(overworld, -4, 4, 1);
    stabilizeChunks(nether, -4, 4, 87);
    if (multi) {
      buildMultiArena(overworld);
    } else {
      buildOverworldArena(overworld);
      if (furnace) overworld.b(9, 70, 8, 61, 0);
    }
    buildMobCapVault(overworld);
    buildNetherLanding(nether);
    drainLighting(overworld);
    drainLighting(nether);
    if (crowd) { // WireCrowd01..16 on a 4 x 4 grid, 4 blocks apart, all inside chunk (0, 0)
      for (int i = 0; i < CROWD; i++)
        seedMultiPlayer(server, overworld, crowdName(i), 2.5D + 4 * (i % 4), 2.5D + 4 * (i / 4), 0.0F);
    } else if (multi) {
      seedMultiPlayer(server, overworld, "WirePlayer1", 7.5D, 8.5D, -90.0F);
      seedMultiPlayer(server, overworld, "WirePlayer2", 11.5D, 8.5D, 90.0F);
    } else {
      seedPlayer(server, overworld, furnace);
    }

    server.f.d();
    nether.a(true, null);
    overworld.a(true, null);
    kq.a();
  }

  /** Players of the crowd session. */
  public static final int CROWD = 16;

  public static String crowdName(int index) {
    return String.format(java.util.Locale.ROOT, "WireCrowd%02d", index + 1);
  }

  static void preload(dp world, int minChunk, int maxChunk) {
    for (int cx = minChunk; cx <= maxChunk; cx++) {
      for (int cz = minChunk; cz <= maxChunk; cz++) {
        world.C.c(cx, cz);
        drainLighting(world);
      }
    }
  }

  static void drainLighting(dp world) {
    while (world.f()) {
    }
  }

  static void stabilizeChunks(dp world, int minChunk, int maxChunk, int solidId) {
    // Neutralize fluids, falling sand/gravel, fire, snow/ice, grass spread, and flora inside
    // visible view-distance chunks so background random ticks do not inject noise into the trace.
    for (int cx = minChunk; cx <= maxChunk; cx++) {
      for (int cz = minChunk; cz <= maxChunk; cz++) {
        hi chunk = world.C.b(cx, cz);
        byte[] blocks = chunk.b;
        for (int i = 0; i < blocks.length; i++) {
          int id = blocks[i] & 0xFF;
          if (id == 8 || id == 9 || id == 10 || id == 11 || id == 12 || id == 13) {
            blocks[i] = (byte) solidId;
          } else if (id == 2) {
            blocks[i] = 3;
          } else if (id == 6 || id == 18 || id == 31 || id == 32 || id == 37 || id == 38
              || id == 39 || id == 40 || id == 51 || id == 78 || id == 79 || id == 81
              || id == 83) {
            blocks[i] = 0;
          }
        }
        chunk.f();
      }
    }
  }

  private static void buildOverworldArena(dp w) {
    // Entire arena lives inside chunk (0, 0) [x=0..15, z=0..15] so the player never crosses
    // a chunk boundary during gameplay or respawn.
    for (int x = -2; x <= 18; x++) {
      for (int z = -2; z <= 18; z++) {
        for (int y = 67; y <= 69; y++) {
          w.b(x, y, z, 1, 0);
        }
        for (int y = 70; y <= 78; y++) {
          w.b(x, y, z, 0, 0);
        }
      }
    }
    w.b(10, 70, 8, 3, 0); // Dirt block to dig and pick up
    w.b(8, 70, 6, 58, 0); // Crafting table
    w.b(7, 70, 5, 26, 2); // Bed foot (facing North -Z)
    w.b(7, 70, 4, 26, 10); // Bed head (deterministic respawn anchor)

    // 2-block-deep 1x1 stone pit at (8, 68..69, 11) holding one Pig
    w.b(8, 68, 11, 0, 0);
    w.b(8, 69, 11, 0, 0);
    hl pig = (hl) ga.a("Pig", w);
    pig.c(8.5D, 68.0D, 11.5D, 180.0F, 0.0F);
    pig.ab = 10;
    if (!w.b(pig)) {
      throw new IllegalStateException("failed to spawn fixture Pig");
    }

    // Walled 1-block-deep SE death alcove at x=11..12, z=13..14 so /kill drops never scatter
    // onto the respawn path along x=4..7, z=3..9 (still inside chunk 0,0; 1-block drop = 0 stat).
    for (int x = 11; x <= 12; x++) {
      for (int z = 13; z <= 14; z++) {
        w.b(x, 69, z, 0, 0);
      }
    }
    for (int y = 70; y <= 72; y++) {
      for (int z = 9; z <= 15; z++) {
        w.b(10, y, z, 1, 0);
        w.b(13, y, z, 1, 0);
      }
      for (int x = 10; x <= 13; x++) {
        w.b(x, y, 15, 1, 0);
      }
    }

    // Unlit 4x5 Obsidian Nether portal frame at x = 4, z = 7..10 (base flush at y = 69)
    for (int z = 7; z <= 10; z++) {
      w.b(4, 69, z, 49, 0);
      w.b(4, 73, z, 49, 0);
    }
    for (int y = 70; y <= 72; y++) {
      w.b(4, y, 7, 49, 0);
      w.b(4, y, 10, 49, 0);
    }
  }

  static void buildMobCapVault(dp w) {
    // Sealed vaults in chunk (4,4) (outside view-distance=3 & tracking range, inside 128m)
    // saturating passive animal (cap 15) and water mob (cap 5) limits so zero wild mobs spawn.
    for (int x = 64; x <= 68; x++) {
      for (int z = 64; z <= 76; z++) {
        for (int y = 66; y <= 71; y++) {
          boolean wall = x == 64 || x == 68 || y == 66 || y == 71 || z == 64 || z == 70 || z == 76;
          w.b(x, y, z, wall ? 1 : (z > 70 ? 9 : 0), 0);
        }
      }
    }
    for (int i = 0; i < 30; i++) {
      hl pig = (hl) ga.a("Pig", w);
      pig.c(66.5D, 67.0D, 67.5D, 0.0F, 0.0F);
      w.b(pig);
    }
    for (int i = 0; i < 12; i++) {
      hl squid = (hl) ga.a("Squid", w);
      squid.c(66.5D, 68.0D, 73.5D, 0.0F, 0.0F);
      w.b(squid);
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

  private static void buildMultiArena(dp w) {
    for (int x = -2; x <= 18; x++) {
      for (int z = -2; z <= 18; z++) {
        for (int y = 67; y <= 69; y++) {
          w.b(x, y, z, 1, 0);
        }
        for (int y = 70; y <= 78; y++) {
          w.b(x, y, z, 0, 0);
        }
      }
    }
    w.b(8, 70, 6, 3, 0); // Dirt block 2m north of C1 (outside C1 pickup reach)
    w.b(7, 70, 6, 1, 0); // West backstop bumper for dropped Dirt
    w.b(8, 70, 5, 1, 0); // North backstop bumper for dropped Dirt
  }

  private static void seedMultiPlayer(MinecraftServer server, dp overworld, String name,
      double x, double z, float yaw) {
    dl player = new dl(server, overworld, name, new pu(overworld));
    player.a = WireRandom.allocateWithoutConstructor(NoopNetHandler.class);
    player.c(x, 70.0D, z, yaw, 0.0F);
    player.ba = true;
    player.ab = 20;
    player.i.a[0] = new fy(284, 1, 0); // Gold Shovel
    player.i.a[1] = new fy(4, 8, 0); // Cobblestone x8
    player.i.a[3] = new fy(272, 1, 0); // Stone Sword
    server.f.c(player);
  }

  private static void seedPlayer(MinecraftServer server, dp overworld, boolean furnace) {
    dl player = new dl(server, overworld, "WirePlayer", new pu(overworld));
    player.a = WireRandom.allocateWithoutConstructor(NoopNetHandler.class);
    player.c(8.5D, 70.0D, 8.5D, 0.0F, 0.0F);
    player.ba = true;
    player.ab = 20;
    player.a(new ay(7, 70, 4));
    if (furnace) { player.i.a[5] = new fy(15, 1, 0); player.i.a[6] = new fy(263, 1, 0); }
    player.i.a[0] = new fy(284, 1, 0); // Gold Shovel (strength 0.80 >= 0.70 even at 0-tick delta)
    player.i.a[1] = new fy(4, 8, 0); // Cobblestone x8
    player.i.a[2] = new fy(17, 4, 0); // Oak Log x4
    player.i.a[3] = new fy(272, 1, 0); // Stone Sword
    player.i.a[4] = new fy(259, 1, 0); // Flint & Steel
    server.f.c(player);
  }

  static final class NoopNetHandler extends ha {
    NoopNetHandler() {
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
