import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Protocol 29 explosion ({@code 0x3C} TNT & Creeper + {@code 0x1C} knockback), weather/time
 * ({@code 0x04} UpdateTime, {@code 0x46} GameState rain start/stop/gamemode/invalid-bed,
 * {@code 0x47} Weather lightning bolt), and bed sleep/wake ({@code 0x11}, {@code 0x12}).
 */
final class ScenariosExplosionsWeather {
  private ScenariosExplosionsWeather() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Arrays.asList(
        new Protocol29Scenario.Spec("p29-explosions-tnt-and-creeper", "explosions",
            ScenariosExplosionsWeather::explosionsTntAndCreeper),
        new Protocol29Scenario.Spec("p29-weather-time-and-lightning", "weather-time",
            ScenariosExplosionsWeather::weatherTimeAndLightning),
        new Protocol29Scenario.Spec("p29-bed-sleep-wake-and-invalid", "weather-time",
            ScenariosExplosionsWeather::bedSleepWakeAndInvalid));
  }

  private static Protocol29Scenario.Outcome explosionsTntAndCreeper(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.spawnMonsters = true;
    cfg.difficulty = 1;
    cfg.ops = new String[] {"ProtoExp"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "exp-tnt", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-explosions-tnt-and-creeper\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoExp", srv.port(), 0, false);
        int fx = cli.floorX(), fz = cli.floorZ();

        Protocol29Packet.ItemSlot tnt = Protocol29WireWrite.plainItem(46, 1, 0);
        Protocol29Packet.ItemSlot rtorch = Protocol29WireWrite.plainItem(76, 1, 0);
        Protocol29Helpers.giveHotbar(cli, 0, tnt);
        Protocol29Helpers.giveHotbar(cli, 1, rtorch);
        cli.chatFence("TNT_READY");

        // 1) TNT explosion (radius=4.0f) + 0x1C knockback + 0x08 non-fatal damage on survival
        //    player: placed at fx+6 (~6.0m away -> ~11 dmg, leaving ~9 HP so player stays alive!)
        Protocol29Helpers.placeBlock(cli, 0, tnt, fx + 6, 3, fz, 1, 46);
        int markTnt = cli.received().size();
        Protocol29Helpers.placeBlock(cli, 1, rtorch, fx + 7, 3, fz, 1, 76);
        Protocol29Helpers.findOrReadSince(cli, markTnt, p -> p.id == 0x17 && p.intAt(1) == 50,
            5000, "PrimedTnt 0x17");
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoExp", 0);
        Protocol29Packet tntExp = awaitExplosionWithKnockback(cli, 4.0f, true);
        verifyExplosionOffsets(tntExp);
        trace.append("tnt_0x3C=radius:4.0 blocks_gt_0:true offsets_valid:true knockback_0x1C:true ")
            .append("damage_0x08:true\n");

        // 2) Creeper explosion (radius=3.0f) + 0x1C knockback on fresh ground (+12 blocks in Z)
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoExp", 1);
        Protocol29Helpers.moveTo(cli, cli.posX, 4.0D, cli.posZ + 12.0D, true);
        int cx = cli.floorX(), cz = cli.floorZ();
        Protocol29Helpers.awaitChunk(cli, cx + 2, cz);
        Protocol29Packet creep = Protocol29Helpers.spawnEgg(cli, 0, 50, cx + 2, 3, cz);
        int creepEid = creep.intAt(0);
        int markCr = cli.received().size();
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoExp", 0);
        Protocol29Helpers.findOrReadSince(cli, markCr,
            p -> p.id == 0x28 && p.intAt(0) == creepEid && p.strAt(0).contains("16:0=1"),
            10000, "Creeper swell 0x28 16:0=1");
        Protocol29Packet creepExp = awaitExplosionWithKnockback(cli, 3.0f, false);
        verifyExplosionOffsets(creepExp);
        trace.append("creeper_0x3C=radius:3.0 blocks_gt_0:true offsets_valid:true ")
            .append("knockback_0x1C:true\n");
        cli.disconnect("Quitting");
      }
      String sig = "tnt0x3C=r4+blocks+vel+dmg,creeper0x3C=r3+blocks+vel";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static Protocol29Scenario.Outcome weatherTimeAndLightning(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.preSeedThunderFlat = true;
    cfg.ops = new String[] {"Lit0", "Lit1", "Lit2", "Lit3"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "weath", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-weather-time-and-lightning\n");
      try (Protocol29Client c0 = Protocol29Client.connect(srv.port(), 5000);
          Protocol29Client c1 = Protocol29Client.connect(srv.port(), 5000);
          Protocol29Client c2 = Protocol29Client.connect(srv.port(), 5000);
          Protocol29Client c3 = Protocol29Client.connect(srv.port(), 5000)) {
        c0.loginAndSync("Lit0", srv.port(), 0, false);
        c1.loginAndSync("Lit1", srv.port(), 0, false);
        c2.loginAndSync("Lit2", srv.port(), 0, false);
        c3.loginAndSync("Lit3", srv.port(), 0, false);

        // On login to raining world, server sends 0x46 GameState(1, 0)
        c0.findOrRead(p -> p.id == 0x46 && p.intAt(0) == 1, 5000, "Initial rain 0x46(1)");
        // Spread 4 clients 240 blocks apart (<= 512 lightning broadcast radius, 900 active chunks)
        Protocol29Helpers.moveTo(c1, c0.posX + 240.0D, 4.0D, c0.posZ, true);
        Protocol29Helpers.moveTo(c2, c0.posX, 4.0D, c0.posZ + 240.0D, true);
        Protocol29Helpers.moveTo(c3, c0.posX - 240.0D, 4.0D, c0.posZ, true);

        // Poll for genuine untouched-server 0x47 Packet71Weather lightning bolt
        Protocol29Packet bolt = null;
        Protocol29Client[] all = new Protocol29Client[] {c0, c1, c2, c3};
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (bolt == null && System.nanoTime() < deadline) {
          for (Protocol29Client cli : all) {
            try {
              Protocol29Packet p = cli.readNext(30);
              if (p != null && p.id == 0x47 && p.intAt(1) == 1) {
                bolt = p;
                break;
              }
            } catch (java.net.SocketTimeoutException ignored) {
              Protocol29WireWrite.sendFlying(cli.out(), true);
            }
          }
        }
        Protocol29Scenario.require(bolt != null, "did not observe 0x47 lightning bolt in 60s");
        Protocol29Scenario.require(bolt.intAt(1) == 1 && bolt.intAt(3) == 128,
            "unexpected lightning 0x47: type=" + bolt.intAt(1) + " y=" + bolt.intAt(3));
        trace.append("lightning_0x47=type:1 flat_y_fixed:128\n");

        // Rain stop (0x46 reason=2) and rain start (0x46 reason=1) via toggledownfall
        srv.command("toggledownfall");
        c0.readUntil(p -> p.id == 0x46 && p.intAt(0) == 2, 5000, "Rain stop 0x46(2)");
        srv.command("toggledownfall");
        c0.readUntil(p -> p.id == 0x46 && p.intAt(0) == 1, 5000, "Rain start 0x46(1)");
        trace.append("rain_0x46=init:1 stop:2 restart:1\n");

        // UpdateTime 0x04 via time set 14000 and time add 1000
        srv.command("time set 14000");
        Protocol29Packet t1 = c0.readUntil(
            p -> p.id == 0x04 && timeOf(p) >= 14000L && timeOf(p) < 15000L,
            5000, "UpdateTime 0x04 set 14000");
        srv.command("time add 1000");
        Protocol29Packet t2 = c0.readUntil(
            p -> p.id == 0x04 && timeOf(p) >= 15000L, 5000, "UpdateTime 0x04 add 1000");
        Protocol29Scenario.require(timeOf(t2) > timeOf(t1), "time did not advance");
        trace.append("time_0x04=set_14000:ok add_1000:ok\n");

        for (Protocol29Client cli : all) {
          cli.disconnect("Quitting");
        }
      }
      String sig = "lightning0x47=type1:y128,rain0x46=1->2->1,time0x04=set+add";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static Protocol29Scenario.Outcome bedSleepWakeAndInvalid(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.ops = new String[] {"BedObs", "BedAct"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "bed-slp", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-bed-sleep-wake-and-invalid\n");
      try (Protocol29Client obs = Protocol29Client.connect(srv.port(), 5000);
          Protocol29Client act = Protocol29Client.connect(srv.port(), 5000)) {
        obs.loginAndSync("BedObs", srv.port(), 0, false);
        act.loginAndSync("BedAct", srv.port(), 0, false);
        int bx = act.floorX() + 1;
        int bz = act.floorZ();
        Protocol29Helpers.awaitChunk(act, bx, bz);
        Protocol29Helpers.awaitChunk(obs, bx, bz);

        srv.command("time set 14000");
        act.readUntil(p -> p.id == 0x04 && timeOf(p) >= 14000L, 5000, "Night time 0x04");
        Protocol29Packet.ItemSlot bed = Protocol29WireWrite.plainItem(355, 1, 0);
        Protocol29Helpers.giveHotbar(act, 0, bed);
        act.chatFence("BED_READY");
        Protocol29Helpers.placeBlock(act, 0, bed, bx, 3, bz, 1, 26);

        // Right-click bed at night -> 0x11 Packet17Sleep to both self and observer
        Protocol29WireWrite.sendPlace(act.out(), bx, 4, bz, 1, Protocol29Packet.ItemSlot.empty());
        Protocol29Packet selfSleep = act.readUntil(
            p -> p.id == 0x11 && p.intAt(0) == act.entityId && p.intAt(1) == 0,
            5000, "Self Sleep 0x11");
        Protocol29Packet obsSleep = obs.readUntil(
            p -> p.id == 0x11 && p.intAt(0) == act.entityId && p.intAt(1) == 0,
            5000, "Observer Sleep 0x11");
        Protocol29Scenario.require(selfSleep.intAt(3) == 4 && obsSleep.intAt(3) == 4,
            "bed y mismatch");
        trace.append("sleep_0x11=self:inBed0_y4 obs:inBed0_y4\n");

        // Wake via C2S 0x13 state=3 -> 0x12 Animation(3) to self & observer + 0x0D
        Protocol29WireWrite.sendEntityAction(act.out(), act.entityId, 3);
        act.readUntil(p -> p.id == 0x12 && p.intAt(0) == act.entityId && p.intAt(1) == 3,
            5000, "Self Wake Animation 0x12(3)");
        obs.readUntil(p -> p.id == 0x12 && p.intAt(0) == act.entityId && p.intAt(1) == 3,
            5000, "Observer Wake Animation 0x12(3)");
        act.readUntil(p -> p.id == 0x0D, 5000, "Wake teleport 0x0D");
        act.echoPosition(true);
        trace.append("wake_0x13=state:3 anim_0x12:3_both\n");

        // Break bed so spawn chunk becomes invalid, switch to Survival, /kill + 0x09 -> 0x46(0,0)!
        Protocol29WireWrite.sendBlockDig(act.out(), 0, bx, 4, bz, 1);
        act.readUntil(p -> p.id == 0x35 && p.intAt(0) == bx && p.intAt(1) == 4
            && p.intAt(2) == bz && p.intAt(3) == 0, 5000, "Bed broken 0x35");
        Protocol29Helpers.switchGameMode(srv, act, "BedAct", 0);
        Protocol29Helpers.killSurvival(act);
        Protocol29WireExtra.sendRespawn(act.out(), 0, 1, 0, 256, "flat");
        act.readUntil(p -> p.id == 0x46 && p.intAt(0) == 0 && p.intAt(1) == 0,
            5000, "Invalid bed GameState 0x46(0,0)");
        act.readUntil(p -> p.id == 0x09 && p.intAt(0) == 0, 5000, "Respawn 0x09 after invalid bed");
        trace.append("invalid_bed_0x46=reason:0 mode:0 respawn_0x09:dim0\n");

        act.disconnect("Quitting");
        obs.disconnect("Quitting");
      }
      String sig = "sleep0x11=self+obs,wake=0x13+0x12(3),invalidBed=0x46(0)+0x09";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static Protocol29Packet awaitExplosionWithKnockback(Protocol29Client cli,
      float expectRadius, boolean requireDamage) throws Exception {
    Protocol29Packet exp = null;
    boolean sawVel = false;
    boolean sawDmg = !requireDamage;
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
    while ((exp == null || !sawVel || !sawDmg) && System.nanoTime() < deadline) {
      try {
        Protocol29Packet p = cli.readNext(100);
        if (p == null) {
          throw new IllegalStateException("EOF waiting for explosion");
        }
        if (p.id == 0x3C && Math.abs(p.floats[0] - expectRadius) < 0.01f) {
          exp = p;
        } else if (p.id == 0x1C && p.intAt(0) == cli.entityId
            && (p.intAt(1) != 0 || p.intAt(2) != 0 || p.intAt(3) != 0)) {
          sawVel = true;
        } else if (p.id == 0x08 && p.intAt(0) > 0 && p.intAt(0) < 20) {
          sawDmg = true;
        }
      } catch (java.net.SocketTimeoutException ignored) {
        Protocol29WireWrite.sendFlying(cli.out(), true);
      }
    }
    Protocol29Scenario.require(exp != null && sawVel && sawDmg,
        "explosion incomplete r=" + expectRadius + ": exp=" + (exp != null)
            + " vel=" + sawVel + " dmg=" + sawDmg);
    return exp;
  }

  private static void verifyExplosionOffsets(Protocol29Packet exp) {
    int count = exp.intAt(0);
    Protocol29Scenario.require(count > 0 && exp.bytes.length == count * 3,
        "invalid explosion records: count=" + count + " bytes=" + exp.bytes.length);
    for (int i = 0; i < exp.bytes.length; i++) {
      Protocol29Scenario.require(Math.abs(exp.bytes[i]) <= 8,
          "explosion offset out of bounds: " + exp.bytes[i]);
    }
  }

  private static long timeOf(Protocol29Packet pkt) {
    return (((long) pkt.intAt(0)) << 32) | (pkt.intAt(1) & 0xFFFFFFFFL);
  }
}
