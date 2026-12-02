import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import net.minecraft.server.MinecraftServer;

/**
 * Generates deterministic Beta 1.7.3 rare-packet fixture worlds (single-client {@code rare} and
 * 2-client {@code rare-multi}) using the untouched official server JAR.
 */
public final class OfficialWireRareFixture {
  private OfficialWireRareFixture() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 1 || arguments.length > 2) {
      throw new IllegalArgumentException(
          "usage: OfficialWireRareFixture OUTPUT_DIR [--multi]");
    }
    boolean multi = arguments.length == 2 && "--multi".equals(arguments[1]);
    Path dir = Paths.get(arguments[0]).toAbsolutePath().normalize();
    Files.createDirectories(dir);
    String props = "level-name=world\nlevel-seed=" + WireRandom.WORLD_SEED
        + "\nview-distance=3\nallow-nether=true\nspawn-monsters=false\nspawn-animals=true\n";
    Files.write(dir.resolve("server.properties"), props.getBytes(StandardCharsets.UTF_8));
    WireRandom.seedMathRandom();
    buildWorld(dir, multi);
    Files.deleteIfExists(dir.resolve("world/level.dat_old"));
    Files.deleteIfExists(dir.resolve("world/session.lock"));
    System.exit(0);
  }

  private static void buildWorld(Path dir, boolean multi) throws Exception {
    gg.a();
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

    OfficialWireFixture.preload(overworld, -4, 5);
    OfficialWireFixture.preload(nether, -4, 4);
    overworld.q().a(8, 70, 8);
    OfficialWireFixture.stabilizeChunks(overworld, -4, 4, 1);
    OfficialWireFixture.stabilizeChunks(nether, -4, 4, 87);
    if (multi) {
      overworld.a(6000L);
      buildRareMultiArena(overworld);
      OfficialWireFixture.buildMobCapVault(overworld);
      OfficialWireFixture.drainLighting(overworld);
      seedMultiPlayer(server, overworld, "WirePlayer1", 7.5D, 8.5D, -90.0F, false);
      seedMultiPlayer(server, overworld, "WirePlayer2", 11.5D, 8.5D, 90.0F, true);
    } else {
      overworld.a(14000L);
      ct info = overworld.q();
      info.b(false);
      info.c(10);
      info.a(true);
      info.b(5000);
      buildRareSingleArena(overworld);
      OfficialWireFixture.buildMobCapVault(overworld);
      OfficialWireFixture.drainLighting(overworld);
      seedRarePlayer(server, overworld);
    }
    server.f.d();
    nether.a(true, null);
    overworld.a(true, null);
    kq.a();
  }

  private static void buildRareSingleArena(dp w) {
    buildDeck(w);
    w.b(7, 70, 5, 26, 2); // Bed foot
    w.b(7, 70, 4, 26, 10); // Bed head
    w.b(11, 70, 6, 25, 0); // Note block
    w.b(12, 70, 6, 61, 0); // Furnace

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
    // Enclosed rail strip at x=6, y=70, z=2..4
    w.b(6, 70, 1, 1, 0);
    w.b(6, 70, 2, 66, 0);
    w.b(6, 70, 3, 66, 0);
    w.b(6, 70, 4, 66, 0);
    w.b(6, 70, 5, 1, 0);

    // Falling-sand support pillar at (9, 70..71, 2) above open (9, 70, 3)
    w.b(9, 70, 2, 1, 0);
    w.b(9, 71, 2, 1, 0);

    // Cobblestone-walled TNT at (15, 70, 4) for 0x3C explosion records > 0
    w.b(15, 70, 4, 46, 0);
    w.b(14, 70, 4, 4, 0);
    w.b(16, 70, 4, 4, 0);
    w.b(15, 70, 3, 4, 0);
    w.b(15, 70, 5, 4, 0);

    // 2-deep Sheep pit at (6, 68..69, 11)
    w.b(6, 68, 11, 0, 0);
    w.b(6, 69, 11, 0, 0);
    ce sheep = (ce) ga.a("Sheep", w);
    sheep.c(6.5D, 68.0D, 11.5D, 180.0F, 0.0F);
    sheep.ab = 10;
    if (!w.b(sheep)) {
      throw new IllegalStateException("failed to spawn fixture Sheep");
    }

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

  private static void buildRareMultiArena(dp w) {
    buildDeck(w);
    w.b(9, 70, 6, 54, 0); // Shared Chest for transaction mismatch & forced close
    gk chest = (gk) w.b(9, 70, 6);
    chest.a(0, new fy(4, 8, 0));
  }

  private static void buildDeck(dp w) {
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

  private static void seedRarePlayer(MinecraftServer server, dp overworld) {
    dl p = new dl(server, overworld, "WirePlayer", new pu(overworld));
    p.a = WireRandom.allocateWithoutConstructor(OfficialWireFixture.NoopNetHandler.class);
    p.c(8.5D, 70.0D, 8.5D, 0.0F, 0.0F);
    p.ba = true;
    p.ab = 20;
    p.a(new ay(7, 70, 4));
    p.i.a[0] = new fy(284, 1, 0); // Gold Shovel
    p.i.a[1] = new fy(259, 1, 0); // Flint & Steel
    p.i.a[2] = new fy(323, 2, 0); // Sign
    p.i.a[3] = new fy(358, 1, 0); // Map
    p.i.a[4] = new fy(359, 1, 0); // Shears
    p.i.a[5] = new fy(261, 1, 0); // Bow
    p.i.a[6] = new fy(332, 1, 0); // Snowball
    p.i.a[7] = new fy(344, 1, 0); // Egg
    p.i.a[8] = new fy(346, 1, 0); // Fishing Rod
    p.i.a[9] = new fy(333, 1, 0); // Boat
    p.i.a[10] = new fy(328, 1, 0); // Minecart
    p.i.a[11] = new fy(12, 2, 0); // Sand
    p.i.a[12] = new fy(321, 2, 0); // Painting
    p.i.a[13] = new fy(15, 1, 0); // Iron Ore
    p.i.a[14] = new fy(263, 1, 0); // Coal
    p.i.a[15] = new fy(262, 4, 0); // Arrow
    server.f.c(p);
  }

  private static void seedMultiPlayer(MinecraftServer server, dp overworld, String name,
      double x, double z, float yaw, boolean withArmor) {
    dl p = new dl(server, overworld, name, new pu(overworld));
    p.a = WireRandom.allocateWithoutConstructor(OfficialWireFixture.NoopNetHandler.class);
    p.c(x, 70.0D, z, yaw, 0.0F);
    p.ba = true;
    p.ab = 20;
    p.i.a[0] = new fy(284, 1, 0); // Gold Shovel
    p.i.a[1] = new fy(272, 1, 0); // Stone Sword
    if (withArmor) {
      p.i.a[2] = new fy(306, 1, 0); // Iron Helmet
      p.i.a[3] = new fy(307, 1, 0); // Iron Chestplate
      p.i.a[4] = new fy(308, 1, 0); // Iron Leggings
      p.i.a[5] = new fy(309, 1, 0); // Iron Boots
    }
    server.f.c(p);
  }
}
