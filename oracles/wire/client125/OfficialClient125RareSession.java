import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.input.Keyboard;

/**
 * Deterministic Minecraft 1.2.5 single-client rare-packet session. Delegates pre-login ping,
 * vehicles/projectiles, End portal transit, and broken-bed respawn to
 * {@link OfficialClient125RareStages}.
 */
final class OfficialClient125RareSession {
  private final OfficialClient125Stubs.HeadlessMinecraft mc;
  private final adl net;
  private final String host;
  private final int port;
  private final OfficialClient125Ops ops;
  private final List<String> state = new ArrayList<>();

  OfficialClient125RareSession(OfficialClient125Stubs.HeadlessMinecraft mc, adl net,
      String host, int port, WireNetCounter counter, WireTickClient tick) {
    this.mc = mc;
    this.net = net;
    this.host = host;
    this.port = port;
    this.ops = new OfficialClient125Ops(mc, net, counter, tick);
  }

  static String pingServer(String host, int port, WireTickClient tick) throws Exception {
    return OfficialClient125RareStages.pingServer(host, port, tick);
  }

  List<String> execute(String pingReply) throws Exception {
    if (pingReply != null) {
      record("stage.r00_server_ping", "reply=" + pingReply.replace('\u00a7', '|'));
    }
    net.c(new jf(mc.k.b, host, port));
    ops.await("world-and-49-chunks", 400, () -> mc.f != null && mc.h != null && mc.s == null
        && ops.chunksLoaded(0, 0, 3) >= 49);
    ops.tick(2);
    record("stage.r01_login", "pos=" + ops.posStr() + " chunks49=" + ops.chunksLoaded(0, 0, 3));

    stageWeatherSleepAndSprint();
    stageSignNoteMapAndCreative();
    stagePaintingSheepCritAndSand();
    OfficialClient125RareStages.vehiclesProjectilesEndAndRespawn(mc, ops, this);
    return snapshot();
  }

  private void stageWeatherSleepAndSprint() throws Exception {
    boolean lightning = false;
    for (int i = 0; i < 1200; i++) {
      ops.tick(1);
      if (!mc.f.e.isEmpty()) {
        lightning = true;
      }
      if (mc.f.x.o() && lightning) {
        break;
      }
    }
    if (!mc.f.x.o() || !lightning) {
      throw new IllegalStateException("expected rain=" + mc.f.x.o() + " lightning=" + lightning);
    }
    record("stage.r02_weather", "raining=" + mc.f.x.o() + " lightning=" + lightning);

    // Sneak press+release (0x13 1,2), look-only (0x0C), and double-tap sprint (0x13 4,5)
    int sneakKey = mc.A.v.d;
    Keyboard.worldlinePush(sneakKey, true, (char) 0);
    ops.tick(2);
    Keyboard.worldlinePush(sneakKey, false, (char) 0);
    mc.h.u = 90.0F;
    mc.h.v = 5.0F;
    ops.tick(2);
    int fwd = mc.A.n.d;
    mc.h.u = 180.0F;
    mc.h.v = 0.0F;
    Keyboard.worldlinePush(fwd, true, (char) 0);
    ops.tick(1);
    Keyboard.worldlinePush(fwd, false, (char) 0);
    ops.tick(1);
    Keyboard.worldlinePush(fwd, true, (char) 0);
    ops.tick(4);
    Keyboard.worldlinePush(fwd, false, (char) 0);
    ops.tick(4);

    // Sleep + Leave Bed (0x11, 0x13 action=3), then sleep to clear weather (0x46 reason=2)
    ops.walkUntil(180.0F, 40, () -> mc.h.q <= 6.2D);
    ops.walkUntil(90.0F, 30, () -> mc.h.o <= 7.5D);
    ops.clickBlock(1, 7, 70, 5, 1);
    ops.await("sleep-open", 100, () -> mc.h.aK && mc.s instanceof yj);
    ops.tick(2);
    Method wake = yj.class.getDeclaredMethod("g");
    wake.setAccessible(true);
    ops.input(() -> {
      try {
        wake.invoke(mc.s);
      } catch (Exception e) {
        throw new IllegalStateException(e);
      }
    });
    ops.await("awake-after-leave", 100, () -> !mc.h.aK && mc.s == null);

    ops.clickBlock(1, 7, 70, 5, 1);
    ops.await("sleep-full", 100, () -> mc.h.aK && mc.s instanceof yj);
    ops.await("morning-clear", 220, () -> !mc.h.aK && !mc.f.x.o() && mc.s == null);
    ops.tick(2);
    record("stage.r03_sleep_clear", "raining=" + mc.f.x.o() + " time=" + mc.f.x.f());
  }

