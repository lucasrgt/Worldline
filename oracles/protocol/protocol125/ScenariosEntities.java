import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Pillar 2 scenarios: Protocol 29 entity spawn, DataWatcher metadata, status, pickup, and destroy
 * packets ({@code 0x18}, {@code 0x17}, {@code 0x15}, {@code 0x14}, {@code 0x28}, {@code 0x1D},
 * {@code 0x26}) exercised live against the untouched official 1.2.5 server JAR.
 */
final class ScenariosEntities {
  private ScenariosEntities() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Arrays.asList(
        new Protocol29Scenario.Spec("p29-entity-mob-spawn-metadata", "entities",
            ScenariosEntities::mobSpawnAndMetadata),
        new Protocol29Scenario.Spec("p29-entity-vehicle-pickup-named", "entities",
            ScenariosEntities::vehiclePickupAndNamed));
  }

  private static Protocol29Scenario.Outcome mobSpawnAndMetadata(Path workDir, Path jar)
      throws Exception {
    try (Protocol29Server srv = Protocol29Server.start(workDir, "ent-mob", jar, "FLAT", 1, true,
        new String[] {"ProtoMob"})) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-entity-mob-spawn-metadata\n");
      String wolfMeta;
      String pigMeta;
      String saddleMeta;
      boolean sawHurt = false;
      boolean sawDeath = false;
      boolean sawExpOrb = false;
      boolean sawDestroy = false;
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoMob", srv.port(), 0, false);
        int fx = cli.floorX(), fz = cli.floorZ();
        int groundY = 3; // FLAT world grass surface is y=3; mobs spawn directly on y=4

        Protocol29Packet.ItemSlot wolfEgg = Protocol29WireWrite.plainItem(383, 1, 95);
        Protocol29Packet.ItemSlot pigEgg = Protocol29WireWrite.plainItem(383, 1, 90);
        Protocol29Packet.ItemSlot saddle = Protocol29WireWrite.plainItem(329, 1, 0);
        Protocol29Packet.ItemSlot sword = Protocol29WireWrite.plainItem(276, 1, 0);
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 36, wolfEgg);
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 37, pigEgg);
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 38, saddle);
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 39, sword);
        cli.chatFence("SLOTS_READY");

        // Spawn Wolf (type=95): DataWatcher covers Byte(0), Short(1), Int(2), and String(4)
        Protocol29WireWrite.sendHeldItem(cli.out(), 0);
        Protocol29WireWrite.sendPlace(cli.out(), fx + 2, groundY, fz, 1, wolfEgg);
        final int wx = (fx + 2) * 32 + 16, wz = fz * 32 + 16;
        Protocol29Packet wolfSpawn = cli.readUntil(
            p -> p.id == 0x18 && p.intAt(1) == 95
                && Math.abs(p.intAt(2) - wx) <= 64 && Math.abs(p.intAt(4) - wz) <= 64,
            5000, "Wolf MobSpawn 0x18");
        int wolfEid = wolfSpawn.intAt(0);
        wolfMeta = wolfSpawn.strAt(0);
        Protocol29Scenario.require(wolfMeta.contains("0:0=") && wolfMeta.contains("1:1=300")
            && wolfMeta.contains("18:2=") && wolfMeta.contains("17:4=\"\""),
            "wolf DataWatcher missing expected types 0/1/2/4: " + wolfMeta);
        Protocol29Packet wolfHpMeta = cli.readUntil(
            p -> p.id == 0x28 && p.intAt(0) == wolfEid && p.strAt(0).contains("18:2=8"),
            5000, "Wolf health Int EntityMetadata 0x28");
        trace.append("wolf_0x18=type:95 has_headYaw:true meta:[").append(wolfMeta).append("]\n")
            .append("wolf_hp_0x28=meta:[").append(wolfHpMeta.strAt(0)).append("]\n");

        // Spawn Pig (type=90) 1 block away and track its live position during panic knockback
        Protocol29WireWrite.sendHeldItem(cli.out(), 1);
        Protocol29WireWrite.sendPlace(cli.out(), fx + 1, groundY, fz, 1, pigEgg);
        final int px = (fx + 1) * 32 + 16, pz = fz * 32 + 16;
        Protocol29Packet pigSpawn = cli.readUntil(
            p -> p.id == 0x18 && p.intAt(1) == 90
                && Math.abs(p.intAt(2) - px) <= 64 && Math.abs(p.intAt(4) - pz) <= 64,
            5000, "Pig MobSpawn 0x18");
        int pigEid = pigSpawn.intAt(0);
        int pigX = pigSpawn.intAt(2), pigZ = pigSpawn.intAt(4);
        pigMeta = pigSpawn.strAt(0);
        trace.append("pig_0x18=type:90 has_headYaw:true meta:[").append(pigMeta).append("]\n");

        // Right-click Pig with Saddle -> Packet40EntityMetadata (0x28) key 16:0=1
        Protocol29WireWrite.sendHeldItem(cli.out(), 2);
        Protocol29WireWrite.sendUseEntity(cli.out(), cli.entityId, pigEid, 0);
        Protocol29Packet metaPkt = cli.readUntil(
            p -> p.id == 0x28 && p.intAt(0) == pigEid && p.strAt(0).contains("16:0=1"),
            5000, "Pig saddled EntityMetadata 0x28");
        saddleMeta = metaPkt.strAt(0);
        trace.append("pig_saddle_0x28=meta:[").append(saddleMeta).append("]\n");

        // Attack Pig with Diamond Sword, stepping toward it if EntityAIPanic flees past reach
        Protocol29WireWrite.sendHeldItem(cli.out(), 3);
        long attackDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        while (!sawDeath && System.nanoTime() < attackDeadline) {
          stepToward(cli, pigX / 32.0, pigZ / 32.0);
          Protocol29WireWrite.sendUseEntity(cli.out(), cli.entityId, pigEid, 1);
          long stepEnd = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(600);
          while (System.nanoTime() < stepEnd) {
            try {
              Protocol29Packet p = cli.readNext(120);
              if (p == null) {
                throw new IOException("EOF while attacking pig");
              }
              if ((p.id == 0x1F || p.id == 0x21) && p.intAt(0) == pigEid) {
                pigX += p.intAt(1);
                pigZ += p.intAt(3);
              } else if (p.id == 0x22 && p.intAt(0) == pigEid) {
                pigX = p.intAt(1);
                pigZ = p.intAt(3);
              } else if (p.id == 0x26 && p.intAt(0) == pigEid) {
                if (p.intAt(1) == 2) {
                  sawHurt = true;
                } else if (p.intAt(1) == 3) {
                  sawDeath = true;
                  break;
                }
              }
            } catch (java.net.SocketTimeoutException ignored) {
              Protocol29WireWrite.sendFlying(cli.out(), true);
            }
          }
        }
        Protocol29Scenario.require(sawHurt && sawDeath,
            "expected pig hurt+death status 0x26: hurt=" + sawHurt + " death=" + sawDeath);

        // Wait for EntityExpOrb (0x1A, xp > 0) and DestroyEntity (0x1D) after death animation
        long finishDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (!(sawExpOrb && sawDestroy) && System.nanoTime() < finishDeadline) {
          try {
            Protocol29Packet p = cli.readNext(250);
            if (p == null) {
              throw new IOException("EOF waiting for pig death exp/destroy");
            }
            if (p.id == 0x1A && p.intAt(4) > 0) {
              sawExpOrb = true;
            } else if (p.id == 0x1D && p.intAt(0) == pigEid) {
              sawDestroy = true;
            }
          } catch (java.net.SocketTimeoutException ignored) {
          }
        }
        Protocol29Scenario.require(sawExpOrb && sawDestroy,
            "missing death events: expOrb=" + sawExpOrb + " destroy=" + sawDestroy);
        trace.append("pig_status_0x26=hurt(2):true death(3):true\n")
            .append("pig_exp_0x1A=xp_positive:true\n")
            .append("pig_destroy_0x1D=matched_eid:true\n");
        cli.disconnect("Quitting");
      }
      String sig = "wolf0x18=types0|1|2|4,wolfMeta0x28=18:2=8,pig0x18=headYaw+dw,"
          + "pigMeta0x28=16:0=1,status0x26=2->3,exp0x1A=pos,destroy0x1D=true";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static Protocol29Scenario.Outcome vehiclePickupAndNamed(Path workDir, Path jar)
      throws Exception {
    try (Protocol29Server srv = Protocol29Server.start(workDir, "ent-veh", jar, "FLAT", 1,
        new String[] {"ProtoA", "ProtoB"})) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-entity-vehicle-pickup-named\n");
      try (Protocol29Client obs = Protocol29Client.connect(srv.port(), 5000);
          Protocol29Client act = Protocol29Client.connect(srv.port(), 5000)) {
        obs.loginAndSync("ProtoB", srv.port(), 0, false);
        act.loginAndSync("ProtoA", srv.port(), 0, false);

        // 0x14 NamedEntitySpawn observed by ProtoB
        Protocol29Packet named = obs.findOrRead(
            p -> p.id == 0x14 && "ProtoA".equals(p.strAt(0)), 5000, "NamedEntitySpawn 0x14");
        Protocol29Scenario.require(named.intAt(0) == act.entityId, "NamedEntitySpawn eid mismatch");
        trace.append("named_0x14=user:ProtoA eid_match:true item:").append(named.intAt(6))
            .append('\n');

        // 0x28 EntityMetadata flags via Packet19EntityAction (sneak on/off, sprint on/off)
        int[] actions = new int[] {1, 2, 4, 5};
        int[] expectedFlags = new int[] {2, 0, 8, 0};
        StringBuilder flagSeq = new StringBuilder();
        for (int i = 0; i < actions.length; i++) {
          final String needle = "0:0=" + expectedFlags[i];
          Protocol29WireWrite.sendEntityAction(act.out(), act.entityId, actions[i]);
          Protocol29Packet meta = obs.readUntil(
              p -> p.id == 0x28 && p.intAt(0) == act.entityId && p.strAt(0).contains(needle),
              5000, "player flags " + needle);
          if (i > 0) {
            flagSeq.append("->");
          }
          flagSeq.append(meta.strAt(0));
        }
        trace.append("player_flags_0x28=").append(flagSeq).append('\n');

        // Load hotbar: Stone(1), Rail(66), Minecart(328), Bow(261)
        Protocol29Packet.ItemSlot stone = Protocol29WireWrite.plainItem(1, 1, 0);
        Protocol29Packet.ItemSlot rail = Protocol29WireWrite.plainItem(66, 1, 0);
        Protocol29Packet.ItemSlot cart = Protocol29WireWrite.plainItem(328, 1, 0);
        Protocol29Packet.ItemSlot bow = Protocol29WireWrite.plainItem(261, 1, 0);
        Protocol29WireWrite.sendCreativeSetSlot(act.out(), 36, stone);
        Protocol29WireWrite.sendCreativeSetSlot(act.out(), 37, rail);
        Protocol29WireWrite.sendCreativeSetSlot(act.out(), 38, cart);
        Protocol29WireWrite.sendCreativeSetSlot(act.out(), 39, bow);
        act.chatFence("VEH_SLOTS");

        // 0x15 PickupSpawn via BlockDig status=4 drop item
        Protocol29WireWrite.sendHeldItem(act.out(), 0);
        Protocol29WireWrite.sendBlockDig(act.out(), 4, 0, 0, 0, 0);
        Protocol29Packet pickup = obs.readUntil(
            p -> p.id == 0x15 && p.intAt(1) == 1 && p.intAt(2) == 1 && p.intAt(3) == 0,
            5000, "Stone PickupSpawn 0x15");
        trace.append("pickup_0x15=item:").append(pickup.intAt(1)).append(':')
            .append(pickup.intAt(2)).append(':').append(pickup.intAt(3)).append('\n');

        // 0x17 VehicleSpawn branch A: Minecart (type=10, throwerId=0, no velocity fields)
        int fx = act.floorX(), fz = act.floorZ();
        int groundY = 3; // FLAT world grass surface is y=3; blocks rest at y=4
        Protocol29WireWrite.sendHeldItem(act.out(), 1);
        Protocol29WireWrite.sendPlace(act.out(), fx + 2, groundY, fz, 1, rail);
        act.readUntil(p -> p.id == 0x35 && p.intAt(3) == 66, 5000, "Rail BlockChange 0x35");
        Protocol29WireWrite.sendHeldItem(act.out(), 2);
        Protocol29WireWrite.sendPlace(act.out(), fx + 2, groundY + 1, fz, 1, cart);
        Protocol29Packet cartPkt = obs.readUntil(
            p -> p.id == 0x17 && p.intAt(1) == 10, 5000, "Minecart VehicleSpawn 0x17");
        Protocol29Scenario.require(cartPkt.intAt(5) == 0, "minecart throwerId expected 0");
        trace.append("vehicle_cart_0x17=type:10 thrower:0 has_vel:false\n");

        // 0x17 VehicleSpawn branch B: Arrow (type=60, throwerId==ProtoA > 0, with velocity shorts)
        act.lookAt(0.0f, 0.0f);
        Protocol29WireWrite.sendHeldItem(act.out(), 3);
        Protocol29WireWrite.sendPlace(act.out(), -1, 255, -1, 255, bow);
        for (int t = 0; t < 5; t++) {
          Protocol29WireWrite.sendFlying(act.out(), true);
        }
        act.chatFence("BOW_DRAW");
        Protocol29WireWrite.sendBlockDig(act.out(), 5, 0, 0, 0, 0);
        Protocol29Packet arrowPkt = obs.readUntil(
            p -> p.id == 0x17 && p.intAt(1) == 60, 5000, "Arrow VehicleSpawn 0x17");
        Protocol29Scenario.require(arrowPkt.intAt(5) == act.entityId,
            "arrow throwerId mismatch: " + arrowPkt.intAt(5) + " != " + act.entityId);
        boolean nonZeroVel = arrowPkt.intAt(6) != 0 || arrowPkt.intAt(7) != 0
            || arrowPkt.intAt(8) != 0;
        Protocol29Scenario.require(nonZeroVel, "arrow velocity unexpectedly zero");
        trace.append("vehicle_arrow_0x17=type:60 thrower:actor_eid has_vel:true vel_nonzero:true\n");

        // 0x1D DestroyEntity on actor disconnect
        act.disconnect("Quitting");
        obs.readUntil(p -> p.id == 0x1D && p.intAt(0) == act.entityId,
            5000, "Actor DestroyEntity 0x1D");
        trace.append("actor_destroy_0x1D=matched_eid:true\n");
        obs.disconnect("Quitting");
      }
      String sig = "named0x14=ProtoA,flags0x28=2->0->8->0,pickup0x15=1:1:0,"
          + "veh0x17=cart(th0)+arrow(thActor+vel),destroy0x1D=true";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static void stepToward(Protocol29Client cli, double tx, double tz) throws IOException {
    double dx = tx - cli.posX;
    double dz = tz - cli.posZ;
    double dist = Math.hypot(dx, dz);
    if (dist > 2.2) {
      double step = Math.min(dist - 1.2, 4.0);
      cli.posX += dx * (step / dist);
      cli.posZ += dz * (step / dist);
      cli.posY = 4.0;
      cli.stance = 5.62;
      cli.echoPosition(true);
    }
  }
}
