import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Protocol 29 {@code 0x18} MobSpawn + {@code 0x28} DataWatcher coverage for all hostile 1.2.5 mobs
 * (Creeper, Skeleton, Spider, Zombie, Slime, Ghast+Fireball, PigZombie, Enderman, CaveSpider,
 * Silverfish, Blaze, MagmaCube) and The End dimension boss ({@code EnderDragon} type 63 boss health
 * + {@code EnderCrystal} type 51).
 */
final class ScenariosMobsHostile {
  private ScenariosMobsHostile() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Arrays.asList(
        new Protocol29Scenario.Spec("p29-entity-mobs-hostile-metadata", "entities",
            ScenariosMobsHostile::hostileMobsAndMetadata),
        new Protocol29Scenario.Spec("p29-entity-end-dragon-and-crystal", "entities",
            ScenariosMobsHostile::endDragonAndCrystal));
  }

  private static Protocol29Scenario.Outcome hostileMobsAndMetadata(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.spawnMonsters = true;
    cfg.difficulty = 1;
    cfg.ops = new String[] {"ProtoHost"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "ent-host", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-entity-mobs-hostile-metadata\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoHost", srv.port(), 0, false);
        int fx = cli.floorX(), fz = cli.floorZ();
        // Build 3-high Cobble wall BEFORE setting night so no natural mobs block placement
        Protocol29Packet.ItemSlot cob = Protocol29WireWrite.plainItem(4, 16, 0);
        Protocol29Helpers.giveHotbar(cli, 1, cob);
        cli.chatFence("WALL_READY");
        int wx = fx + 3, wz = fz + 4;
        for (int dz = -1; dz <= 1; dz++) {
          Protocol29Helpers.placeBlock(cli, 1, cob, wx, 3, wz + dz, 1, 4);
          Protocol29Helpers.placeBlock(cli, 1, cob, wx, 4, wz + dz, 1, 4);
        }
        srv.command("time set 14000"); // night so undead do not burn in sunlight
        cli.chatFence("NIGHT_SET");

        // 1) Spawn non-flag hostiles + size/carried metadata mobs in Creative
        Protocol29Packet enderman = Protocol29Helpers.spawnEgg(cli, 0, 58, fx + 3, 3, fz - 3);
        Protocol29Scenario.require(enderman.strAt(0).contains("16:0=0")
            && enderman.strAt(0).contains("17:0=0"), "enderman DW: " + enderman.strAt(0));
        Protocol29Packet slime = Protocol29Helpers.spawnEgg(cli, 0, 55, fx + 4, 3, fz - 2);
        Protocol29Scenario.require(slime.strAt(0).contains("16:0="), "slime size DW");
        Protocol29Packet magma = Protocol29Helpers.spawnEgg(cli, 0, 62, fx + 4, 3, fz - 1);
        Protocol29Scenario.require(magma.strAt(0).contains("16:0="), "magma size DW");
        int[] baseHostiles = new int[] {51, 54, 57, 59, 60};
        for (int i = 0; i < baseHostiles.length; i++) {
          Protocol29Helpers.spawnEgg(cli, 0, baseHostiles[i], fx - 4, 3, fz - 2 + i);
        }
        trace.append("hostile_base_0x18=enderman:58(16:0=0,17:0=0),slime:55(16:0),magma:62(16:0),")
            .append("skeleton:51,zombie:54,pigzombie:57,cavespider:59,silverfish:60\n");

        // 2) Creeper (50): verify initial 16:0=-1,17:0=0 then Survival proximity -> swell 16:0=1
        Protocol29Packet creep = Protocol29Helpers.spawnEgg(cli, 0, 50, fx + 2, 3, fz);
        int creepEid = creep.intAt(0);
        Protocol29Scenario.require(creep.strAt(0).contains("16:0=-1")
            && creep.strAt(0).contains("17:0=0"), "creeper DW: " + creep.strAt(0));
        int markCr = cli.received().size();
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoHost", 0);
        Protocol29Helpers.findOrReadSince(cli, markCr,
            p -> p.id == 0x28 && p.intAt(0) == creepEid && p.strAt(0).contains("16:0=1"),
            8000, "Creeper swell 0x28 16:0=1");
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoHost", 1);
        trace.append("creeper_0x18=type:50 init:16:0=-1,17:0=0 swell_0x28:16:0=1\n");

        // 3) Spider (52) climb flag 16:0=1: place flowing water (block 8) at (wx+2, 4, wz)
        //    so continuous -X water current pushes Spider at (wx+1, 4, wz) into the 2-high
        //    cobble wall at wx on every server tick -> sustained isCollidedHorizontally -> 16:0=1.
        Protocol29Packet.ItemSlot water = Protocol29WireWrite.plainItem(8, 1, 0);
        Protocol29Helpers.giveHotbar(cli, 2, water);
        cli.readUntil(p -> p.id == 0x67 && p.intAt(0) == 0 && p.intAt(1) == 38
            && p.items.get(0).itemId == 8, 5000, "Water block 0x67");
        Protocol29Helpers.placeBlock(cli, 2, water, wx + 2, 3, wz, 1, 8);
        Protocol29Packet spider = Protocol29Helpers.spawnEgg(cli, 0, 52, wx + 1, 3, wz);
        int spiderEid = spider.intAt(0);
        Protocol29Scenario.require(spider.strAt(0).contains("16:0=0"), "spider init DW");
        cli.readUntil(
            p -> p.id == 0x28 && p.intAt(0) == spiderEid && p.strAt(0).contains("16:0=1"),
            8000, "Spider climb 0x28 16:0=1");
        trace.append("spider_0x18=type:52 init:16:0=0 climb_0x28:16:0=1\n");

        // 4) Move to fresh spot (+80, 0), test Blaze (61) fire flag 16:0=1 + Ghast (56) attack
        //    flag 16:0=1 & EntityFireball (0x17 type 63)
        Protocol29Helpers.moveTo(cli, cli.posX + 40.0D, 4.0D, cli.posZ, true);
        int bx = cli.floorX(), bz = cli.floorZ();
        Protocol29Helpers.awaitChunk(cli, bx + 4, bz);
        Protocol29Packet blaze = Protocol29Helpers.spawnEgg(cli, 0, 61, bx + 4, 3, bz);
        int blazeEid = blaze.intAt(0);
        Protocol29Scenario.require(blaze.strAt(0).contains("16:0=0"), "blaze init DW");
        int markBl = cli.received().size();
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoHost", 0);
        Protocol29Helpers.findOrReadSince(cli, markBl,
            p -> p.id == 0x28 && p.intAt(0) == blazeEid && p.strAt(0).contains("16:0=1"),
            12000, "Blaze fire flag 0x28 16:0=1");
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoHost", 1);
        trace.append("blaze_0x18=type:61 init:16:0=0 fire_0x28:16:0=1\n");

        Protocol29Helpers.moveTo(cli, cli.posX + 40.0D, 4.0D, cli.posZ, true);
        int gx = cli.floorX(), gz = cli.floorZ();
        Protocol29Helpers.awaitChunk(cli, gx + 4, gz);
        Protocol29Packet ghast = Protocol29Helpers.spawnEgg(cli, 0, 56, gx + 4, 3, gz);
        int ghastEid = ghast.intAt(0);
        Protocol29Scenario.require(ghast.strAt(0).contains("16:0=0"), "ghast init DW");
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoHost", 0);
        boolean sawGhastAtk = false;
        boolean sawFireball = false;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (!(sawGhastAtk && sawFireball) && System.nanoTime() < deadline) {
          try {
            Protocol29Packet p = cli.readNext(120);
            if (p == null) {
              throw new IllegalStateException("EOF waiting for ghast fireball");
            }
            if (p.id == 0x28 && p.intAt(0) == ghastEid && p.strAt(0).contains("16:0=1")) {
              sawGhastAtk = true;
            } else if (p.id == 0x17 && p.intAt(1) == 63) {
              sawFireball = true;
            }
          } catch (java.net.SocketTimeoutException ignored) {
            Protocol29WireWrite.sendFlying(cli.out(), true);
          }
        }
        Protocol29Scenario.require(sawGhastAtk && sawFireball,
            "ghast attack incomplete: atk=" + sawGhastAtk + " fireball=" + sawFireball);
        trace.append("ghast_0x18=type:56 init:16:0=0 attack_0x28:16:0=1 fireball_0x17:type63\n");
        cli.disconnect("Quitting");
      }
      String sig = "hostiles=all12,creeper=swell,spider=climb,blaze=fire,ghast=atk+fireball63";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static Protocol29Scenario.Outcome endDragonAndCrystal(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.spawnMonsters = true;
    cfg.difficulty = 1;
    cfg.ops = new String[] {"ProtoEnd"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "ent-end", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-entity-end-dragon-and-crystal\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoEnd", srv.port(), 0, false);
        // Move near End arrival coordinates (100, 49, 0) in Overworld so NetServerHandler's
        // post-moveEntity setPositionAndRotation does not trigger a >10-block speed kick!
        Protocol29Helpers.moveTo(cli, 100.5D, 49.0D, 0.5D, false);
        Protocol29Helpers.awaitChunk(cli, 100, 0);
        Protocol29Packet.ItemSlot stone = Protocol29WireWrite.plainItem(1, 4, 0);
        Protocol29Packet.ItemSlot portal = Protocol29WireWrite.plainItem(119, 1, 0);
        Protocol29Helpers.giveHotbar(cli, 0, stone);
        Protocol29Helpers.giveHotbar(cli, 1, portal);
        cli.chatFence("END_PORTAL_READY");
        // Build stone support at y=47..48 (or place pillar at 100,48,0 via stepping down)
        Protocol29Helpers.moveTo(cli, 100.5D, 4.0D, 2.5D, true);
        for (int y = 3; y <= 47; y++) {
          Protocol29Helpers.moveTo(cli, 100.5D, (double) (y + 2), 2.5D, false);
          Protocol29Helpers.placeBlock(cli, 0, stone, 100, y, 0, 1, 1);
        }
        Protocol29Helpers.placeBlock(cli, 1, portal, 100, 48, 0, 1, 119);
        Protocol29Helpers.moveTo(cli, 100.5D, 49.0D, 0.5D, false);

        Protocol29Packet resp = cli.readUntil(
            p -> p.id == 0x09 && p.intAt(0) == 1, 10000, "End Respawn 0x09 dim=1");
        Protocol29Scenario.require(resp.intAt(1) == 1 && resp.intAt(2) == 1
            && resp.intAt(3) == 256, "unexpected End Respawn fields");
        cli.readUntil(p -> p.id == 0x0D, 8000, "End PlayerLookMove 0x0D");
        cli.echoPosition(true);
        cli.readUntil(p -> p.id == 0x33, 10000, "End MapChunk 0x33");
        cli.chatFence("IN_END");
        // Lift above obsidian arrival platform first, then fly smoothly toward center (0, 85, 0)
        Protocol29Helpers.moveTo(cli, cli.posX, 85.0D, cli.posZ, false);

        // Fly from End arrival platform (~100, 85, 0) toward center (0, 85, 0) to observe both
        // EnderDragon (0x18 type 63, boss health 16:2=200) and EnderCrystal (0x17 type 51)
        boolean sawDragon = false;
        boolean sawCrystal = false;
        double targetX = 0.0D, targetY = 85.0D, targetZ = 0.0D;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(25);
        while (!(sawDragon && sawCrystal) && System.nanoTime() < deadline) {
          if (Math.hypot(targetX - cli.posX, targetZ - cli.posZ) > 3.0D) {
            double dx = targetX - cli.posX;
            double dy = targetY - cli.posY;
            double dz = targetZ - cli.posZ;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double step = Math.min(dist, 3.0D);
            cli.posX += dx * (step / dist);
            cli.posY += dy * (step / dist);
            cli.stance = cli.posY + 1.62D;
            cli.posZ += dz * (step / dist);
            Protocol29WireExtra.sendPosition(cli.out(), cli.posX, cli.posY, cli.stance,
                cli.posZ, false);
          } else {
            Protocol29WireWrite.sendFlying(cli.out(), false);
          }
          for (int i = 0; i < 6; i++) {
            try {
              Protocol29Packet p = cli.readNext(40);
              if (p == null) {
                throw new IllegalStateException("EOF in The End:\n" + srv.tail());
              }
              if (p.id == 0xFF) {
                throw new IllegalStateException("kicked in The End: " + p.strAt(0));
              }
              if (p.id == 0x0D) {
                cli.echoPosition(false);
              } else if (p.id == 0x18 && p.intAt(1) == 63) {
                Protocol29Scenario.require(p.strAt(0).contains("16:2="),
                    "dragon missing boss health 16:2: " + p.strAt(0));
                sawDragon = true;
              } else if (p.id == 0x17 && p.intAt(1) == 51) {
                sawCrystal = true;
              }
            } catch (java.net.SocketTimeoutException ignored) {
              break;
            }
          }
        }
        Protocol29Scenario.require(sawDragon && sawCrystal,
            "End entities incomplete: dragon=" + sawDragon + " crystal=" + sawCrystal);
        trace.append("end_respawn_0x09=dim:1 diff:1 mode:1 height:256 levelType:")
            .append(resp.strAt(0)).append('\n')
            .append("dragon_0x18=type:63 has_boss_hp_16_2:true\n")
            .append("crystal_0x17=type:51\n");
        cli.disconnect("Quitting");
      }
      String sig = "respawn0x09=dim1,dragon0x18=type63+hp16:2,crystal0x17=type51";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }
}
