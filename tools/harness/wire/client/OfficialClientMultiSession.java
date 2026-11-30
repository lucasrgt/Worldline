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
 * Deterministic 5-stage 2-client Beta 1.7.3 multiplayer session coordinated via barrier files so
 * both official clients observe {@code 0x14 NamedEntitySpawn}, peer movement ({@code 0x1F/0x21}),
 * PvP hit/hurt ({@code 0x07/0x12/0x26/0x08/0x1C}), and cooperative block break/pickup/place
 * ({@code 0x0E/0x35/0x15/0x16/0x0F}).
 */
final class OfficialClientMultiSession {
  private final OfficialClientStubs.HeadlessMinecraft mc;
  private final nb net;
  private final OfficialClientOps ops;
  private final Path syncDir;
  private final boolean isC1;
  private final String peerName;
  private final List<String> state = new ArrayList<>();

  OfficialClientMultiSession(OfficialClientStubs.HeadlessMinecraft mc, nb net,
      Path syncDir, String role) {
    this.mc = mc;
    this.net = net;
    this.ops = new OfficialClientOps(mc, net);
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
    net.b(new mp(mc.k.b));
    ops.await("login+pose", 200, () -> mc.f != null && mc.h != null && mc.r == null);
    ops.await("overworld-chunks-49", 400, () -> ops.chunksLoaded(0, 0, 3) >= 49);
    ops.await("initial-inventory", 80, () -> ops.slot(0) != null && ops.slot(0).c == 284);
    if (isC1) {
      signal("c1.ready");
    } else {
      // Tick out vanilla EntityPlayerMP 60-tick post-join invulnerability while stationary (only 0x0A).
      ops.tick(65);
    }
    ops.awaitNet("peer-spawn", 1200, () -> ops.findPeer(peerName) != null);
    gs peer = ops.findPeer(peerName);
    record("stage.01_join_see_peer", "pos=" + ops.posStr() + " peer=" + peer.l
        + " peerPos=" + entPos(peer) + " health=" + mc.h.Y);
    barrier("b1");
  }

  private void stagePeerMove() throws Exception {
    if (isC1) {
      ops.walkCardinal(-90.0F, 5);
      signal("m1.done");
      ops.awaitNet("m2-done", 1200,
          () -> exists("m2.done") && ops.findPeer(peerName).bJ < 339);
      BoundedSleep.millis(150);
      net.a();
    } else {
      ops.awaitNet("m1-done", 1200,
          () -> exists("m1.done") && ops.findPeer(peerName).bJ > 270);
      BoundedSleep.millis(150);
      net.a();
      ops.walkCardinal(90.0F, 5);
      signal("m2.done");
    }
    gs peer = ops.findPeer(peerName);
    record("stage.02_peer_move", "pos=" + ops.posStr() + " peerPos=" + entPos(peer));
    barrier("b2");
  }

  private void stagePvpHit() throws Exception {
    if (isC1) {
      mc.h.c.c = 3;
      ops.tick(3);
      gs peer = ops.findPeer(peerName);
      mc.h.J();
      mc.c.b(mc.h, peer);
      ops.tick(2);
      signal("pvp.hit");
      ops.awaitNet("pvp-settled", 1200, () -> exists("pvp.settled"));
      BoundedSleep.millis(150);
      net.a();
      record("stage.03_pvp_hit", "swordDmg=" + ops.slot(3).i()
          + " peerPos=" + entPos(ops.findPeer(peerName)));
    } else {
      ops.awaitNet("pvp-hurt-status", 1200,
          () -> exists("pvp.hit") && mc.h.aa > 0 && mc.h.aQ > 0.1D);
      ops.tick(18);
      ops.awaitNet("pvp-health-drop", 200, () -> mc.h.Y < 20);
      signal("pvp.settled");
      record("stage.03_pvp_hit", "health=" + mc.h.Y + " pos=" + ops.posStr());
    }
    barrier("b3");
  }

  private void stageBlockCoop() throws Exception {
    if (isC1) {
      mc.N = true;
      mc.h.c.c = 0;
      ops.tick(3);
      mc.h.aS = 180.0F;
      mc.h.aT = 35.0F;
      ops.tick(3);
      Mouse.worldlinePush(0, true, 0, 0, 0);
      for (int i = 0; i < 15 && mc.f.a(8, 70, 6) == 3; i++) {
        ops.tick(1);
      }
      Mouse.worldlinePush(0, false, 0, 0, 0);
      ops.tick(1);
      ops.awaitNet("dirt-broken", 300, () -> mc.f.a(8, 70, 6) == 0 && ops.hasDroppedItem());
      ops.walkCardinal(0.0F, 6);
      signal("dirt.dug");
      ops.awaitNet("cobble-seen", 1200, () -> exists("cobble.placed") && mc.f.a(8, 70, 6) == 4);
      BoundedSleep.millis(150);
      net.a();
      record("stage.04_block_coop", "block_8_70_6=" + mc.f.a(8, 70, 6)
          + " shovelDmg=" + ops.slot(0).i());
    } else {
      ops.awaitNet("dirt-dug-seen", 1200,
          () -> exists("dirt.dug") && mc.f.a(8, 70, 6) == 0 && ops.hasDroppedItem());
      ops.walkToZMin(6.6D, 180.0F, 35);
      ops.walkToX(8.6D, 90.0F, 40);
      ops.awaitNet("dirt-collected", 400, () -> ops.countItem(3) >= 1);
      ops.walkCardinal(-90.0F, 6);
      mc.h.c.c = 1;
      ops.tick(3);
      mc.h.J();
      mc.c.a(mc.h, mc.f, ops.slot(1), 8, 69, 6, 1);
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
      throw new IllegalStateException("LWJGL display became created during multi-client session");
    }
    if (!isC1) {
      mc.f.q();
      BoundedSleep.millis(120);
      net.b();
      signal("c2.left");
      record("stage.05_logout", "clean=true headless=true");
    } else {
      ops.awaitNet("c2-despawned", 600,
          () -> exists("c2.left")
              && (ops.findPeer(peerName) == null || ops.findPeer(peerName).be));
      mc.f.q();
      BoundedSleep.millis(120);
      net.b();
      record("stage.05_logout", "peerDespawned=true clean=true headless=true");
    }
  }

  private void barrier(String name) throws Exception {
    signal(name + (isC1 ? ".c1" : ".c2"));
    String other = name + (isC1 ? ".c2" : ".c1");
    ops.awaitNet("barrier-" + name, 1200, () -> exists(other));
    BoundedSleep.millis(100);
    net.a();
  }

  private void signal(String name) throws IOException {
    Files.writeString(syncDir.resolve(name), "ok\n", StandardCharsets.UTF_8);
  }

  private boolean exists(String name) {
    return Files.isRegularFile(syncDir.resolve(name));
  }

  private static String entPos(gs e) {
    return String.format(Locale.ROOT, "(%.2f,%.2f,%.2f)",
        e.bJ / 32.0D, e.bK / 32.0D, e.bL / 32.0D);
  }

  List<String> snapshot() {
    return List.copyOf(state);
  }

  private void record(String key, String value) {
    state.add(key + " " + value);
  }
}
