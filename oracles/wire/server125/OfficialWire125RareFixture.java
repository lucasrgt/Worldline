import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import net.minecraft.server.MinecraftServer;

/**
 * Generates deterministic Minecraft 1.2.5 rare-packet Anvil fixture worlds ({@code rare} and
 * {@code rare-multi}) using the untouched official 1.2.5 server JAR.
 */
public final class OfficialWire125RareFixture {
  private OfficialWire125RareFixture() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 1 || arguments.length > 2) {
      throw new IllegalArgumentException(
          "usage: OfficialWire125RareFixture OUTPUT_DIR [--multi]");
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
    ky.a();
    MinecraftServer server = new MinecraftServer();
    server.d = new sv(dir.resolve("server.properties").toFile());
    server.n = false;
    server.h = new jg(server);
    server.m = new xa[] {new xa(server, 0), new xa(server, -1), new xa(server, 1)};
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
    OfficialWire125Fixture.preload(overworld, -4, 5);
    for (int cx = 3; cx <= 9; cx++) {
      for (int cz = -3; cz <= 3; cz++) {
        theEnd.G.c(cx, cz);
      }
    }
    overworld.s().a(8, 70, 8);
    OfficialWire125Fixture.stabilizeChunks(overworld, -4, 4, 1);

    if (multi) {
      overworld.a(6000L);
      buildRareMultiArena(overworld);
      OfficialWire125Fixture.buildMobCapVault(overworld);
      OfficialWire125Fixture.convergeLighting(overworld, -6, 20, 62, 76, -6, 20);
      seedMultiPlayer(server, overworld, save, "WirePlayer1", 7.5D, 8.5D, -90.0F, false);
      seedMultiPlayer(server, overworld, save, "WirePlayer2", 11.5D, 8.5D, 90.0F, true);
    } else {
      overworld.a(14000L);
      fj info = overworld.s();
      info.b(false);
      info.c(10);
      info.a(true);
      info.b(5000);
      buildRareSingleArena(overworld, theEnd);
      OfficialWire125Fixture.buildMobCapVault(overworld);
      OfficialWire125Fixture.convergeLighting(overworld, -6, 20, 62, 76, -6, 20);
      seedRarePlayer(server, overworld, save);
    }
    theEnd.a(true, null);
    nether.a(true, null);
    overworld.a(true, null);
    dk.a.a();
  }

  private static void buildRareSingleArena(gp w, gp theEnd) {
    OfficialWire125Fixture.buildDeck(w);
    w.b(7, 70, 5, 26, 2); // Bed foot
    w.b(7, 70, 4, 26, 10); // Bed head
    w.b(11, 70, 6, 25, 0); // Note block
    w.b(12, 70, 6, 61, 0); // Furnace
    w.b(13, 70, 6, 52, 0); // MobSpawner -> S2C 0x84 TileEntityData
    dx spawner = (dx) w.b(13, 70, 6);
    spawner.a("Pig");

    // Painting wall at x=2, y=70..72, z=12..14
    for (int y = 70; y <= 72; y++) {
      for (int z = 12; z <= 14; z++) {
        w.b(2, y, z, 1, 0);
      }
    }
    // 3x3 enclosed water pool at x=2..4, y=69, z=2..4
    for (int x = 2; x <= 4; x++) {
      for (int z = 2; z <= 4; z++) {
        w.b(x, 69, z, 9, 0);
      }
    }
    // Rail strip at x=6, y=70, z=2..4
    w.b(6, 70, 1, 1, 0);
    w.b(6, 70, 2, 66, 0);
    w.b(6, 70, 3, 66, 0);
    w.b(6, 70, 4, 66, 0);
    w.b(6, 70, 5, 1, 0);

    // Falling-sand pillar at (9, 70..71, 2) above open (9, 70, 3)
    w.b(9, 70, 2, 1, 0);
    w.b(9, 71, 2, 1, 0);

    // Cobblestone-walled TNT at (15, 70, 4) for 0x3C Explosion records
    w.b(15, 70, 4, 46, 0);
    w.b(14, 70, 4, 4, 0);
    w.b(16, 70, 4, 4, 0);
    w.b(15, 70, 3, 4, 0);
    w.b(15, 70, 5, 4, 0);

    // End Portal block in Overworld at (14, 70, 8) and clear return End Portal at (99..101, 49, 3)
    w.b(14, 70, 8, 119, 0);
    v.a = true;
    for (int x = 98; x <= 102; x++) {
      for (int z = -2; z <= 4; z++) {
        theEnd.b(x, 48, z, 49, 0);
        for (int y = 49; y <= 52; y++) {
          theEnd.b(x, y, z, 0, 0);
        }
      }
    }
    for (int x = 99; x <= 101; x++) {
      theEnd.b(x, 49, 3, 119, 0);
    }
    v.a = false;

    // 2-deep Sheep pit (6, 68..69, 11) and Pig pit (8, 68..69, 11)
    w.b(6, 68, 11, 0, 0);
    w.b(6, 69, 11, 0, 0);
    eh sheep = (eh) kr.a("Sheep", w);
    sheep.c(6.5D, 68.0D, 11.5D, 180.0F, 0.0F);
    sheep.ap = 10;
    w.b(sheep);

    w.b(8, 68, 11, 0, 0);
    w.b(8, 69, 11, 0, 0);
    ne pig = (ne) kr.a("Pig", w);
    pig.c(8.5D, 68.0D, 11.5D, 180.0F, 0.0F);
    pig.ap = 10;
    w.b(pig);

    // SE death alcove at x=11..12, z=13..14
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
  }

  private static void buildRareMultiArena(gp w) {
    OfficialWire125Fixture.buildDeck(w);
    w.b(9, 70, 6, 54, 0); // Shared Chest
    lh chest = (lh) w.b(9, 70, 6);
    chest.a(0, new kp(4, 8, 0));
  }

  private static void seedRarePlayer(MinecraftServer server, gp overworld, ux save) {
    gi p = new gi(server, overworld, "WirePlayer", new wd(overworld));
    p.a = WireRandom.allocateWithoutConstructor(OfficialWire125Fixture.NoopNetHandler.class);
    p.c(8.5D, 70.0D, 8.5D, 0.0F, 0.0F);
    p.bx = true;
    p.ap = 20;
    p.a(new cf(7, 70, 4));
    p.k.a[0] = new kp(284, 1, 0); // Gold Shovel
    p.k.a[1] = new kp(259, 1, 0); // Flint & Steel
    p.k.a[2] = new kp(323, 2, 0); // Sign
    p.k.a[3] = new kp(358, 1, 0); // Map
    p.k.a[4] = new kp(359, 1, 0); // Shears
    p.k.a[5] = new kp(261, 1, 0); // Bow
    p.k.a[6] = new kp(332, 1, 0); // Snowball
    p.k.a[7] = new kp(344, 1, 0); // Egg
    p.k.a[8] = new kp(346, 1, 0); // Fishing Rod
    p.k.a[9] = new kp(333, 1, 0); // Boat
    p.k.a[10] = new kp(328, 1, 0); // Minecart
    p.k.a[11] = new kp(12, 2, 0); // Sand
    p.k.a[12] = new kp(321, 2, 0); // Painting
    p.k.a[13] = new kp(368, 1, 0); // Ender Pearl
    p.k.a[14] = new kp(373, 1, 16386); // Splash Potion (thrower=16386, type=73)
    kp sharp = new kp(276, 1, 0);
    sharp.a(on.j, 1); // Sharpness I Diamond Sword for S2C 0x12 anim=7
    p.k.a[15] = sharp;
    p.k.a[16] = new kp(262, 4, 0); // Arrow
    save.a(p);
  }

  private static void seedMultiPlayer(MinecraftServer server, gp overworld, ux save, String name,
      double x, double z, float yaw, boolean withArmor) {
    gi p = new gi(server, overworld, name, new wd(overworld));
    p.a = WireRandom.allocateWithoutConstructor(OfficialWire125Fixture.NoopNetHandler.class);
    p.c(x, 70.0D, z, yaw, 0.0F);
    p.bx = true;
    p.ap = 20;
    p.k.a[0] = new kp(284, 1, 0);
    p.k.a[1] = new kp(272, 1, 0);
    if (withArmor) {
      p.k.a[2] = new kp(306, 1, 0);
      p.k.a[3] = new kp(307, 1, 0);
      p.k.a[4] = new kp(308, 1, 0);
      p.k.a[5] = new kp(309, 1, 0);
    }
    save.a(p);
  }
}
