import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Dual-client host for rare multi-client packet sessions (Protocol 14 and Protocol 29):
 * {@code C2S 0x6A} transaction rejection/ack via concurrent chest click, {@code S2C 0x65}
 * server-forced close when the chest is broken, {@code S2C 0x05} armor slots 1..4,
 * {@code S2C 0x28} sneak metadata, {@code S2C 0x22} {@code /tp} teleport, and {@code S2C 0xFF}
 * {@code /kick}. Compiled at {@code --release 8}.
 */
public final class WireMultiRareHost {
  private final WireMultiPeer peer;
  private final List<String> c1State = new ArrayList<>();
  private final List<String> c2State = new ArrayList<>();

  private WireMultiRareHost(WireMultiPeer.Peer c1, WireMultiPeer.Peer c2, WireTickClient tick) {
    this.peer = new WireMultiPeer(c1, c2, tick);
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 7) {
      throw new IllegalArgumentException(
          "usage: WireMultiRareHost CLASSPATH SESSION_CLASS HOST PORT STEP_PORT STATE_C1 STATE_C2");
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
      WireMultiRareHost app = new WireMultiRareHost(p1, p2, tick);
      try {
        app.run(host, port);
      } catch (Exception error) {
        app.c1State.add("stage.error " + error.getMessage());
        app.c2State.add("stage.error " + error.getMessage());
        WireMultiPeer.writeLines(stateC1, app.c1State);
        WireMultiPeer.writeLines(stateC2, app.c2State);
        throw error;
      }
      WireMultiPeer.writeLines(stateC1, app.c1State);
      WireMultiPeer.writeLines(stateC2, app.c2State);
    }
    System.exit(0);
  }

  private void run(String host, int port) throws Exception {
    WireMultiPeer.Peer c1 = peer.c1;
    WireMultiPeer.Peer c2 = peer.c2;
    WireTickClient tick = peer.tick;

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
    peer.stepBoth(6);
    c1State.add(c1.rareSummary("stage.r01_join", "WirePlayer2"));
    c2State.add(c2.rareSummary("stage.r01_join", "WirePlayer1"));

    // Concurrent Chest click: C1 takes slot 0 while C2 expects slot 0 full -> S2C+C2S 0x6A
    c1.clickBlock(1, 9, 70, 6, 1);
    peer.await("c1-chest", 80, true, true, () -> c1.windowId() != 0);
    c2.clickBlock(1, 9, 70, 6, 1);
    peer.await("c2-chest", 80, true, true, () -> c2.windowId() != 0);
    int wid1 = c1.windowId();
    int wid2 = c2.windowId();
    peer.stepBoth(4);
    c1.clickSlot(wid1, 0, 0);
    c2.clickSlot(wid2, 0, 0);
    peer.stepBoth(4);
    c1.clickSlot(wid1, 0, 0);
    peer.stepBoth(2);
    c1.closeContainer();
    peer.await("c1-closed", 60, true, true, () -> c1.windowId() == 0);
    c1State.add(c1.rareSummary("stage.r02_transaction", "WirePlayer2"));
    c2State.add(c2.rareSummary("stage.r02_transaction", "WirePlayer1"));

    // C1 digs Chest while C2 keeps it open -> server sends S2C 0x65 CloseWindow to C2
    c1.equipSlot(0);
    c1.setWalk(-90.0F, true);
    for (int i = 0; i < 40 && c1.posX() < 9.1D; i++) {
      peer.stepBoth(1);
    }
    c1.setWalk(-90.0F, false);
    peer.stepBoth(4);
    c1.aim(180.0F, 35.0F);
    peer.stepBoth(2);
    c1.setDig(true);
    for (int i = 0; i < 100 && c1.blockAt(9, 70, 6) == 54; i++) {
      peer.stepBoth(1);
    }
    c1.setDig(false);
    peer.await("c2-forced-close", 80, true, true, () -> c2.windowId() == 0 && !c2.screenOpen());
    c1State.add(c1.rareSummary("stage.r03_forced_close", "WirePlayer2"));
    c2State.add(c2.rareSummary("stage.r03_forced_close", "WirePlayer1"));

    // C2 equips armor slots 1..4 (S2C 0x05), sneaks (S2C 0x28), walks >=6m & gets /tp (S2C 0x22)
    for (int i = 0; i < 4; i++) {
      c2.clickSlot(0, 38 + i, 0);
      peer.stepBoth(1);
      c2.clickSlot(0, 5 + i, 0);
      peer.stepBoth(1);
    }
    c2.setSneak(true);
    peer.stepBoth(3);
    c2.setSneak(false);
    peer.stepBoth(3);
    c2.setWalk(-90.0F, true);
    for (int i = 0; i < 60 && c2.posX() < 16.0D; i++) {
      peer.stepBoth(1);
    }
    c2.setWalk(-90.0F, false);
    peer.stepBoth(4);
    c1.chat("/tp WirePlayer2 WirePlayer1");
    peer.await("c2-teleported", 60, true, true, () -> c2.posX() < 12.0D);
    peer.stepBoth(4);
    c1State.add(c1.rareSummary("stage.r04_armor_sneak_tp", "WirePlayer2"));
    c2State.add(c2.rareSummary("stage.r04_armor_sneak_tp", "WirePlayer1"));

    // C1 kicks C2 -> server sends S2C 0xFF KickDisconnect to C2
    c1.assertHeadless();
    c2.assertHeadless();
    c1.chat("/kick WirePlayer2");
    peer.await("c2-kicked-peer", 60, true, true, () -> c1.peerGone("WirePlayer2"));
    tick.drop(1);
    peer.c2Connected = false;
    c2State.add("stage.r05_kick kicked=true headless=true");
    c1State.add("stage.r05_kick peerKicked=true clean=true headless=true");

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
