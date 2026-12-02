import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import net.minecraft.server.MinecraftServer;

/**
 * Generates deterministic vanilla Minecraft 1.2.5 Anvil fixture worlds (single-client and
 * 2-client multi-client) using the untouched official 1.2.5 server JAR with seeded randomness.
 * Regenerated on demand under {@code .worldline/wire/}; never commits binary save data.
 */
public final class OfficialWire125Fixture {
  private OfficialWire125Fixture() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 1 || arguments.length > 2) {
      throw new IllegalArgumentException("usage: OfficialWire125Fixture OUTPUT_DIR [--multi]");
    }
    boolean multi = arguments.length == 2 && "--multi".equals(arguments[1]);
    Path dir = Paths.get(arguments[0]).toAbsolutePath().normalize();
    Files.createDirectories(dir);
    String props = "level-name=world\nlevel-seed=" + WireRandom.WORLD_SEED + "\nview-distance=3\n"
        + "allow-nether=true\nspawn-monsters=false\nspawn-animals=true\n"
        + "spawn-npcs=true\ngenerate-structures=false\ngamemode=0\ndifficulty=1\n"
        + "level-type=DEFAULT\n";
    Files.write(dir.resolve("server.properties"), props.getBytes(StandardCharsets.UTF_8));
    WireRandom.seedMathRandom();
    buildWorld(dir, multi);
    Files.deleteIfExists(dir.resolve("world/level.dat_old"));
    Files.deleteIfExists(dir.resolve("world/session.lock"));
    System.exit(0);
  }

  private static void buildWorld(Path dir, boolean multi) throws Exception {
    ky.a(); // StatList.func_27092_a: MinecraftServer.main offset 0 (Block, Item <clinit>)
    MinecraftServer server = new MinecraftServer();
    server.d = new sv(dir.resolve("server.properties").toFile());
    server.n = false;
    server.h = new jg(server);
    server.m = new xa[] { new xa(server, 0), new xa(server, -1), new xa(server, 1) };
    server.e = new gp[3];
    ip settings = new ip(WireRandom.WORLD_SEED, 0, false, false, ej.b);
    ux save = new ux(dir.toFile(), "world", true);

    gp overworld = new gp(server, save, "world", 0, settings);
    server.e[0] = overworld;
    overworld.a(new gk(server, overworld));
    overworld.q = 1;
    overworld.a(false, false);

    gp nether = new hy(server, save, "world", -1, settings, overworld);
    server.e[1] = nether;
    nether.a(new gk(server, nether));
    nether.q = 1;
    nether.a(false, false);

    gp theEnd = new hy(server, save, "world", 1, settings, overworld);
    server.e[2] = theEnd;
    theEnd.a(new gk(server, theEnd));
    theEnd.q = 1;
    theEnd.a(false, false);

    server.h.a(server.e);
    preload(overworld, -4, 5);
    preload(nether, -4, 4);
    overworld.a(6000L);
    overworld.s().a(8, 70, 8);
    stabilizeChunks(overworld, -4, 4, 1);
    stabilizeChunks(nether, -4, 4, 87);
    if (multi) {
      buildMultiArena(overworld);
    } else {
      buildSingleArena(overworld);
    }
    buildMobCapVault(overworld);
    buildNetherLanding(nether);
    convergeLighting(overworld, -6, 20, 62, 76, -6, 20);
    convergeLighting(nether, -6, 6, 58, 72, -6, 6);
    if (multi) {
      seedMultiPlayer(server, overworld, save, "WirePlayer1", 7.5D, 8.5D, -90.0F);
      seedMultiPlayer(server, overworld, save, "WirePlayer2", 11.5D, 8.5D, 90.0F);
    } else {
      seedSinglePlayer(server, overworld, save);
    }
    theEnd.a(true, null);
    nether.a(true, null);
    overworld.a(true, null);
    dk.a.a();
  }

  private static void preload(gp world, int minChunk, int maxChunk) {
    for (int cx = minChunk; cx <= maxChunk; cx++) {
      for (int cz = minChunk; cz <= maxChunk; cz++) {
        world.G.c(cx, cz);
      }
    }
  }

  private static void stabilizeChunks(gp world, int minChunk, int maxChunk, int solidId) {
    for (int cx = minChunk; cx <= maxChunk; cx++) {
      for (int cz = minChunk; cz <= maxChunk; cz++) {
        my chunk = world.G.b(cx, cz);
        ix[] sections = chunk.h();
        for (ix sec : sections) {
          if (sec == null) {
            continue;
          }
          for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
              for (int x = 0; x < 16; x++) {
                int id = sec.a(x, y, z);
                if ((id >= 8 && id <= 13) || id == 52 || id == 54) {
                  sec.a(x, y, z, solidId);
                  if (id == 52 || id == 54) {
                    world.q(cx * 16 + x, sec.c() + y, cz * 16 + z);
                  }
                } else if (id == 2) {
                  sec.a(x, y, z, 3);
                } else if (id == 6 || id == 18 || id == 31 || id == 32 || (id >= 37 && id <= 40)
                    || id == 51 || id == 78 || id == 79 || id == 81 || id == 83 || id == 106
                    || id == 111) {
                  sec.a(x, y, z, 0);
                }
              }
            }
          }
        }
        chunk.a();
        chunk.e();
      }
    }
  }

  private static void convergeLighting(gp w, int x0, int x1, int y0, int y1, int z0, int z1) {
    for (int cx = -4; cx <= 4; cx++) {
      for (int cz = -4; cz <= 4; cz++) {
        w.G.b(cx, cz).j();
      }
    }
    for (int x = x0; x <= x1; x++) {
      for (int y = y0; y <= y1; y++) {
        for (int z = z0; z <= z1; z++) {
          w.v(x, y, z);
        }
      }
    }
  }

  private static void buildDeck(gp w) {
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
  }

  private static void buildSingleArena(gp w) {
    buildDeck(w);
    w.b(10, 70, 8, 3, 0); // Dirt block to dig and pick up
    w.b(8, 70, 6, 58, 0); // Crafting table
    w.b(7, 70, 6, 116, 0); // Enchantment table
    w.b(7, 70, 5, 26, 2); // Bed foot (facing North -Z)
    w.b(7, 70, 4, 26, 10); // Bed head (respawn anchor)

    // 2-block-deep Pig pit at (8, 68..69, 11) and Villager pit at (6, 68..69, 11)
    w.b(8, 68, 11, 0, 0);
    w.b(8, 69, 11, 0, 0);
    ne pig = (ne) kr.a("Pig", w);
    pig.c(8.5D, 68.0D, 11.5D, 180.0F, 0.0F);
    pig.ap = 10;
    w.b(pig);

    w.b(6, 68, 11, 0, 0);
    w.b(6, 69, 11, 0, 0);
    gj villager = new gj(w, 0);
    villager.c(6.5D, 68.0D, 11.5D, 180.0F, 0.0F);
    w.b(villager);

    // Stationary XP orb (>8m from spawn, y=70.25 so yOffset=0.25 rests flush on y=70 stone)
    de orb = new de(w, 1.5D, 70.25D, 4.5D, 60);
    orb.bp = 0.0D;
    orb.bq = 0.0D;
    orb.br = 0.0D;
    orb.bs = 0.0F;
    w.b(orb);

    // Walled SE death alcove at x=11..12, z=13..14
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

    // Unlit 4x5 Obsidian Nether portal frame at x=4, z=7..10
    for (int z = 7; z <= 10; z++) {
      w.b(4, 69, z, 49, 0);
      w.b(4, 73, z, 49, 0);
    }
    for (int y = 70; y <= 72; y++) {
      w.b(4, y, 7, 49, 0);
      w.b(4, y, 10, 49, 0);
    }
  }

  private static void buildMultiArena(gp w) {
    buildDeck(w);
    w.b(8, 70, 6, 3, 0); // Dirt block 2m north of C1
    w.b(7, 70, 6, 1, 0); // West backstop bumper
    w.b(8, 70, 5, 1, 0); // North backstop bumper
  }

  private static void buildMobCapVault(gp w) {
    for (int x = 64; x <= 68; x++) {
      for (int z = 64; z <= 76; z++) {
        for (int y = 66; y <= 71; y++) {
          boolean wall = x == 64 || x == 68 || y == 66 || y == 71 || z == 64 || z == 70 || z == 76;
          w.b(x, y, z, wall ? 1 : (z > 70 ? 9 : 0), 0);
        }
      }
    }
    for (int i = 0; i < 30; i++) {
      ne pig = (ne) kr.a("Pig", w);
      pig.c(66.5D, 67.0D, 67.5D, 0.0F, 0.0F);
      w.b(pig);
    }
    for (int i = 0; i < 12; i++) {
      ne squid = (ne) kr.a("Squid", w);
      squid.c(66.5D, 68.0D, 73.5D, 0.0F, 0.0F);
      w.b(squid);
    }
  }

  private static void buildNetherLanding(gp w) {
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

  private static void seedSinglePlayer(MinecraftServer server, gp overworld, ux save)
      throws Exception {
    gi p = new gi(server, overworld, "WirePlayer", new wd(overworld));
    p.a = WireRandom.allocateWithoutConstructor(NoopNetHandler.class);
    p.c(8.5D, 70.0D, 8.5D, 0.0F, 0.0F);
    p.bx = true;
    p.ap = 20;
    java.lang.reflect.Field foodField = ti.class.getDeclaredField("a");
    foodField.setAccessible(true);
    foodField.setInt(p.n, 14); // Hungry (<18) to exercise eating & hunger restore
    java.lang.reflect.Field satField = ti.class.getDeclaredField("b");
    satField.setAccessible(true);
    satField.setFloat(p.n, 0.0F);
    p.a(new cf(7, 70, 4));
    p.k.a[0] = new kp(284, 1, 0); // Gold Shovel
    p.k.a[1] = new kp(4, 8, 0); // Cobblestone x8
    p.k.a[2] = new kp(17, 4, 0); // Oak Log x4
    p.k.a[3] = new kp(272, 1, 0); // Stone Sword (used for mob hit + enchanting NBT)
    p.k.a[4] = new kp(259, 1, 0); // Flint & Steel
    p.k.a[5] = new kp(297, 1, 0); // Bread (+5 food, +6.0 saturation)
    p.k.a[6] = new kp(373, 1, 8194); // Potion of Swiftness (Speed I, 3:00 -> 0x29)
    p.k.a[7] = new kp(335, 1, 0); // Milk Bucket (clears potion -> 0x2A)
    save.a(p);
  }

  private static void seedMultiPlayer(MinecraftServer server, gp overworld, ux save, String name,
      double x, double z, float yaw) {
    gi p = new gi(server, overworld, name, new wd(overworld));
    p.a = WireRandom.allocateWithoutConstructor(NoopNetHandler.class);
    p.c(x, 70.0D, z, yaw, 0.0F);
    p.bx = true;
    p.ap = 20;
    p.k.a[0] = new kp(284, 1, 0);
    p.k.a[1] = new kp(4, 8, 0);
    p.k.a[3] = new kp(272, 1, 0);
    save.a(p);
  }

  private static final class NoopNetHandler extends mm {
    private NoopNetHandler() {
      super(null, null, null);
    }

    @Override
    public void b(lx packet) {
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
