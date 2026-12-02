import java.lang.reflect.Field;
import java.util.Locale;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * Isolated Beta 1.7.3 client peer controlled tick-by-tick by {@code WireMultiHost} inside a
 * dedicated {@code WireLauncher} class loader for deterministic 2-client sessions.
 */
public final class OfficialClientMultiSession {
  private final OfficialClientStubs.HeadlessMinecraft mc;
  private final nb net;
  private final OfficialClientOps ops;
  private final WireNetCounter counter;
  private final boolean isC1;

  private OfficialClientMultiSession(OfficialClientStubs.HeadlessMinecraft mc, nb net,
      WireNetCounter counter, boolean isC1) {
    this.mc = mc;
    this.net = net;
    this.ops = new OfficialClientOps(mc, net, counter, WireTickClient.realtime());
    this.counter = counter;
    this.isC1 = isC1;
  }

  public static OfficialClientMultiSession open(String username, String host, int port,
      boolean lockstep)
      throws Exception {
    WireRandom.seedMathRandom();
    OfficialClientStubs.HeadlessMinecraft mc = OfficialClientStubs.createClient(username);
    nb net = new nb(mc, host, port);
    Field nmField = nb.class.getDeclaredField("e");
    nmField.setAccessible(true);
    WireNetCounter counter = lockstep
        ? WireNetCounter.attach(nmField.get(net)) : WireNetCounter.observe(nmField.get(net));
    return new OfficialClientMultiSession(mc, net, counter, "WirePlayer1".equals(username));
  }

  public void sendHandshake() {
    net.b(new mp(mc.k.b));
  }

  public void tickOne() {
    counter.newTick();
    ops.gameTick();
    counter.endTick();
    if (counter.inputPending()) {
      throw new IllegalStateException("scripted input did not run in its tick");
    }
  }

  /** Packets this client's writer has put on the socket (-1 when free-running). */
  public long delivered() {
    return counter.delivered();
  }

  /** Waits for the packets the server's writer has put on the socket. */
  public void receive(long expectedS2c) {
    counter.awaitRead(expectedS2c, 30_000);
  }

  public boolean ready() {
    return mc.f != null && mc.h != null && mc.r == null
        && ops.chunksLoaded(0, 0, 3) >= 49
        && ops.slot(0) != null && ops.slot(0).c == 284;
  }

  public boolean seesPeer(String peerName) {
    return ops.findPeer(peerName) != null;
  }

  public boolean peerGone(String peerName) {
    gs peer = ops.findPeer(peerName);
    return peer == null || peer.be;
  }

  public void setWalk(float yaw, boolean forward) {
    mc.h.aS = yaw;
    mc.h.aT = 0.0F;
    Keyboard.worldlinePush(mc.z.m.b, forward, (char) 0);
  }

  public void aim(float yaw, float pitch) {
    mc.h.aS = yaw;
    mc.h.aT = pitch;
  }

  public void equipSlot(int slot) {
    mc.h.c.c = slot;
  }

  public void hitPeer(String peerName) {
    gs peer = ops.findPeer(peerName);
    if (peer == null) {
      throw new IllegalStateException("peer missing before PvP hit: " + peerName);
    }
    counter.onInput(() -> ops.clickMouse(0, new vf(peer)));
  }

  public int health() {
    return mc.h.Y;
  }

  public void setDig(boolean active) {
    mc.N = true;
    Mouse.worldlinePush(0, active, 0, 0, 0);
  }

  public int blockAt(int x, int y, int z) {
    return mc.f.a(x, y, z);
  }

  public boolean hasDroppedItem() {
    return ops.hasDroppedItem();
  }

  public double posX() {
    return mc.h.aM;
  }

  public double posZ() {
    return mc.h.aO;
  }

  public int countItem(int itemId) {
    return ops.countItem(itemId);
  }

  public int slotCount(int slot) {
    iz s = ops.slot(slot);
    return s == null ? 0 : s.a;
  }

  public void placeCobble(int x, int y, int z, int face) {
    clickBlock(1, x, y, z, face);
  }

  public void clickBlock(int button, int x, int y, int z, int face) {
    vf target = new vf(x, y, z, face, OfficialClientOps.faceCenter(x, y, z, face));
    counter.onInput(() -> ops.clickMouse(button, target));
  }

  public void chat(String msg) {
    counter.onInput(() -> ((tk) mc.h).a(msg));
  }

  public void setSneak(boolean active) {
    Keyboard.worldlinePush(mc.z.v.b, active, (char) 0);
  }

  public int windowId() {
    return mc.h.e == null ? 0 : mc.h.e.f;
  }

  public boolean screenOpen() {
    return mc.r != null;
  }

  public void clickSlot(int wid, int slot, int btn) {
    counter.onInput(() -> mc.c.a(wid, slot, btn, false, mc.h));
  }

  public void closeContainer() {
    counter.onInput(mc.h::r);
  }

  public String rareSummary(String stage, String peerName) {
    gs peer = ops.findPeer(peerName);
    String pPos = peer == null ? "gone" : entPos(peer);
    return stage + " pos=" + ops.posStr() + " peerPos=" + pPos + " wid=" + windowId();
  }

  public void assertHeadless() {
    if (Display.isCreated()) {
      throw new IllegalStateException("LWJGL display became created during b1.7.3 multi session");
    }
  }

  /** GuiIngameMenu quit: Packet255 through quitWithPacket / func_28142_c. */
  public void sendQuit() {
    counter.newTick();
    mc.f.q();
  }

  /** The 2 s close timer of the quit, after the host ran 40 server ticks. */
  public void closeTimer() {
    counter.closeTimer();
  }

  public String summary(String stage, String peerName) {
    gs peer = ops.findPeer(peerName);
    if ("stage.01_join_see_peer".equals(stage)) {
      return stage + " pos=" + ops.posStr() + " peer=" + peer.l
          + " peerPos=" + entPos(peer) + " health=" + mc.h.Y;
    }
    if ("stage.02_peer_move".equals(stage)) {
      return stage + " pos=" + ops.posStr() + " peerPos=" + entPos(peer);
    }
    if ("stage.03_pvp_hit".equals(stage)) {
      return isC1
          ? stage + " swordDmg=" + ops.slot(3).i() + " peerPos=" + entPos(peer)
          : stage + " health=" + mc.h.Y + " pos=" + ops.posStr();
    }
    if ("stage.04_block_coop".equals(stage)) {
      return isC1
          ? stage + " block_8_70_6=" + mc.f.a(8, 70, 6) + " shovelDmg=" + ops.slot(0).i()
          : stage + " block_8_70_6=" + mc.f.a(8, 70, 6)
              + " dirtCount=" + ops.countItem(3) + " cobbleLeft=" + ops.slot(1).a;
    }
    throw new IllegalArgumentException("unknown multi stage: " + stage);
  }

  private static String entPos(gs e) {
    return String.format(Locale.ROOT, "(%.2f,%.2f,%.2f)",
        e.bJ / 32.0D, e.bK / 32.0D, e.bL / 32.0D);
  }
}
