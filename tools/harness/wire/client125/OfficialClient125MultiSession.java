import java.lang.reflect.Field;
import java.util.Locale;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * Isolated Minecraft 1.2.5 client peer controlled tick-by-tick by {@code WireMultiHost} inside a
 * dedicated {@code WireLauncher} class loader for deterministic 2-client sessions.
 */
public final class OfficialClient125MultiSession {
  private final OfficialClient125Stubs.HeadlessMinecraft mc;
  private final adl net;
  private final OfficialClient125Ops ops;
  private final WireNetCounter counter;
  private final String host;
  private final int port;
  private final boolean isC1;

  private OfficialClient125MultiSession(OfficialClient125Stubs.HeadlessMinecraft mc, adl net,
      WireNetCounter counter, String host, int port, boolean isC1) {
    this.mc = mc;
    this.net = net;
    this.ops = new OfficialClient125Ops(mc, net);
    this.counter = counter;
    this.host = host;
    this.port = port;
    this.isC1 = isC1;
  }

  public static OfficialClient125MultiSession open(String username, String host, int port)
      throws Exception {
    WireRandom.seedMathRandom();
    OfficialClient125Stubs.HeadlessMinecraft mc = OfficialClient125Stubs.createClient(username);
    adl net = new adl(mc, host, port);
    Field nmField = adl.class.getDeclaredField("g");
    nmField.setAccessible(true);
    WireNetCounter counter = WireNetCounter.attach(nmField.get(net));
    return new OfficialClient125MultiSession(mc, net, counter, host, port,
        "WirePlayer1".equals(username));
  }

  public void sendHandshake() {
    net.c(new jf(mc.k.b, host, port));
  }

  public void tickOne() {
    if (mc.f == null || (mc.h != null && mc.s == null
        && mc.f.a((int) Math.floor(mc.h.o), 0, (int) Math.floor(mc.h.q)) == 0)) {
      net.b();
    } else {
      mc.k();
    }
  }

  public long flushSent() {
    counter.awaitSendDrained(15_000);
    return counter.sentCount();
  }

  public void receiveAndDrain(long expectedS2c) {
    if (expectedS2c >= 0) {
      counter.awaitRead(expectedS2c, 30_000);
    }
    net.b();
    for (int i = 0; i < 64 && counter.hasQueuedReads() && !counter.isTerminated(); i++) {
      net.b();
    }
  }

  public boolean ready() {
    return mc.f != null && mc.h != null && mc.s == null
        && ops.chunksLoaded(0, 0, 3) >= 49
        && ops.slot(0) != null && ops.slot(0).c == 284;
  }

  public boolean seesPeer(String peerName) {
    return ops.findPeer(peerName) != null;
  }

  public boolean peerGone(String peerName) {
    yw peer = ops.findPeer(peerName);
    return peer == null || peer.G;
  }

  public void setWalk(float yaw, boolean forward) {
    mc.h.u = yaw;
    mc.h.v = 0.0F;
    Keyboard.worldlinePush(mc.A.n.d, forward, (char) 0);
  }

  public void aim(float yaw, float pitch) {
    mc.h.u = yaw;
    mc.h.v = pitch;
  }

  public void equipSlot(int slot) {
    mc.h.ap.c = slot;
  }

  public void hitPeer(String peerName) {
    yw peer = ops.findPeer(peerName);
    if (peer == null) {
      throw new IllegalStateException("peer missing before 1.2.5 PvP hit: " + peerName);
    }
    mc.h.ax();
    mc.c.b(mc.h, peer);
  }

  public int health() {
    return mc.h.bx;
  }

  public void setDig(boolean active) {
    mc.R = true;
    Mouse.worldlinePush(0, active, 0, 0, 0);
  }

  public int blockAt(int x, int y, int z) {
    return mc.f.a(x, y, z);
  }

  public boolean hasDroppedItem() {
    return ops.hasDroppedItem();
  }

  public double posX() {
    return mc.h.o;
  }

  public double posZ() {
    return mc.h.q;
  }

  public int countItem(int itemId) {
    return ops.countItem(itemId);
  }

  public int slotCount(int slot) {
    aan s = ops.slot(slot);
    return s == null ? 0 : s.a;
  }

  public void placeCobble(int x, int y, int z, int face) {
    mc.h.ax();
    // Pass stack copy so Packet15Place serializes pre-place count (avoids vanilla live-ref race).
    mc.c.a(mc.h, mc.f, ops.slot(1).k(), x, y, z, face);
  }

  public void assertHeadless() {
    if (Display.isCreated()) {
      throw new IllegalStateException("LWJGL display became created during 1.2.5 multi session");
    }
  }

  public void sendQuit() {
    mc.f.g();
  }

  public void closeNet() {
    net.c();
  }

  public String summary(String stage, String peerName) {
    yw peer = ops.findPeer(peerName);
    if ("stage.01_join_see_peer".equals(stage)) {
      return stage + " pos=" + ops.posStr() + " peer=" + peer.aA
          + " peerPos=" + entPos(peer) + " health=" + mc.h.bx + " food=" + mc.h.as.a();
    }
    if ("stage.02_peer_move".equals(stage)) {
      return stage + " pos=" + ops.posStr() + " peerPos=" + entPos(peer);
    }
    if ("stage.03_pvp_hit".equals(stage)) {
      return isC1
          ? stage + " swordDmg=" + ops.slot(3).i() + " peerPos=" + entPos(peer)
          : stage + " health=" + mc.h.bx + " pos=" + ops.posStr();
    }
    if ("stage.04_block_coop".equals(stage)) {
      return isC1
          ? stage + " block_8_70_6=" + mc.f.a(8, 70, 6) + " shovelDmg=" + ops.slot(0).i()
          : stage + " block_8_70_6=" + mc.f.a(8, 70, 6)
              + " dirtCount=" + ops.countItem(3) + " cobbleLeft=" + ops.slot(1).a;
    }
    throw new IllegalArgumentException("unknown 1.2.5 multi stage: " + stage);
  }

  private static String entPos(yw e) {
    return String.format(Locale.ROOT, "(%.2f,%.2f,%.2f)",
        e.ah / 32.0D, e.ai / 32.0D, e.aj / 32.0D);
  }
}