  private void stageSignNoteMapAndCreative() throws Exception {
    mc.h.ap.c = 3; // Map
    ops.tick(8);
    ops.walkUntil(-90.0F, 45, () -> mc.h.o >= 9.8D);
    ops.clickBlock(1, 11, 70, 6, 1); // Note block -> 0x36
    ops.tick(2);

    // Place Sign -> GuiEditSign -> edit 4 lines -> close (C2S/S2C 0x82)
    mc.h.ap.c = 2;
    ops.tick(1);
    ops.clickBlock(1, 12, 69, 7, 1);
    ops.await("sign-gui", 80, () -> mc.s instanceof alu);
    ops.tick(2);
    Field signField = alu.class.getDeclaredField("b");
    signField.setAccessible(true);
    sc sign = (sc) signField.get(mc.s);
    sign.a = new String[] {"Worldline", "Proto29", "Sign", "Test"};
    ops.input(() -> mc.a((vp) null));
    ops.await("sign-closed", 80, () -> mc.s == null);
    ops.tick(3);

    // Creative mode (0x46 reason=3, 0xCA S2C), fly toggle (0xCA C2S), 0x6B set+drop, return survival
    ops.input(() -> ((ahv) mc.h).a("/gamemode WirePlayer 1"));
    ops.await("creative-on", 80, () -> mc.c.h());
    int jump = mc.A.r.d;
    Keyboard.worldlinePush(jump, true, (char) 0);
    ops.tick(1);
    Keyboard.worldlinePush(jump, false, (char) 0);
    ops.tick(1);
    Keyboard.worldlinePush(jump, true, (char) 0);
    ops.tick(3);
    Keyboard.worldlinePush(jump, false, (char) 0);
    ops.tick(1);
    Keyboard.worldlinePush(jump, true, (char) 0);
    ops.tick(1);
    Keyboard.worldlinePush(jump, false, (char) 0);
    ops.tick(1);
    Keyboard.worldlinePush(jump, true, (char) 0);
    ops.tick(1);
    Keyboard.worldlinePush(jump, false, (char) 0);
    ops.await("landed-after-fly", 80, () -> !mc.h.aT.b && mc.h.z);
    ops.input(() -> ((rk) mc.c).a(new aan(4, 1, 0), 36));
    ops.input(() -> ((rk) mc.c).a(new aan(284, 1, 0), 36));
    ops.input(() -> ((rk) mc.c).a(new aan(4, 1, 0), -1));
    ops.tick(2);
    ops.input(() -> ((ahv) mc.h).a("/gamemode WirePlayer 0"));
    ops.await("creative-off", 80, () -> !mc.c.h());
    record("stage.r04_sign_creative_abilities", "creative=" + mc.c.h()
        + " blockSign=" + mc.f.a(12, 70, 7));
  }

  private void stagePaintingSheepCritAndSand() throws Exception {
    swapHotbar(12, 2); // Painting -> slot 2
    swapHotbar(11, 4); // Sand -> slot 4
    ops.walkUntil(0.0F, 25, () -> mc.h.q >= 5.0D);
    mc.h.ap.c = 4;
    ops.tick(1);
    ops.clickBlock(1, 9, 71, 2, 3);
    ops.tick(18);

    // Place Painting, shear Sheep (inv 11 -> slot 4)
    ops.walkUntil(0.0F, 30, () -> mc.h.q >= 7.8D);
    ops.walkUntil(90.0F, 50, () -> mc.h.o <= 5.5D);
    ops.walkUntil(0.0F, 80, () -> mc.h.q >= 12.5D);
    mc.h.ap.c = 2;
    ops.tick(1);
    ops.clickBlock(1, 2, 71, 13, 5); // 0x19
    ops.tick(4);

    swapHotbar(11, 4); // restore Shears into slot 4
    mc.h.ap.c = 4;
    ops.tick(1);
    cu sheep = findSheep();
    if (sheep == null) {
      throw new IllegalStateException("tracked Sheep missing");
    }
    ops.clickEntity(1, sheep);
    ops.tick(4);

    // Enchantment crit hit on Pig in pit (0x12 anim=6/7) -> Sharpness sword in inv[15]
    swapHotbar(15, 4);
    mc.h.ap.c = 4;
    ops.walkUntil(-90.0F, 30, () -> mc.h.o >= 7.8D);
    ops.walkUntil(180.0F, 30, () -> mc.h.q <= 10.6D);
    qr pig = ops.findPig();
    if (pig == null) {
      throw new IllegalStateException("tracked Pig missing");
    }
    int jump = mc.A.r.d;
    Keyboard.worldlinePush(jump, true, (char) 0);
    ops.tick(3);
    Keyboard.worldlinePush(jump, false, (char) 0);
    ops.tick(5);
    ops.clickEntity(0, pig);
    ops.await("land-after-crit", 40, () -> mc.h.z);

    // Dig abort (0x0E 1) & Drop (0x0E 4)
    mc.h.ap.c = 0;
    ops.tick(1);
    ops.input(() -> mc.c.a(5, 69, 12, 1));
    ops.input(mc.c::a);
    mc.h.ap.c = 2;
    ops.tick(1);
    ops.input(((ahv) mc.h)::as);
    ops.tick(4);
    record("stage.r05_painting_sheep_crit", "sandY70=" + mc.f.a(9, 70, 3));
  }

  void swapHotbar(int invSlot, int hotbarIdx) throws Exception {
    ops.click(0, invSlot, 0);
    ops.click(0, 36 + hotbarIdx, 0);
    ops.click(0, invSlot, 0);
  }

  private cu findSheep() {
    for (Object e : mc.f.b) {
      if (e instanceof cu) {
        return (cu) e;
      }
    }
    return null;
  }

  List<String> snapshot() {
    return java.util.Collections.unmodifiableList(new ArrayList<>(state));
  }

  void record(String key, String value) {
    state.add(key + " " + value);
  }
}
