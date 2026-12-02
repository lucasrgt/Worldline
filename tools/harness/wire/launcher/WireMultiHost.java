import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Single-JVM dual-client host for 2-client wire sessions. Loads {@code C1} ({@code WirePlayer1})
 * and {@code C2} ({@code WirePlayer2}) inside two isolated {@link WireLauncher} class loaders so
 * static Mojang client state never collides while keeping total concurrent game JVMs at two
 * (one server + one dual-client host). Drives both clients in fixed {@code C1 -> C2} per-tick
 * lock-step order against {@link WireTickClient}.
 */
public final class WireMultiHost {
  private final WireMultiPeer peer;
  private final List<String> c1State = new ArrayList<>();
  private final List<String> c2State = new ArrayList<>();

  private WireMultiHost(WireMultiPeer.Peer c1, WireMultiPeer.Peer c2, WireTickClient tick) {
    this.peer = new WireMultiPeer(c1, c2, tick);
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 7) {
      throw new IllegalArgumentException(
          "usage: WireMultiHost CLASSPATH SESSION_CLASS HOST PORT STEP_PORT STATE_C1 STATE_C2");
    }
    String cp = arguments[0];
    String sessionClass = arguments[1];
    String host = arguments[2];
    int port = Integer.parseInt(arguments[3]);
    int stepPort = Integer.parseInt(arguments[4]);
    Path stateC1 = Paths.get(arguments[5]).toAbsolutePath().normalize();
    Path stateC2 = Paths.get(arguments[6]).toAbsolutePath().normalize();
    Files.createDirectories(stateC1.getParent());
    Files.createDirectories(stateC2.getParent());

