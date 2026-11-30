import java.lang.reflect.Field;
import java.util.List;
import java.util.Locale;
import org.lwjgl.input.Keyboard;

/**
 * Low-level deterministic tick, movement, consumption, chunk-check, and observation primitives
 * against the untouched official Minecraft 1.2.5 client JAR.
 */
final class OfficialClient125Ops {
  private static final int TICK_MS = 50;
  final OfficialClient125Stubs.HeadlessMinecraft mc;
  final adl net;
  private final WireNetCounter counter;
  private final WireTickClient tick;
  int totalTicks;

  OfficialClient125Ops(OfficialClient125Stubs.HeadlessMinecraft mc, adl net) {
    this(mc, net, null, WireTickClient.realtime());
  }

  OfficialClient125Ops(OfficialClient125Stubs.HeadlessMinecraft mc, adl net,
      WireNetCounter counter, WireTickClient tick) {
    this.mc = mc;
    this.net = net;
    this.counter = counter;
    this.tick = tick;
  }

  void click(int wid, int slotIdx, int button) throws Exception {
    mc.c.a(wid, slotIdx, button, false, mc.h);
    tick(2);
    if (!tick.isLockstep()) {
      BoundedSleep.millis(60);
      net.b();
    }
  }

  void consumeHeld(int hotbarSlot) throws Exception {
    mc.h.ap.c = hotbarSlot;
    tick(2);
    mc.A.x.e = true;
    mc.c.a(mc.h, mc.f, slot(hotbarSlot));
    for (int i = 0; i < 36; i++) {
      if (!mc.h.aj()) {
        mc.A.x.e = false;
      }
      tick(1);
    }
    mc.A.x.e = false;
    tick(2);
  }

  void walkCardinal(float yaw, int holdTicks) throws Exception {
    mc.h.u = yaw;
    mc.h.v = 0.0F;
    int key = mc.A.n.d;
    Keyboard.worldlinePush(key, true, (char) 0);
    tick(holdTicks);
    Keyboard.worldlinePush(key, false, (char) 0);
    tick(6);
  }

  void walkUntil(float yaw, int maxTicks, Condition stopWhen) throws Exception {
    mc.h.u = yaw;
    mc.h.v = 0.0F;
    int key = mc.A.n.d;
    Keyboard.worldlinePush(key, true, (char) 0);
    for (int i = 0; i < maxTicks && !stopWhen.ok(); i++) {
      tick(1);
    }
    Keyboard.worldlinePush(key, false, (char) 0);
    tick(4);
  }

  void tick(int count) throws Exception {
    for (int i = 0; i < count; i++) {
      if (mc.f == null) {
        net.b();
      } else if (mc.h != null
          && ((mc.h.ar.f == 0 && mc.s != null)
              || mc.f.a((int) Math.floor(mc.h.o), 0, (int) Math.floor(mc.h.q)) == 0
              || (mc.h.aB == -1 && mc.h.o > 2.0D))) {
        net.b();
      } else {
        mc.k();
      }
      totalTicks++;
      tick.stepSingle(counter, net::b, TICK_MS);
    }
  }

  void waitServerTicks(int count) throws Exception {
    for (int i = 0; i < count; i++) {
      tick.stepSingle(counter, net::b, TICK_MS);
      if (!tick.isLockstep()) {
        net.b();
      }
    }
  }

  void logout() throws Exception {
    tick.logoutSingle(counter, mc.f::g, net::c);
  }

  void await(String label, int maxTicks, Condition condition) throws Exception {
    for (int i = 0; i < maxTicks; i++) {
      if (condition.ok()) {
        return;
      }
      tick(1);
    }
    if (!condition.ok()) {
      throw failTimeout(label, maxTicks);
    }
  }

  void awaitNet(String label, int maxPolls, Condition condition) throws Exception {
    for (int i = 0; i < maxPolls; i++) {
      WireTickClient.drainAll(counter, net::b);
      if (condition.ok()) {
        return;
      }
      tick.stepSingle(counter, net::b, 10);
    }
    WireTickClient.drainAll(counter, net::b);
    if (!condition.ok()) {
      throw failTimeout(label, maxPolls);
    }
  }

  private IllegalStateException failTimeout(String label, int limit) {
    return new IllegalStateException("timed out waiting for " + label + " after "
        + limit + " steps (totalTicks=" + totalTicks + ", dim="
        + (mc.h == null ? "none" : mc.h.aB) + ", pos=" + (mc.h == null ? "none" : posStr())
        + ", screen=" + (mc.s == null ? "null" : mc.s.getClass().getName()) + ")");
  }

  int chunksLoaded(int centerX, int centerZ, int radius) {
    int count = 0;
    for (int cx = centerX - radius; cx <= centerX + radius; cx++) {
      for (int cz = centerZ - radius; cz <= centerZ + radius; cz++) {
        if (mc.f.a(cx * 16, 0, cz * 16) != 0) {
          count++;
        }
      }
    }
    return count;
  }

  qr findPig() {
    for (Object e : mc.f.b) {
      if (e instanceof qr) {
        return (qr) e;
      }
    }
    return null;
  }

  ed findVillager() {
    for (Object e : mc.f.b) {
      if (e instanceof ed) {
        return (ed) e;
      }
    }
    return null;
  }

  boolean hasXpOrb() {
    for (Object e : mc.f.b) {
      if (e instanceof bz) {
        return true;
      }
    }
    return false;
  }

  yw findPeer(String username) {
    for (Object e : mc.f.b) {
      if (e instanceof yw && e != mc.h && username.equals(((yw) e).aA)) {
        return (yw) e;
      }
    }
    return null;
  }

  boolean hasDroppedItem() {
    for (Object e : mc.f.b) {
      if (e instanceof fq) {
        return true;
      }
    }
    return false;
  }

  boolean hasChat(String expected) throws Exception {
    Field f = aiy.class.getDeclaredField("e");
    f.setAccessible(true);
    List<?> list = (List<?>) f.get(mc.w);
    for (Object item : list) {
      if (expected.equals(((nt) item).a)) {
        return true;
      }
    }
    return false;
  }

  aan slot(int index) {
    return mc.h.ap.a[index];
  }

  int countItem(int itemId) {
    int total = 0;
    for (aan stack : mc.h.ap.a) {
      if (stack != null && stack.c == itemId) {
        total += stack.a;
      }
    }
    return total;
  }

  String invSummary(int limit) {
    StringBuilder sb = new StringBuilder("[");
    boolean first = true;
    for (int i = 0; i < limit; i++) {
      aan s = mc.h.ap.a[i];
      if (s != null) {
        if (!first) {
          sb.append(',');
        }
        first = false;
        sb.append(i).append('=').append(s.c).append(':').append(s.a).append(':').append(s.i());
        if (s.o() != null) {
          sb.append(":nbt");
        }
      }
    }
    return sb.append(']').toString();
  }

  String posStr() {
    return String.format(Locale.ROOT, "(%.3f,%.3f,%.3f)", mc.h.o, mc.h.p - 1.62D, mc.h.q);
  }

  interface Condition {
    boolean ok() throws Exception;
  }
}
