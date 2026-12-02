import java.io.DataInputStream;
import java.lang.reflect.Method;
import java.net.Socket;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * Helper stages for {@link OfficialClient125RareSession}: pre-login {@code 0xFE} ping, vehicles,
 * projectiles, TNT explosion, End portal win/respawn, and broken-bed logout.
 */
final class OfficialClient125RareStages {
  private OfficialClient125RareStages() {
  }

  static String pingServer(String host, int port, WireTickClient tick) throws Exception {
    try (Socket sock = new Socket(host, port)) {
      sock.setTcpNoDelay(true);
      sock.setSoTimeout(30_000);
      tick.accept(0);
      sock.getOutputStream().write(0xFE);
      sock.getOutputStream().flush();
      tick.step(1);
      DataInputStream in = new DataInputStream(sock.getInputStream());
      int id = in.readUnsignedByte();
      if (id != 0xFF) {
        throw new IllegalStateException("expected 0xFF ServerListPing reply, got 0x"
            + Integer.toHexString(id));
      }
      int len = in.readUnsignedShort();
      StringBuilder sb = new StringBuilder(len);
      for (int i = 0; i < len; i++) {
        sb.append(in.readChar());
      }
      tick.drop(0);
      return sb.toString();
    }
  }

  static void vehiclesProjectilesEndAndRespawn(OfficialClient125Stubs.HeadlessMinecraft mc,
      OfficialClient125Ops ops, OfficialClient125RareSession sess) throws Exception {
    ops.walkUntil(180.0F, 80, () -> mc.h.q <= 4.5D);
    ops.walkUntil(90.0F, 40, () -> mc.h.o <= 5.5D);
    sess.swapHotbar(9, 2); // Boat
    sess.swapHotbar(10, 4); // Minecart

    mc.h.ap.c = 2;
    mc.h.u = 115.0F;
    mc.h.v = 25.0F;
    ops.tick(2);
    ops.input(() -> ops.clickMouse(1, null));
    ops.await("boat-spawn", 60, () -> findBoat(mc) != null);
    ep boat = findBoat(mc);
    ops.clickEntity(1, boat);
    ops.await("boat-mount", 40, () -> mc.h.j != null);
    ops.clickEntity(1, boat);
    ops.await("boat-dismount", 40, () -> mc.h.j == null);

    mc.h.ap.c = 4;
    ops.tick(1);
    ops.clickBlock(1, 6, 70, 3, 1);
    ops.await("cart-spawn", 60, () -> findCart(mc) != null);
    ama cart = findCart(mc);
    ops.clickEntity(1, cart);
    ops.await("cart-mount", 40, () -> mc.h.j != null);
    ops.clickEntity(1, cart);
    ops.await("cart-dismount", 40, () -> mc.h.j == null);

    sess.swapHotbar(13, 2); // Ender Pearl
    sess.swapHotbar(14, 4); // Splash Potion
    mc.h.ap.c = 5; // Bow hold+release (0x0E status=5 -> 0x17 60)
    mc.h.u = -90.0F;
    mc.h.v = -15.0F;
    ops.tick(1);
    mc.A.x.e = true;
    ops.input(() -> ops.clickMouse(1, null));
    ops.tick(8);
    mc.A.x.e = false;
    ops.input(() -> mc.c.c(mc.h));
    ops.tick(2);

    for (int slot : new int[] {6, 7, 2, 4, 8}) {
      mc.h.ap.c = slot;
      mc.h.v = slot == 2 || slot == 4 ? 35.0F : -15.0F;
      ops.tick(2);
      ops.input(() -> ops.clickMouse(1, null));
      ops.tick(slot == 2 ? 12 : 3);
    }
    ops.input(() -> ops.clickMouse(1, null));
    ops.tick(2);

    // Ignite TNT -> step back to untouched deck -> Explosion (0x3C)
    ops.walkUntil(90.0F, 25, () -> mc.h.o <= 5.4D);
    ops.walkUntil(180.0F, 40, () -> mc.h.q <= 0.3D);
    ops.walkUntil(-90.0F, 60, () -> mc.h.o >= 12.2D);
    ops.walkUntil(0.0F, 40, () -> mc.h.q >= 4.0D);
    mc.h.ap.c = 1;
    ops.tick(1);
    ops.clickBlock(1, 15, 70, 4, 1);
    ops.walkUntil(90.0F, 40, () -> mc.h.o <= 10.5D);
    ops.await("tnt-exploded", 120, () -> mc.f.a(15, 70, 4) == 0 && mc.f.a(14, 70, 4) == 0);

    // End Portal -> dim 1 -> return End Portal -> S2C 0x46 reason=4 -> GuiWinGame -> Overworld
    ops.walkUntil(0.0F, 50, () -> mc.h.q >= 8.2D);
    ops.walkUntil(-90.0F, 50, () -> mc.h.aB == 1);
    ops.await("end-chunks", 240, () -> mc.h != null && mc.h.aB == 1 && mc.s == null
        && mc.f.a(100, 48, 0) == 49 && mc.f.a(100, 49, 3) == 119);
    ops.walkUntil(0.0F, 40, () -> mc.s instanceof c || mc.h.q >= 4.0D);
    ops.await("win-game-screen", 80, () -> mc.s instanceof c);
    Method respawn = c.class.getDeclaredMethod("d");
    respawn.setAccessible(true);
    ops.input(() -> {
      try {
        respawn.invoke(mc.s);
      } catch (Exception e) {
        throw new IllegalStateException(e);
      }
    });
    ops.await("back-in-overworld", 240, () -> mc.h != null && mc.h.aB == 0 && mc.s == null);
    ops.await("overworld-chunks-back", 240, () -> ops.chunksLoaded(0, 0, 3) >= 49);

    // Break Bed + /kill -> S2C 0x46 reason=0 -> logout
    if (mc.h.o < 8.8D) {
      ops.walkUntil(-90.0F, 40, () -> mc.h.o >= 9.0D);
    } else if (mc.h.o > 9.5D) {
      ops.walkUntil(90.0F, 40, () -> mc.h.o <= 9.0D);
    }
    if (mc.h.q < 5.2D) {
      ops.walkUntil(0.0F, 40, () -> mc.h.q >= 5.5D);
    } else if (mc.h.q > 5.8D) {
      ops.walkUntil(180.0F, 40, () -> mc.h.q <= 5.5D);
    }
    mc.R = true;
    mc.h.ap.c = 0;
    mc.h.u = 90.0F;
    mc.h.v = 42.0F;
    ops.tick(1);
    Mouse.worldlinePush(0, true, 0, 0, 0);
    for (int i = 0; i < 25 && mc.f.a(7, 70, 5) != 0; i++) {
      ops.tick(1);
    }
    Mouse.worldlinePush(0, false, 0, 0, 0);
    ops.tick(1);
    ops.await("bed-broken", 60, () -> mc.f.a(7, 70, 5) == 0);
    ops.walkUntil(-90.0F, 40, () -> mc.h.o >= 11.2D);
    ops.walkUntil(0.0F, 50, () -> mc.h.q >= 13.0D);
    ops.input(() -> ((ahv) mc.h).a("/kill"));
    ops.await("dead", 200, () -> mc.h.bx <= 0);
    ops.tick(2);
    ops.input(((ahv) mc.h)::ag);
    ops.await("respawn-no-bed", 240, () -> mc.h != null && mc.h.bx == 20 && mc.s == null);
    ops.await("final-chunks-49", 240, () -> ops.chunksLoaded(
        (int) Math.floor(mc.h.o) >> 4, (int) Math.floor(mc.h.q) >> 4, 3) >= 49);
    sess.record("stage.r06_vehicles_end_respawn", "dim=" + mc.h.aB + " health=" + mc.h.bx);

    if (Display.isCreated()) {
      throw new IllegalStateException("LWJGL display became created during 1.2.5 rare session");
    }
    Keyboard.worldlineReset();
    ops.logout();
    sess.record("stage.r07_logout", "clean=true headless=true");
  }

  private static ep findBoat(OfficialClient125Stubs.HeadlessMinecraft mc) {
    for (Object e : mc.f.b) {
      if (e instanceof ep) {
        return (ep) e;
      }
    }
    return null;
  }

  private static ama findCart(OfficialClient125Stubs.HeadlessMinecraft mc) {
    for (Object e : mc.f.b) {
      if (e instanceof ama) {
        return (ama) e;
      }
    }
    return null;
  }
}