    ClassLoader loader1 = WireMultiPeer.openLoader(cp);
    ClassLoader loader2 = WireMultiPeer.openLoader(cp);
    try (WireTickClient tick = WireTickClient.connect(stepPort)) {
      WireMultiPeer.Peer p1 = new WireMultiPeer.Peer(loader1, sessionClass);
      WireMultiPeer.Peer p2 = new WireMultiPeer.Peer(loader2, sessionClass);
      WireMultiHost hostApp = new WireMultiHost(p1, p2, tick);
      try {
        hostApp.run(host, port);
      } catch (Exception error) {
        hostApp.c1State.add("stage.error " + error.getMessage());
        hostApp.c2State.add("stage.error " + error.getMessage());
        WireMultiPeer.writeLines(stateC1, hostApp.c1State);
        WireMultiPeer.writeLines(stateC2, hostApp.c2State);
        throw error;
      }
      WireMultiPeer.writeLines(stateC1, hostApp.c1State);
      WireMultiPeer.writeLines(stateC2, hostApp.c2State);
    }
    System.exit(0);
  }

  private void run(String host, int port) throws Exception {
    WireMultiPeer.Peer c1 = peer.c1;
    WireMultiPeer.Peer c2 = peer.c2;
    WireTickClient tick = peer.tick;
    // Stage 1: Join C1, then join C2, wait for mutual spawn, tick out C2 60-tick join invuln.
    c1.connect("WirePlayer1", host, port, tick.isLockstep());
    tick.accept(0);
    c1.sendHandshake();
    peer.await("c1-ready", 400, true, false, c1::ready);

    c2.connect("WirePlayer2", host, port, tick.isLockstep());
    peer.c2Connected = true;
    tick.accept(1);
    c2.sendHandshake();
    peer.await("c2-ready+peers", 400, true, true,
        () -> c2.ready() && c1.seesPeer("WirePlayer2") && c2.seesPeer("WirePlayer1"));
    peer.stepBoth(65);
    c1State.add(c1.summary("stage.01_join_see_peer", "WirePlayer2"));
    c2State.add(c2.summary("stage.01_join_see_peer", "WirePlayer1"));

    // Stage 2: Peer movement (C1 walks east, settles; C2 walks west, settles).
    c1.setWalk(-90.0F, true);
    peer.stepBoth(5);
    c1.setWalk(-90.0F, false);
    peer.stepBoth(12);
    c2.setWalk(90.0F, true);
    peer.stepBoth(5);
    c2.setWalk(90.0F, false);
    peer.stepBoth(12);
    c1State.add(c1.summary("stage.02_peer_move", "WirePlayer2"));
    c2State.add(c2.summary("stage.02_peer_move", "WirePlayer1"));

    // Stage 3: PvP hit (C1 equips Stone Sword, hits C2, knockback + hurt settle).
    c1.equipSlot(3);
    peer.stepBoth(3);
    c1.hitPeer("WirePlayer2");
    peer.stepBoth(24);
    if (c2.health() >= 20) {
      throw new IllegalStateException("C2 health did not drop after PvP hit: " + c2.health());
    }
    c1State.add(c1.summary("stage.03_pvp_hit", "WirePlayer2"));
    c2State.add(c2.summary("stage.03_pvp_hit", "WirePlayer1"));

    // Stage 4: Cooperative block dig (C1), pickup + Cobblestone place (C2).
    c1.equipSlot(0);
    peer.stepBoth(3);
    c1.aim(180.0F, 35.0F);
    peer.stepBoth(3);
    c1.setDig(true);
    for (int i = 0; i < 15 && c1.blockAt(8, 70, 6) == 3; i++) {
      peer.stepBoth(1);
    }
    c1.setDig(false);
    peer.stepBoth(1);
    peer.await("dirt-broken", 60, true, true, () -> c1.blockAt(8, 70, 6) == 0 && c1.hasDroppedItem()
        && c2.blockAt(8, 70, 6) == 0 && c2.hasDroppedItem());
    c1.setWalk(0.0F, true);
    peer.stepBoth(6);
    c1.setWalk(0.0F, false);
    peer.stepBoth(12);

    c2.setWalk(180.0F, true);
    for (int i = 0; i < 35 && c2.posZ() > 6.8D; i++) {
      peer.stepBoth(1);
    }
    c2.setWalk(180.0F, false);
    peer.stepBoth(6);
    c2.setWalk(90.0F, true);
    for (int i = 0; i < 40 && c2.posX() > 8.6D; i++) {
      peer.stepBoth(1);
    }
    c2.setWalk(90.0F, false);
    peer.stepBoth(6);
    peer.await("dirt-collected", 40, true, true, () -> c2.countItem(3) >= 1);
    c2.setWalk(-90.0F, true);
    peer.stepBoth(6);
    c2.setWalk(-90.0F, false);
    peer.stepBoth(12);

    c2.equipSlot(1);
    peer.stepBoth(3);
    c2.placeCobble(8, 69, 6, 1);
    peer.await("cobble-placed", 40, true, true, () -> c1.blockAt(8, 70, 6) == 4
        && c2.blockAt(8, 70, 6) == 4 && c2.slotCount(1) == 7);
    peer.stepBoth(2);
    c1State.add(c1.summary("stage.04_block_coop", "WirePlayer2"));
    c2State.add(c2.summary("stage.04_block_coop", "WirePlayer1"));

    // Stage 5: C2 quits as GuiIngameMenu does, its 2 s close timer runs while C1 keeps playing
    // and observes the peer despawn; then C1 quits the same way.
    c1.assertHeadless();
    c2.assertHeadless();
    c2.sendQuit();
    for (int i = 0; i < WireTickClient.CLOSE_TIMER_TICKS; i++) {
      peer.stepOnce(true, false);
    }
    c2.closeTimer();
    peer.await("c2-despawned", 30, true, false, () -> c1.peerGone("WirePlayer2"));
    tick.drop(1);
    peer.c2Connected = false;
    c2State.add("stage.05_logout clean=true headless=true");
    c1State.add("stage.05_logout peerDespawned=true clean=true headless=true");

    c1.sendQuit();
    for (int i = 0; i < WireTickClient.CLOSE_TIMER_TICKS; i++) {
      peer.stepOnce(false, false);
    }
    c1.closeTimer();
    peer.stepOnce(false, false);
    peer.stepOnce(false, false);
    tick.drop(0);
  }
}
