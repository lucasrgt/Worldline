import java.lang.reflect.Field;
import java.util.List;
import org.lwjgl.input.Keyboard;

/**
 * Low-level deterministic tick, movement, chunk-check, and observation primitives for
 * {@link OfficialClientSession} against the untouched official Beta 1.7.3 client JAR.
 */
final class OfficialClientOps {
  private static final int TICK_MS = 50;
  final OfficialClientStubs.HeadlessMinecraft mc;
  final nb net;
  private final WireNetCounter counter;
  private final WireTickClient tick;
  int totalTicks;

  OfficialClientOps(OfficialClientStubs.HeadlessMinecraft mc, nb net) {
    this(mc, net, null, WireTickClient.realtime());
  }

  OfficialClientOps(OfficialClientStubs.HeadlessMinecraft mc, nb net,
      WireNetCounter counter, WireTickClient tick) {
    this.mc = mc;
    this.net = net;
    this.counter = counter;
    this.tick = tick;
  }

  void click(int wid, int slotIdx, int button) throws Exception {
    mc.c.a(wid, slotIdx, button, false, mc.h);
    tick(2);
  }

  void walkCardinal(float yaw, int holdTicks) throws Exception {
    mc.h.aS = yaw;
    mc.h.aT = 0.0F;
    int key = mc.z.m.b;
    Keyboard.worldlinePush(key, true, (char) 0);
    tick(holdTicks);
    Keyboard.worldlinePush(key, false, (char) 0);
    tick(12);
  }

  void walkToZ(double targetZ, float yaw, int maxTicks) throws Exception {
    mc.h.aS = yaw;
    mc.h.aT = 0.0F;
    int key = mc.z.m.b;
    Keyboard.worldlinePush(key, true, (char) 0);
    for (int i = 0; i < maxTicks && mc.h.aO < targetZ; i++) {
      tick(1);
    }
    Keyboard.worldlinePush(key, false, (char) 0);
    tick(12);
  }

  void walkToX(double targetX, float yaw, int maxTicks) throws Exception {
    mc.h.aS = yaw;
    mc.h.aT = 0.0F;
    int key = mc.z.m.b;
    Keyboard.worldlinePush(key, true, (char) 0);
    for (int i = 0; i < maxTicks && mc.h.aM > targetX; i++) {
      tick(1);
    }
    Keyboard.worldlinePush(key, false, (char) 0);
    tick(6);
  }

  void tick(int count) throws Exception {
    for (int i = 0; i < count; i++) {
      if (mc.f == null) {
        net.a();
      } else if (mc.h != null && mc.r == null
          && mc.f.a((int) Math.floor(mc.h.aM), 0, (int) Math.floor(mc.h.aO)) == 0) {
        // Wait for the chunk under the player's feet before running client gravity ticks.
        net.a();
      } else {
        mc.k();
      }
      totalTicks++;
      tick.stepSingle(counter, net::a, TICK_MS);
    }
  }

  void waitServerTicks(int count) throws Exception {
    for (int i = 0; i < count; i++) {
      tick.stepSingle(counter, net::a, TICK_MS);
      if (!tick.isLockstep()) {
        net.a();
      }
    }
  }

  void place(iz stack, int x, int y, int z, int face) {
    Runnable send = () -> mc.c.a(mc.h, mc.f, stack, x, y, z, face);
    if (counter != null) {
      counter.withSendLock(send);
    } else {
      send.run();
    }
  }

  void logout() throws Exception {
    tick.logoutSingle(counter, mc.f::q, net::b);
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
      WireTickClient.drainAll(counter, net::a);
      if (condition.ok()) {
        return;
      }
      tick.stepSingle(counter, net::a, 10);
    }
    WireTickClient.drainAll(counter, net::a);
    if (!condition.ok()) {
      throw failTimeout(label, maxPolls);
    }
  }

  private IllegalStateException failTimeout(String label, int limit) {
    return new IllegalStateException("timed out waiting for " + label + " after "
        + limit + " steps (totalTicks=" + totalTicks + ", dim="
        + (mc.h == null ? "none" : mc.h.m) + ", pos=" + (mc.h == null ? "none" : posStr())
        + ", screen=" + (mc.r == null ? "null" : mc.r.getClass().getName()) + ")");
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

  void walkToZMin(double targetZ, float yaw, int maxTicks) throws Exception {
    mc.h.aS = yaw;
    mc.h.aT = 0.0F;
    int key = mc.z.m.b;
    Keyboard.worldlinePush(key, true, (char) 0);
    for (int i = 0; i < maxTicks && mc.h.aO > targetZ; i++) {
      tick(1);
    }
    Keyboard.worldlinePush(key, false, (char) 0);
    tick(12);
  }

  gs findPeer(String username) {
    for (Object entity : mc.f.b) {
      if (entity instanceof gs && entity != mc.h && username.equals(((gs) entity).l)) {
        return (gs) entity;
      }
    }
    return null;
  }

  wh findPig() {
    for (Object entity : mc.f.b) {
      if (entity instanceof wh) {
        return (wh) entity;
      }
    }
    return null;
  }

  boolean hasDroppedItem() {
    for (Object entity : mc.f.b) {
      if (entity instanceof hl) {
        return true;
      }
    }
    return false;
  }

  boolean hasChat(String expected) throws Exception {
    Field f = uq.class.getDeclaredField("e");
    f.setAccessible(true);
    List<?> list = (List<?>) f.get(mc.v);
    for (Object item : list) {
      if (expected.equals(((sw) item).a)) {
        return true;
      }
    }
    return false;
  }

  iz slot(int hotbarIndex) {
    return mc.h.c.a[hotbarIndex];
  }

  int countItem(int itemId) {
    int total = 0;
    for (iz stack : mc.h.c.a) {
      if (stack != null && stack.c == itemId) {
        total += stack.a;
      }
    }
    return total;
  }

  String hotbarSummary() {
    StringBuilder sb = new StringBuilder("[");
    boolean first = true;
    for (int i = 0; i < 9; i++) {
      iz s = mc.h.c.a[i];
      if (s != null) {
        if (!first) {
          sb.append(',');
        }
        first = false;
        sb.append(i).append('=').append(s.c).append(':').append(s.a).append(':').append(s.i());
      }
    }
    return sb.append(']').toString();
  }

  String posStr() {
    return String.format(java.util.Locale.ROOT, "(%.3f,%.3f,%.3f)",
        mc.h.aM, mc.h.aN - 1.62D, mc.h.aO);
  }

  interface Condition {
    boolean ok() throws Exception;
  }
}
