import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * Deterministic 5-stage 2-client Minecraft 1.2.5 multiplayer session coordinated via barrier files
 * so both official clients observe {@code 0x14 NamedEntitySpawn}, peer movement and head look
 * ({@code 0x1F/0x20/0x21/0x23}), PvP hit/hurt ({@code 0x07/0x12/0x26/0x08/0x1C}), cooperative
 * block break/pickup/place ({@code 0x0E/0x35/0x15/0x16/0x0F}), and {@code 0xC9 PlayerInfo}.
 */
final class OfficialClient125MultiSession {
  private final OfficialClient125Stubs.HeadlessMinecraft mc;
  private final adl net;
  private final OfficialClient125Ops ops;
  private final String host;
  private final int port;
  private final Path syncDir;
  private final boolean isC1;
  private final String peerName;
  private final List<String> state = new ArrayList<>();

  OfficialClient125MultiSession(OfficialClient125Stubs.HeadlessMinecraft mc, adl net,
      String host, int port, Path syncDir, String role) {
    this.mc = mc;
    this.net = net;
    this.ops = new OfficialClient125Ops(mc, net);
    this.host = host;
    this.port = port;
    this.syncDir = syncDir;
    this.isC1 = "C1".equals(role);
    this.peerName = isC1 ? "WirePlayer2" : "WirePlayer1";
  }

  List<String> execute() throws Exception {
    stageJoinAndSeePeer();
    stagePeerMove();
    stagePvpHit();
    stageBlockCoop();
    stageLogout();
    return List.copyOf(state);
  }

  private void stageJoinAndSeePeer() throws Exception {
    net.c(new jf(mc.k.b, host, port));
    ops.await("login+pose", 200, () -> mc.f != null && mc.h != null && mc.s == null);
    ops.await("overworld-chunks-49", 400, () -> ops.chunksLoaded(0, 0, 3) >= 49);
    ops.await("initial-inventory", 80, () -> ops.slot(0) != null && ops.slot(0).c == 284);
    if (isC1) {
      signal("c1.ready");
    } else {
      // Tick out vanilla EntityPlayerMP 60-tick post-join invulnerability while stationary (only 0x0A).
      ops.tick(65);
    }
    ops.awaitNet("peer-spawn", 1200, () -> ops.findPeer(peerName) != null);
    yw peer = ops.findPeer(peerName);
    record("stage.01_join_see_peer", "pos=" + ops.posStr() + " peer=" + peer.aA
        + " peerPos=" + entPos(peer) + " health=" + mc.h.bx + " food=" + mc.h.as.a());
    barrier("b1");
  }

  private void stagePeerMove() throws Exception {
    if (isC1) {
      ops.walkCardinal(-90.0F, 5);
      ops.tick(6);
      signal("m1.done");
      ops.awaitNet("m2-done", 1200,
          () -> exists("m2.done") && ops.findPeer(peerName).ah < 339);
      BoundedSleep.millis(200);
      net.b();
    } else {
      ops.awaitNet("m1-done", 1200,
          () -> exists("m1.done") && ops.findPeer(peerName).ah > 270);
      BoundedSleep.millis(200);
      net.b();
      ops.walkCardinal(90.0F, 5);
      ops.tick(6);
      signal("m2.done");
    }
    yw peer = ops.findPeer(peerName);
    record("stage.02_peer_move", "pos=" + ops.posStr() + " peerPos=" + entPos(peer));
    barrier("b2");
  }

  private void stagePvpHit() throws Exception {
    if (isC1) {
      mc.h.ap.c = 3;
      ops.tick(3);
      yw peer = ops.findPeer(peerName);
      mc.h.ax();
      mc.c.b(mc.h, peer);
      ops.tick(2);
      signal("pvp.hit");
      ops.awaitNet("pvp-settled", 1200, () -> exists("pvp.settled"));
      BoundedSleep.millis(200);
      net.b();
      record("stage.03_pvp_hit", "swordDmg=" + ops.slot(3).i()
          + " peerPos=" + entPos(ops.findPeer(peerName)));
    } else {
      ops.awaitNet("pvp-hurt-status", 1200,
          () -> exists("pvp.hit") && mc.h.bA > 0 && mc.h.s > 0.1D);
      ops.tick(24);
      ops.awaitNet("pvp-health-drop", 200, () -> mc.h.bx < 20);
      signal("pvp.settled");
      record("stage.03_pvp_hit", "health=" + mc.h.bx + " pos=" + ops.posStr());
    }
    barrier("b3");
  }

