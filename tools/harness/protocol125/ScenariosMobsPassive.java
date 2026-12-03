import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Spawns and verifies Protocol 29 {@code 0x18} MobSpawn + {@code 0x28} DataWatcher metadata across
 * every passive and player-constructed 1.2.5 mob: Villager, Sheep (dye+shear), Wolf (tame+sit+
 * angry+health), Ocelot/Cat (tame+sit+skin), Cow, Chicken, Squid, MushroomCow, Pig, Snowman, and
 * IronGolem (player-created flag).
 */
final class ScenariosMobsPassive {
  private ScenariosMobsPassive() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Collections.singletonList(
        new Protocol29Scenario.Spec("p29-entity-mobs-passive-and-golems", "entities",
            ScenariosMobsPassive::passiveMobsAndGolems));
  }

  private static Protocol29Scenario.Outcome passiveMobsAndGolems(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.spawnAnimals = true;
    cfg.spawnNpcs = true;
    cfg.ops = new String[] {"ProtoPas"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "ent-pas", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-entity-mobs-passive-and-golems\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoPas", srv.port(), 0, false);
        int fx = cli.floorX(), fz = cli.floorZ();

        // 1) Villager (120) with profession Int metadata 16:2
        Protocol29Packet vil = Protocol29Helpers.spawnEgg(cli, 0, 120, fx + 2, 3, fz - 2);
        Protocol29Scenario.require(vil.strAt(0).contains("16:2="),
            "villager missing 16:2 profession: " + vil.strAt(0));
        trace.append("villager_0x18=type:120 has_prof_16_2:true\n");

        // 2) Passive farm/water/biome mobs: Cow(92), Chicken(93), Squid(94), Mooshroom(96), Pig(90)
        int[] simple = new int[] {92, 93, 94, 96, 90};
        for (int i = 0; i < simple.length; i++) {
          Protocol29Packet m = Protocol29Helpers.spawnEgg(cli, 0, simple[i], fx - 2, 3, fz - 2 + i);
          Protocol29Scenario.require(m.strAt(0).contains("0:0="), "mob missing base DW");
        }
        trace.append("passive_0x18=cow:92,chicken:93,squid:94,mooshroom:96,pig:90\n");

        // 3) Sheep (91): dye red (351:1:1 -> color 14) + shear (359 -> bit 16 => 30)
        Protocol29Packet sheep = Protocol29Helpers.spawnEgg(cli, 0, 91, fx + 1, 3, fz);
        int sheepEid = sheep.intAt(0);
        Protocol29Scenario.require(sheep.strAt(0).contains("16:0="), "sheep missing 16:0");
        Protocol29Packet.ItemSlot redDye = Protocol29WireWrite.plainItem(351, 2, 1);
        Protocol29Packet.ItemSlot shears = Protocol29WireWrite.plainItem(359, 1, 0);
        Protocol29Helpers.giveHotbar(cli, 1, redDye);
        Protocol29Helpers.giveHotbar(cli, 2, shears);
        cli.chatFence("SHEEP_TOOLS");
        Protocol29WireWrite.sendHeldItem(cli.out(), 1);
        Protocol29WireWrite.sendUseEntity(cli.out(), cli.entityId, sheepEid, 0);
        cli.readUntil(p -> p.id == 0x28 && p.intAt(0) == sheepEid && p.strAt(0).contains("16:0=14"),
            5000, "Sheep red dye 0x28");
        Protocol29WireWrite.sendHeldItem(cli.out(), 2);
        Protocol29WireWrite.sendUseEntity(cli.out(), cli.entityId, sheepEid, 0);
        cli.readUntil(p -> p.id == 0x28 && p.intAt(0) == sheepEid && p.strAt(0).contains("16:0=30"),
            5000, "Sheep sheared 0x28");
        cli.findOrRead(p -> p.id == 0x15 && p.intAt(1) == 35 && p.intAt(3) == 14,
            5000, "Sheep red wool drop 0x15");
        trace.append("sheep_0x18=type:91 dye_0x28:16:0=14 shear_0x28:16:0=30 wool_drop:35:14\n");

        // 4) Wolf (95): tame with Bones (352) -> 0x26 status 7, 16:0=5 (tame+sit), 17:4="ProtoPas",
        //    18:2=20, then toggle stand (16:0=4); plus second wolf punched in survival -> angry
        Protocol29Packet wolf = Protocol29Helpers.spawnEgg(cli, 0, 95, fx, 3, fz + 1);
        int wolfEid = wolf.intAt(0);
        Protocol29Packet.ItemSlot bones = Protocol29WireWrite.plainItem(352, 64, 0);
        Protocol29Helpers.giveHotbar(cli, 1, bones);
        Protocol29Helpers.giveHotbar(cli, 3, Protocol29Packet.ItemSlot.empty());
        cli.chatFence("WOLF_TOOLS");
        Protocol29WireWrite.sendHeldItem(cli.out(), 1);
        tameUntilStatus7(cli, wolfEid, "ProtoPas");
        Protocol29WireWrite.sendHeldItem(cli.out(), 3);
        Protocol29WireWrite.sendUseEntity(cli.out(), cli.entityId, wolfEid, 0);
        cli.readUntil(p -> p.id == 0x28 && p.intAt(0) == wolfEid && p.strAt(0).contains("16:0=4"),
            5000, "Wolf stand 0x28");
        Protocol29Packet wolf2 = Protocol29Helpers.spawnEgg(cli, 0, 95, fx, 3, fz - 1);
        int wolf2Eid = wolf2.intAt(0);
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoPas", 0);
        Protocol29WireWrite.sendUseEntity(cli.out(), cli.entityId, wolf2Eid, 1);
        cli.readUntil(p -> p.id == 0x28 && p.intAt(0) == wolf2Eid && p.strAt(0).contains("16:0=2"),
            5000, "Wolf angry 0x28");
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoPas", 1);
        trace.append("wolf_0x28=tame_sit(16:0=5,owner:ProtoPas,hp:20)->stand(16:0=4),angry(16:0=2)\n");

        // 5) Ocelot / Cat (98): hold Raw Fish (349), allow tempt AI, tame -> skin 1..3 + owner
        Protocol29Packet.ItemSlot fish = Protocol29WireWrite.plainItem(349, 64, 0);
        Protocol29Helpers.giveHotbar(cli, 1, fish);
        cli.chatFence("CAT_FISH");
        Protocol29Packet cat = Protocol29Helpers.spawnEgg(cli, 0, 98, fx + 1, 3, fz + 1);
        int catEid = cat.intAt(0);
        Protocol29Scenario.require(cat.strAt(0).contains("18:0=0"), "ocelot initial skin 0");
        Protocol29WireWrite.sendHeldItem(cli.out(), 1);
        int catSkin = tameOcelot(cli, catEid, "ProtoPas");
        Protocol29Scenario.require(catSkin >= 1 && catSkin <= 3, "invalid cat skin: " + catSkin);
        Protocol29WireWrite.sendHeldItem(cli.out(), 3);
        Protocol29WireWrite.sendUseEntity(cli.out(), cli.entityId, catEid, 0);
        cli.readUntil(p -> p.id == 0x28 && p.intAt(0) == catEid && p.strAt(0).contains("16:0=4"),
            5000, "Cat stand 0x28");
        trace.append("ocelot_0x18=type:98 tame_skin_1_to_3:true owner:ProtoPas stand:16:0=4\n");

        // 6) Snowman (97) + IronGolem (99, playerCreated 16:0=1) built on empty ground +24m away
        //    so roaming passive mobs spawned above can never block Snow/Iron block placement.
        Protocol29Helpers.moveTo(cli, cli.posX + 24.0D, 4.0D, cli.posZ, true);
        int gx = cli.floorX() + 3, gz = cli.floorZ();
        Protocol29Helpers.awaitChunk(cli, gx, gz + 3);
        Protocol29Packet.ItemSlot snow = Protocol29WireWrite.plainItem(80, 4, 0);
        Protocol29Packet.ItemSlot iron = Protocol29WireWrite.plainItem(42, 8, 0);
        Protocol29Packet.ItemSlot pump = Protocol29WireWrite.plainItem(86, 4, 0);
        Protocol29Helpers.giveHotbar(cli, 4, snow);
        Protocol29Helpers.giveHotbar(cli, 5, iron);
        Protocol29Helpers.giveHotbar(cli, 6, pump);
        cli.chatFence("GOLEM_BLOCKS");

        Protocol29Helpers.placeBlock(cli, 4, snow, gx, 3, gz, 1, 80);
        Protocol29Helpers.placeBlock(cli, 4, snow, gx, 4, gz, 1, 80);
        Protocol29Helpers.placeBlock(cli, 6, pump, gx, 5, gz, 1, -1);
        cli.readUntil(p -> p.id == 0x18 && p.intAt(1) == 97, 5000, "Snowman MobSpawn 0x18");

        int ix = gx, iz = gz + 3;
        Protocol29Helpers.placeBlock(cli, 5, iron, ix, 3, iz, 1, 42);
        Protocol29Helpers.placeBlock(cli, 5, iron, ix, 4, iz, 1, 42);
        Protocol29Helpers.placeBlock(cli, 5, iron, ix, 5, iz, 2, 42);
        Protocol29Helpers.placeBlock(cli, 5, iron, ix, 5, iz, 3, 42);
        Protocol29Helpers.placeBlock(cli, 6, pump, ix, 5, iz, 1, -1);
        Protocol29Packet golem = cli.readUntil(
            p -> p.id == 0x18 && p.intAt(1) == 99, 5000, "IronGolem MobSpawn 0x18");
        boolean playerCreated = golem.strAt(0).contains("16:0=1");
        if (!playerCreated) {
          cli.readUntil(p -> p.id == 0x28 && p.intAt(0) == golem.intAt(0)
              && p.strAt(0).contains("16:0=1"), 5000, "IronGolem playerCreated 0x28");
          playerCreated = true;
        }
        trace.append("constructed_0x18=snowman:97,irongolem:99(playerCreated:16:0=1)\n");
        cli.disconnect("Quitting");
      }
      String sig = "passive=all11,sheep=dye+shear,wolf=tame+sit+angry,cat=tame+skin+sit,golems=97+99";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static void tameUntilStatus7(Protocol29Client cli, int eid, String owner)
      throws Exception {
    boolean sawStatus7 = false;
    boolean sawOwner = false;
    boolean sawHp20 = false;
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
    while (!(sawStatus7 && sawOwner && sawHp20) && System.nanoTime() < deadline) {
      if (!sawStatus7) {
        Protocol29WireWrite.sendUseEntity(cli.out(), cli.entityId, eid, 0);
      }
      long stepEnd = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(250);
      while (System.nanoTime() < stepEnd) {
        try {
          Protocol29Packet p = cli.readNext(80);
          if (p == null) {
            throw new IllegalStateException("EOF taming wolf");
          }
          if (p.id == 0x26 && p.intAt(0) == eid && p.intAt(1) == 7) {
            sawStatus7 = true;
          } else if (p.id == 0x28 && p.intAt(0) == eid) {
            if (p.strAt(0).contains("17:4=\"" + owner + "\"")) {
              sawOwner = true;
            }
            if (p.strAt(0).contains("18:2=20")) {
              sawHp20 = true;
            }
          }
        } catch (java.net.SocketTimeoutException ignored) {
          Protocol29WireWrite.sendFlying(cli.out(), true);
        }
      }
    }
    Protocol29Scenario.require(sawStatus7 && sawOwner && sawHp20,
        "wolf taming incomplete: st7=" + sawStatus7 + " owner=" + sawOwner + " hp20=" + sawHp20);
  }

  private static int tameOcelot(Protocol29Client cli, int eid, String owner) throws Exception {
    int skin = 0;
    boolean sawOwner = false;
    int cx = cli.floorX() * 32 + 16;
    int cz = cli.floorZ() * 32 + 16;
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
    while (!(skin >= 1 && sawOwner) && System.nanoTime() < deadline) {
      Protocol29WireWrite.sendFlying(cli.out(), true);
      Protocol29WireWrite.sendUseEntity(cli.out(), cli.entityId, eid, 0);
      long stepEnd = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(300);
      while (System.nanoTime() < stepEnd) {
        try {
          Protocol29Packet p = cli.readNext(80);
          if (p == null) {
            throw new IllegalStateException("EOF taming ocelot");
          }
          if ((p.id == 0x1F || p.id == 0x21) && p.intAt(0) == eid) {
            cx += p.intAt(1);
            cz += p.intAt(3);
          } else if (p.id == 0x22 && p.intAt(0) == eid) {
            cx = p.intAt(1);
            cz = p.intAt(3);
          } else if (p.id == 0x28 && p.intAt(0) == eid) {
            String dw = p.strAt(0);
            if (dw.contains("17:4=\"" + owner + "\"")) {
              sawOwner = true;
            }
            for (int s = 1; s <= 3; s++) {
              if (dw.contains("18:0=" + s)) {
                skin = s;
              }
            }
          }
        } catch (java.net.SocketTimeoutException ignored) {
          Protocol29WireWrite.sendFlying(cli.out(), true);
        }
      }
      double dx = cx / 32.0D - cli.posX;
      double dz = cz / 32.0D - cli.posZ;
      if (Math.hypot(dx, dz) > 2.6D) {
        Protocol29Helpers.moveTo(cli, cli.posX + dx * 0.5D, 4.0D, cli.posZ + dz * 0.5D, true);
      }
    }
    Protocol29Scenario.require(skin >= 1 && sawOwner,
        "ocelot taming incomplete: skin=" + skin + " owner=" + sawOwner);
    return skin;
  }
}
