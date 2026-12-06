import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

/**
 * Two-client Protocol 29 entity tracking, motion, velocity, collect, and animation scenario:
 * {@code 0x1F} RelEntityMove, {@code 0x20} EntityLook, {@code 0x21} RelEntityMoveLook,
 * {@code 0x22} EntityTeleport, {@code 0x23} EntityHeadRotation, {@code 0x1C} EntityVelocity,
 * {@code 0x16} Collect, and {@code 0x12} Animation (swing=1, enchantment crit=7).
 */
final class ScenariosMotion {
  private ScenariosMotion() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Collections.singletonList(
        new Protocol29Scenario.Spec("p29-entity-motion-collect-animation", "entities",
            ScenariosMotion::motionCollectAnimation));
  }

  private static Protocol29Scenario.Outcome motionCollectAnimation(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.ops = new String[] {"MotObs", "MotAct"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "ent-mot", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-entity-motion-collect-animation\n");
      try (Protocol29Client obs = Protocol29Client.connect(srv.port(), 5000);
          Protocol29Client act = Protocol29Client.connect(srv.port(), 5000)) {
        obs.loginAndSync("MotObs", srv.port(), 0, false);
        act.loginAndSync("MotAct", srv.port(), 0, false);
        obs.findOrRead(p -> p.id == 0x14 && p.intAt(0) == act.entityId,
            5000, "NamedEntitySpawn MotAct");

        // Align MotAct right beside MotObs cleanly and wait until EntityTrackerEntry actually
        // delivers the alignment move packet to obs so zero position delta leaks into steps 1-2.
        int alignMark = obs.received().size();
        Protocol29Helpers.moveTo(act, obs.posX + 2.0D, 4.0D, obs.posZ, true);
        Protocol29Helpers.findOrReadSince(obs, alignMark,
            p -> (p.id == 0x1F || p.id == 0x21 || p.id == 0x22) && p.intAt(0) == act.entityId,
            5000, "obs align move");
        act.chatFence("ALIGNED");

        // 1) Pure relative move via C2S 0x0B -> observer receives 0x1F RelEntityMove
        act.posX += 1.0D;
        Protocol29WireExtra.sendPosition(act.out(), act.posX, act.posY, act.stance, act.posZ, true);
        obs.readUntil(p -> p.id == 0x1F && p.intAt(0) == act.entityId && p.intAt(1) > 0,
            5000, "RelEntityMove 0x1F");
        trace.append("rel_move_0x1F=dx_pos:true\n");

        // 2) Pure look via C2S 0x0C -> observer receives 0x20 EntityLook + 0x23 EntityHeadRotation
        //    (send 0x0A ticks afterward so EntityPlayerMP.onUpdateEntity copies yaw -> headYaw)
        act.yaw = 135.0f;
        act.pitch = 20.0f;
        Protocol29WireExtra.sendLook(act.out(), act.yaw, act.pitch, true);
        Protocol29Helpers.driveFlying(act, 3, true);
        obs.readUntil(p -> p.id == 0x20 && p.intAt(0) == act.entityId, 5000, "EntityLook 0x20");
        obs.findOrRead(p -> p.id == 0x23 && p.intAt(0) == act.entityId,
            5000, "EntityHeadRotation 0x23");
        trace.append("look_0x20_head_0x23=received:true\n");

        // 3) Combined move+look via C2S 0x0D -> observer receives 0x21 RelEntityMoveLook
        act.posX -= 1.0D;
        act.yaw = 45.0f;
        act.pitch = 0.0f;
        act.echoPosition(true);
        obs.readUntil(p -> p.id == 0x21 && p.intAt(0) == act.entityId && p.intAt(1) < 0,
            5000, "RelEntityMoveLook 0x21");
        trace.append("move_look_0x21=dx_neg:true\n");

        // 4) Large move (> 4 blocks via console /tp) -> observer receives 0x22 EntityTeleport
        Protocol29Helpers.moveTo(act, obs.posX + 10.0D, 4.0D, obs.posZ, true);
        act.chatFence("FAR_FOR_TP");
        srv.command("tp MotAct MotObs");
        act.readUntil(p -> p.id == 0x0D, 5000, "MotAct tp 0x0D");
        act.echoPosition(true);
        obs.readUntil(p -> p.id == 0x22 && p.intAt(0) == act.entityId,
            5000, "EntityTeleport 0x22");
        trace.append("teleport_0x22=received:true\n");

        // 5) Swing animation C2S 0x12(1) -> observer receives S2C 0x12(1)
        Protocol29WireExtra.sendAnimation(act.out(), act.entityId, 1);
        obs.readUntil(p -> p.id == 0x12 && p.intAt(0) == act.entityId && p.intAt(1) == 1,
            5000, "Swing Animation 0x12(1)");
        trace.append("swing_0x12=anim:1\n");

        // 6) Collect 0x16: MotObs looks straight down and drops Dirt (3); MotAct tracks item
        //    position and waits past the 40-tick pickup delay -> observer gets 0x16 Collect
        obs.lookAt(0.0f, 89.0f);
        Protocol29Packet.ItemSlot dirt = Protocol29WireWrite.plainItem(3, 1, 0);
        Protocol29Helpers.giveHotbar(obs, 0, dirt);
        obs.chatFence("DROP_PREP");
        Protocol29WireWrite.sendHeldItem(obs.out(), 0);
        Protocol29WireWrite.sendBlockDig(obs.out(), 4, 0, 0, 0, 0);
        Protocol29Packet drop = obs.readUntil(
            p -> p.id == 0x15 && p.intAt(1) == 3, 5000, "Dirt PickupSpawn 0x15");
        int dropEid = drop.intAt(0);
        int dx = drop.intAt(4), dz = drop.intAt(6);
        boolean collected = false;
        long colEnd = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
        while (!collected && System.nanoTime() < colEnd) {
          Protocol29Helpers.moveTo(act, dx / 32.0D, 4.0D, dz / 32.0D, true);
          Protocol29WireWrite.sendFlying(act.out(), true);
          try {
            Protocol29Packet p = obs.readNext(80);
            if (p == null) {
              throw new IllegalStateException("EOF waiting for Collect 0x16");
            }
            if ((p.id == 0x1F || p.id == 0x21) && p.intAt(0) == dropEid) {
              dx += p.intAt(1);
              dz += p.intAt(3);
            } else if (p.id == 0x22 && p.intAt(0) == dropEid) {
              dx = p.intAt(1);
              dz = p.intAt(3);
            } else if (p.id == 0x16 && p.intAt(0) == dropEid && p.intAt(1) == act.entityId) {
              collected = true;
            }
          } catch (java.net.SocketTimeoutException ignored) {
            Protocol29WireWrite.sendFlying(obs.out(), true);
          }
        }
        Protocol29Scenario.require(collected, "did not observe Collect 0x16");
        trace.append("collect_0x16=collector:act_eid item:3\n");

        // 7) Enchantment crit 0x12(7) + EntityVelocity 0x1C knockback in PvP survival
        Protocol29Packet.ItemSlot enchSword = Protocol29WireWrite.enchantedItem(276, 1, 0, 16, 5);
        Protocol29Helpers.giveHotbar(act, 0, enchSword);
        act.chatFence("PVP_READY");
        Protocol29Helpers.switchGameMode(srv, obs, "MotObs", 0);
        Protocol29Helpers.switchGameMode(srv, act, "MotAct", 0);
        // Wait past 60-tick login spawn invulnerability by polling attack until velocity arrives
        Protocol29Helpers.moveTo(act, obs.posX + 1.5D, 4.0D, obs.posZ, true);
        Protocol29WireWrite.sendHeldItem(act.out(), 0);
        boolean sawVel = false;
        boolean sawEnchCrit = false;
        long end = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
        while (!(sawVel && sawEnchCrit) && System.nanoTime() < end) {
          Protocol29WireWrite.sendUseEntity(act.out(), act.entityId, obs.entityId, 1);
          long stepEnd = System.nanoTime()
              + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(350);
          while (System.nanoTime() < stepEnd) {
            try {
              Protocol29Packet p = obs.readNext(80);
              if (p == null) {
                throw new IllegalStateException("EOF in PvP wait");
              }
              if (p.id == 0x1C && p.intAt(0) == obs.entityId
                  && (p.intAt(1) != 0 || p.intAt(2) != 0 || p.intAt(3) != 0)) {
                sawVel = true;
              } else if (p.id == 0x12 && p.intAt(0) == obs.entityId && p.intAt(1) == 7) {
                sawEnchCrit = true;
              }
            } catch (java.net.SocketTimeoutException ignored) {
              Protocol29WireWrite.sendFlying(obs.out(), true);
              Protocol29WireWrite.sendFlying(act.out(), true);
            }
          }
        }
        Protocol29Scenario.require(sawVel && sawEnchCrit,
            "PvP knockback/crit missing: vel=" + sawVel + " enchCrit=" + sawEnchCrit);
        trace.append("pvp_knockback=vel_0x1C:nonzero ench_crit_0x12:anim7\n");

        act.disconnect("Quitting");
        obs.disconnect("Quitting");
      }
      String sig = "motion=0x1F|0x20|0x21|0x22|0x23,anim=1+7,collect=0x16,vel=0x1C";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }
}