  private void stageBlockCoop() throws Exception {
    if (isC1) {
      mc.R = true;
      mc.h.ap.c = 0;
      ops.tick(3);
      mc.h.u = 180.0F;
      mc.h.v = 35.0F;
      ops.tick(3);
      Mouse.worldlinePush(0, true, 0, 0, 0);
      for (int i = 0; i < 15 && mc.f.a(8, 70, 6) == 3; i++) {
        ops.tick(1);
      }
      Mouse.worldlinePush(0, false, 0, 0, 0);
      ops.tick(1);
      ops.awaitNet("dirt-broken", 300, () -> mc.f.a(8, 70, 6) == 0 && ops.hasDroppedItem());
      ops.walkCardinal(0.0F, 6);
      ops.tick(6);
      signal("dirt.dug");
      ops.awaitNet("cobble-seen", 1200, () -> exists("cobble.placed") && mc.f.a(8, 70, 6) == 4);
      BoundedSleep.millis(200);
      net.b();
      record("stage.04_block_coop", "block_8_70_6=" + mc.f.a(8, 70, 6)
          + " shovelDmg=" + ops.slot(0).i());
    } else {
      ops.awaitNet("dirt-dug-seen", 1200,
          () -> exists("dirt.dug") && mc.f.a(8, 70, 6) == 0 && ops.hasDroppedItem());
      BoundedSleep.millis(200);
      net.b();
      ops.walkUntil(180.0F, 35, () -> mc.h.q <= 7.0D);
      ops.walkUntil(90.0F, 40, () -> mc.h.o <= 8.6D);
      ops.awaitNet("dirt-collected", 400, () -> ops.countItem(3) >= 1);
      ops.walkCardinal(-90.0F, 6);
      ops.tick(6);
      mc.h.ap.c = 1;
      ops.tick(3);
      mc.h.ax();
      // Pass stack copy so Packet15Place always serializes pre-place count (avoids vanilla live-ref race).
      mc.c.a(mc.h, mc.f, ops.slot(1).k(), 8, 69, 6, 1);
      ops.awaitNet("cobble-placed", 300, () -> mc.f.a(8, 70, 6) == 4);
      ops.awaitNet("cobble-dec", 200, () -> ops.slot(1) != null && ops.slot(1).a == 7);
      signal("cobble.placed");
      record("stage.04_block_coop", "block_8_70_6=" + mc.f.a(8, 70, 6)
          + " dirtCount=" + ops.countItem(3) + " cobbleLeft=" + ops.slot(1).a);
    }
    barrier("b4");
  }

  private void stageLogout() throws Exception {
    if (Display.isCreated()) {
      throw new IllegalStateException("LWJGL display became created during 1.2.5 multi-client session");
    }
    if (!isC1) {
      mc.f.g();
      BoundedSleep.millis(120);
      net.c();
      signal("c2.left");
      record("stage.05_logout", "clean=true headless=true");
    } else {
      ops.awaitNet("c2-despawned", 600,
          () -> exists("c2.left")
              && (ops.findPeer(peerName) == null || ops.findPeer(peerName).G));
      mc.f.g();
      BoundedSleep.millis(120);
      net.c();
      record("stage.05_logout", "peerDespawned=true clean=true headless=true");
    }
  }

  private void barrier(String name) throws Exception {
    signal(name + (isC1 ? ".c1" : ".c2"));
    String other = name + (isC1 ? ".c2" : ".c1");
    ops.awaitNet("barrier-" + name, 1200, () -> exists(other));
    BoundedSleep.millis(100);
    net.b();
  }

  private void signal(String name) throws IOException {
    Files.writeString(syncDir.resolve(name), "ok\n", StandardCharsets.UTF_8);
  }

  private boolean exists(String name) {
    return Files.isRegularFile(syncDir.resolve(name));
  }

  private static String entPos(yw e) {
    return String.format(Locale.ROOT, "(%d,%d,%d)", e.ah >> 5, e.ai >> 5, e.aj >> 5);
  }

  List<String> snapshot() {
    return List.copyOf(state);
  }

  private void record(String key, String value) {
    state.add(key + " " + value);
  }
}
