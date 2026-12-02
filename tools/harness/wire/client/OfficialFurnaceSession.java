import java.lang.reflect.Field;
import java.util.List;

/** Drives the official client through one leg of the persisted furnace handoff. */
final class OfficialFurnaceSession {
  private final OfficialClientStubs.HeadlessMinecraft mc;
  private final OfficialClientOps ops;
  private final nb net;

  OfficialFurnaceSession(OfficialClientStubs.HeadlessMinecraft mc, nb net,
      WireNetCounter counter, WireTickClient tick) {
    this.mc = mc;
    this.net = net;
    this.ops = new OfficialClientOps(mc, net, counter, tick);
  }

  List<String> execute(String phase) throws Exception {
    net.b(new mp(mc.k.b));
    ops.await("login", 200, () -> mc.f != null && mc.h != null && mc.r == null);
    ops.await("arena", 400, () -> ops.chunksLoaded(0, 0, 0) == 1);
    if (phase.equals("load")) {
      ops.await("fixture inventory", 100, () -> ops.countItem(15) == 1 && ops.countItem(263) == 1);
      int ore = 5, coal = 6;
      open();
      int wid = mc.h.e.f;
      ops.click(wid, 30 + ore, 0);
      ops.click(wid, 0, 0);
      ops.click(wid, 30 + coal, 0);
      ops.click(wid, 1, 0);
      ops.await("partially cooked", 130, () -> progress() >= 30 && progress() < 170);
      require(slot(0) == 15 && slot(2) == 0, "partially cooked ore");
    } else {
      open();
      if (phase.equals("continue")) {
        require(slot(0) == 15 && slot(2) == 0, "persisted input");
        ops.await("restored cooking", 50, () -> progress() >= 30 && progress() < 200);
        ops.await("one smelt", 220, () -> slot(2) == 265 && slot(0) == 0);
      } else if (phase.equals("collect")) {
        ops.await("persisted ingot", 40, () -> slot(0) == 0 && slot(2) == 265);
        int wid = mc.h.e.f;
        ops.click(wid, 2, 0);
        ops.click(wid, 38, 0);
        ops.await("ingot in player inventory", 40, () -> ops.countItem(265) == 1 && slot(2) == 0);
      } else throw new IllegalArgumentException("unknown furnace phase " + phase);
    }
    String state = phase + " input=" + slot(0) + " output=" + slot(2) + " ingots=" + ops.countItem(265);
    System.out.println("FURNACE_PHASE " + state + " cook=" + progress());
    ops.input(mc.h::r);
    ops.tick(2);
    ops.logout();
    return java.util.Collections.singletonList(state);
  }

  private void open() throws Exception {
    ops.await("restored furnace block", 300, () -> mc.f.a(9, 70, 8) == 61 || mc.f.a(9, 70, 8) == 62);
    // Login can report the player's position before the first terrain packet and teleport echo.
    ops.await("standing on the saved floor", 180, () -> mc.h.aX && Math.abs(mc.h.aN - 71.62) < 0.001);
    ops.tick(4);
    mc.N = true;
    mc.h.c.c = 7;
    ops.tick(1);
    ops.clickBlock(1, 9, 70, 8, 1);
    ops.await("furnace window", 90, () -> mc.h.e instanceof bm && mc.h.e.f != 0);
    ops.tick(2);
  }

  private int slot(int index) {
    iz stack = mc.h.e.b(index).a();
    return stack == null ? 0 : stack.c;
  }

  private int progress() throws Exception {
    Field inventory = bm.class.getDeclaredField("a");
    inventory.setAccessible(true);
    return ((sk) inventory.get(mc.h.e)).c;
  }

  private static void require(boolean condition, String description) {
    if (!condition) throw new IllegalStateException("furnace handoff: " + description);
  }
}
