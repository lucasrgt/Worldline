import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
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
    if (counter != null) {
      counter.inputAtUpdateController();
      try {
        OfficialClient125Stubs.hookUpdateController(mc, counter::runInput);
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

  /** Right click at the sky with the item held, the use key kept down until it is used up. */
  void consumeHeld(int hotbarSlot) throws Exception {
    mc.h.ap.c = hotbarSlot;
    tick(2);
    mc.A.x.e = true;
    input(() -> clickMouse(1, null));
    for (int i = 0; i < 35; i++) {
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
      net.b();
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
    input(() -> clickMouse(button, new pl(x, y, z, face, faceCenter(x, y, z, face))));
  }

  /** The middle of a block face (0 bottom, 1 top, 2 north, 3 south, 4 west, 5 east). */
  static bo faceCenter(int x, int y, int z, int face) {
    double[] d = {0.5, 0.5, 0.5};
    d[face < 2 ? 1 : face < 4 ? 2 : 0] = face % 2 == 0 ? 0.0 : 1.0;
    return bo.a(x + d[0], y + d[1], z + d[2]);
  }

  /** Click at an entity, through clickMouse: left attacks, right interacts. */
  void clickEntity(int button, nn entity) throws Exception {
    input(() -> clickMouse(button, new pl(entity)));
  }

  /** Minecraft.clickMouse with objectMouseOver aimed at the target (null: the sky). */
  void clickMouse(int button, pl target) {
    try {
      mc.z = target;
      Method click = Minecraft.class.getDeclaredMethod("c", int.class);
      click.setAccessible(true);
      click.invoke(mc, button);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException(error);
    }
  }

  void logout() throws Exception {
    tick.logoutSingle(counter, mc.f::g);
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
