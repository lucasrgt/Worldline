import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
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
    if (counter != null) {
      try {
        OfficialClientStubs.hookUpdateController(mc, counter::runInput);
      } catch (Exception error) {
        throw new IllegalStateException(error);
      }
    }
  }

  /** A slot click in the open container, as GuiContainer.mouseClicked sends it. */
  void click(int wid, int slotIdx, int button) throws Exception {
    input(() -> mc.c.a(wid, slotIdx, button, false, mc.h));
    tick(1);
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

  /**
   * One tick as the real client runs it: Minecraft.runTick once the world exists, and before
   * that GuiConnecting.updateScreen, whose only work is NetClientHandler.processReadPackets.
   */
  void tick(int count) throws Exception {
    for (int i = 0; i < count; i++) {
      tick.stepSingle(counter, this::gameTick, TICK_MS);
      if (counter.inputPending()) {
        throw new IllegalStateException("scripted input did not run in its tick");
      }
      totalTicks++;
    }
  }

  void gameTick() {
    if (mc.f == null) {
      net.a();
    } else {
      mc.k();
    }
  }

  /** Runs a scripted input at runTick's input point of the next tick, then that tick. */
  void input(Runnable action) throws Exception {
    counter.onInput(action);
    tick(1);
  }

  /** Right click (button 1) or left click (button 0) at a block face, through clickMouse. */
  void clickBlock(int button, int x, int y, int z, int face) throws Exception {
    input(() -> clickMouse(button, new vf(x, y, z, face, faceCenter(x, y, z, face))));
  }

  /** The middle of a block face (0 bottom, 1 top, 2 north, 3 south, 4 west, 5 east). */
  static bt faceCenter(int x, int y, int z, int face) {
    double[] d = {0.5, 0.5, 0.5};
    d[face < 2 ? 1 : face < 4 ? 2 : 0] = face % 2 == 0 ? 0.0 : 1.0;
    return bt.a(x + d[0], y + d[1], z + d[2]);
  }

  /** Click at an entity, through clickMouse: left attacks, right interacts. */
  void clickEntity(int button, sn entity) throws Exception {
    input(() -> clickMouse(button, new vf(entity)));
  }

  /** Minecraft.clickMouse with objectMouseOver aimed at the target, as the pick would be. */
  void clickMouse(int button, vf target) {
    try {
      mc.y = target;
      Method click = Minecraft.class.getDeclaredMethod("a", int.class);
      click.setAccessible(true);
      click.invoke(mc, button);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(error);
    }
  }

  void logout() throws Exception {
    tick.logoutSingle(counter, mc.f::q);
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
    walkUntil(yaw, maxTicks, () -> mc.h.aO <= targetZ);
  }

  void walkUntil(float yaw, int maxTicks, Condition done) throws Exception {
    mc.h.aS = yaw;
    mc.h.aT = 0.0F;
    int key = mc.z.m.b;
    Keyboard.worldlinePush(key, true, (char) 0);
    for (int i = 0; i < maxTicks && !done.ok(); i++) {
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
