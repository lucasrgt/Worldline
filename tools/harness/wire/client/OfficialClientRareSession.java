import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * Deterministic Beta 1.7.3 single-client rare-packet session against the untouched official client
 * and server JARs: rain/thunder/lightning ({@code 0x46}/{@code 0x47}), sleep & leave bed
 * ({@code 0x11}/{@code 0x13}), sign editing ({@code 0x82}), map data ({@code 0x83}), note block
 * ({@code 0x36}), furnace progress ({@code 0x69}), painting ({@code 0x19}), sheep shearing
 * ({@code 0x28}), projectiles/vehicles/sand/TNT ({@code 0x17}/{@code 0x27}/{@code 0x3C}),
 * sneak/drop ({@code 0x13}/{@code 0x0E}), and broken-bed respawn ({@code 0x46 reason=0}).
 */
final class OfficialClientRareSession {
  private final OfficialClientStubs.HeadlessMinecraft mc;
  private final nb net;
  private final OfficialClientOps ops;
  private final List<String> state = new ArrayList<>();

  OfficialClientRareSession(OfficialClientStubs.HeadlessMinecraft mc, nb net,
      WireNetCounter counter, WireTickClient tick) {
    this.mc = mc;
    this.net = net;
    this.ops = new OfficialClientOps(mc, net, counter, tick);
  }

  List<String> execute() throws Exception {
    net.b(new mp(mc.k.b));
    ops.await("world-and-49-chunks", 400, () -> mc.f != null && mc.h != null && mc.r == null
        && ops.chunksLoaded(0, 0, 3) >= 49);
    ops.tick(2);
    record("stage.r01_login", "pos=" + ops.posStr() + " chunks49=" + ops.chunksLoaded(0, 0, 3));

    stageWeatherAndSleep();
    stageSignNoteFurnaceMap();
    stagePaintingSheepSneakDrop();
    stageVehiclesProjectilesTnt();
    stageBreakBedRespawnAndLogout();
    return snapshot();
  }

  private void stageWeatherAndSleep() throws Exception {
    boolean lightning = false;
    for (int i = 0; i < 280; i++) {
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

    // Sneak press + release (C2S 0x13 actions 1, 2) and look-only rotation (0x0C)
    int sneakKey = mc.z.v.b;
    Keyboard.worldlinePush(sneakKey, true, (char) 0);
    ops.tick(3);
    Keyboard.worldlinePush(sneakKey, false, (char) 0);
    ops.tick(2);
    mc.h.aS = 90.0F;
    mc.h.aT = 5.0F;
    ops.tick(2);

    // First sleep: receive S2C 0x11 Sleep then click Leave Bed (C2S 0x13 action=3)
    ops.walkToZMin(6.2D, 180.0F, 40);
    ops.walkToX(7.5D, 90.0F, 30);
    ops.clickBlock(1, 7, 70, 5, 1);
    ops.await("sleep-open", 100, () -> mc.h.u && mc.r instanceof gh);
    ops.tick(2);
    Method wake = gh.class.getDeclaredMethod("k");
    wake.setAccessible(true);
    ops.input(() -> {
      try {
        wake.invoke(mc.r);
      } catch (Exception e) {
        throw new IllegalStateException(e);
      }
    });
    ops.await("awake-after-leave", 100, () -> !mc.h.u && mc.r == null);

    // Second sleep: sleep through night -> clear weather (S2C 0x46 reason=2)
    ops.clickBlock(1, 7, 70, 5, 1);
    ops.await("sleep-full", 100, () -> mc.h.u && mc.r instanceof gh);
    ops.await("morning-clear", 220, () -> !mc.h.u && !mc.f.x.o() && mc.r == null);
    ops.tick(2);
    record("stage.r03_sleep_clear", "raining=" + mc.f.x.o() + " time=" + mc.f.x.f());
  }

  private void stageSignNoteFurnaceMap() throws Exception {
    // Hold Map (slot 3) to trigger S2C 0x83 MapData
    mc.h.c.c = 3;
    ops.tick(8);

    // Walk toward Note Block (11, 70, 6) & Furnace (12, 70, 6)
    ops.walkUntil(-90.0F, 50, () -> mc.h.aM >= 9.8D);
    ops.clickBlock(1, 11, 70, 6, 1); // Note block -> S2C 0x36
    ops.tick(2);

    // Place Sign on (12, 69, 7) top face -> GuiEditSign -> edit 4 lines -> C2S/S2C 0x82
    mc.h.c.c = 2;
    ops.tick(1);
    ops.clickBlock(1, 12, 69, 7, 1);
    ops.await("sign-gui", 80, () -> mc.r instanceof yc);
    Field signField = yc.class.getDeclaredField("i");
    signField.setAccessible(true);
    yk sign = (yk) signField.get(mc.r);
    sign.a = new String[] {"Worldline", "Proto14", "Sign", "Test"};
    ops.input(() -> mc.a((da) null));
    ops.await("sign-closed", 80, () -> mc.r == null);
    ops.tick(3);

    // Furnace smelting: Iron Ore (inv[13] -> furnace 7 -> 0), Coal (inv[14] -> furnace 8 -> 1)
    ops.clickBlock(1, 12, 70, 6, 1);
    ops.await("furnace-open", 100, () -> mc.r instanceof ov && mc.h.e.f != 0);
    int fwid = mc.h.e.f;
    ops.click(fwid, 7, 0);
    ops.click(fwid, 0, 0);
    ops.click(fwid, 8, 0);
    ops.click(fwid, 1, 0);
    ops.tick(10); // emits S2C 0x69 UpdateProgressbar
    ops.input(mc.h::r);
    ops.await("furnace-closed", 80, () -> mc.r == null && mc.h.e.f == 0);
    record("stage.r04_sign_note_furnace_map", "blockSign=" + mc.f.a(12, 70, 7));
  }

  private void stagePaintingSheepSneakDrop() throws Exception {
    // Equip Painting (inv 12 -> hotbar 8 via inv wid=0) & Sand (inv 11 -> hotbar 2)
    swapHotbar(12, 2);
    swapHotbar(11, 4);

    // Place Sand on (9, 71, 2) face 3 (+Z) over open air (9, 70, 3) -> FallingSand (0x17 type=70)
    ops.walkUntil(0.0F, 25, () -> mc.h.aO >= 5.0D);
    mc.h.c.c = 4;
    ops.tick(1);
    ops.clickBlock(1, 9, 71, 2, 3);
    ops.tick(18);

    // Walk around Sand to (5.3, 70, 12.6), face West (yaw=90) toward painting wall at x=2, y=71, z=13
    ops.walkUntil(0.0F, 30, () -> mc.h.aO >= 7.8D);
    ops.walkToX(5.5D, 90.0F, 50);
    ops.walkToZ(12.5D, 0.0F, 80);
    mc.h.c.c = 2;
    ops.tick(1);
    ops.clickBlock(1, 2, 71, 13, 5); // 0x19 EntityPainting
    ops.tick(4);

    // Shear Sheep in pit at (6, 68, 11) -> S2C 0x28 EntityMetadata
    swapHotbar(4, 4); // wait: Shears is already in hotbar[4] before swap! Restore or use swap:
    // Actually inv[4] was Shears initially and swapped into inv[11] above! Click 0 slot 11 <-> 40
    swapHotbar(11, 4);
    mc.h.c.c = 4;
    ops.tick(1);
    dl sheep = findSheep();
    if (sheep == null) {
      throw new IllegalStateException("tracked Sheep missing");
    }
    ops.clickEntity(1, sheep);
    ops.tick(4);

    // Dig abort (status=1) & item drop (status=4)
    mc.h.c.c = 0;
    ops.tick(1);
    ops.input(() -> mc.c.a(5, 69, 12, 1));
    ops.input(mc.c::a); // C2S 0x0E status=1
    mc.h.c.c = 2; // Painting leftover
    ops.tick(1);
    ops.input(() -> ((tk) mc.h).D()); // C2S 0x0E status=4
    ops.tick(4);
    record("stage.r05_painting_sheep_drop", "sandY70=" + mc.f.a(9, 70, 3));
  }

  private void stageVehiclesProjectilesTnt() throws Exception {
    // Walk to pool/rail area near (5.5, 70, 3.5)
    ops.walkToZMin(4.5D, 180.0F, 80);
    // Swap Boat (inv 9 -> hotbar 2) & Minecart (inv 10 -> hotbar 4)
    swapHotbar(9, 2);
    swapHotbar(10, 4);

    // Spawn Boat on water (3, 69, 3), mount (0x27), dismount (0x27 -1)
    mc.h.c.c = 2;
    mc.h.aS = 115.0F;
    mc.h.aT = 25.0F;
    ops.tick(2);
    ops.input(() -> ops.clickMouse(1, null));
    ops.await("boat-spawn", 60, () -> findBoat() != null);
    fz boat = findBoat();
    ops.clickEntity(1, boat);
    ops.await("boat-mount", 40, () -> mc.h.aH != null);
    ops.clickEntity(1, boat);
    ops.await("boat-dismount", 40, () -> mc.h.aH == null);

    // Spawn Minecart on rail (6, 70, 3), mount & dismount
    mc.h.c.c = 4;
    ops.tick(1);
    ops.clickBlock(1, 6, 70, 3, 1);
    ops.await("minecart-spawn", 60, () -> findCart() != null);
    yl cart = findCart();
    ops.clickEntity(1, cart);
    ops.await("cart-mount", 40, () -> mc.h.aH != null);
    ops.clickEntity(1, cart);
    ops.await("cart-dismount", 40, () -> mc.h.aH == null);

    // Bow (5), Snowball (6), Egg (7), Fishing Rod (8)
    mc.h.aS = -90.0F;
    mc.h.aT = -15.0F;
    for (int slot : new int[] {5, 6, 7, 8}) {
      mc.h.c.c = slot;
      ops.tick(2);
      ops.input(() -> ops.clickMouse(1, null));
      ops.tick(3);
    }
    ops.input(() -> ops.clickMouse(1, null)); // retract fishing rod
    ops.tick(2);

    // Ignite TNT at (15, 70, 4) with Flint & Steel (slot 1) -> 0x17 type=50 -> 0x3C Explosion
    ops.walkUntil(90.0F, 25, () -> mc.h.aM <= 5.4D);
    ops.walkUntil(180.0F, 40, () -> mc.h.aO <= 0.3D);
    ops.walkUntil(-90.0F, 60, () -> mc.h.aM >= 12.2D);
    ops.walkUntil(0.0F, 40, () -> mc.h.aO >= 4.0D);
    mc.h.c.c = 1;
    ops.tick(1);
    ops.clickBlock(0, 15, 70, 4, 1);
    ops.await("tnt-exploded", 120, () -> mc.f.a(15, 70, 4) == 0 && mc.f.a(14, 70, 4) == 0);
    ops.tick(2);
    record("stage.r06_vehicles_tnt", "tntBlock=" + mc.f.a(15, 70, 4));
  }

  private void stageBreakBedRespawnAndLogout() throws Exception {
    ops.walkUntil(90.0F, 50, () -> mc.h.aM <= 9.0D);
    ops.walkToZ(5.3D, 0.0F, 40);
    mc.N = true;
    mc.h.c.c = 0; // Gold Shovel
    mc.h.aS = 90.0F;
    mc.h.aT = 42.0F;
    ops.tick(1);
    Mouse.worldlinePush(0, true, 0, 0, 0);
    for (int i = 0; i < 25 && mc.f.a(7, 70, 5) != 0; i++) {
      ops.tick(1);
    }
    Mouse.worldlinePush(0, false, 0, 0, 0);
    ops.tick(1);
    ops.await("bed-broken", 60, () -> mc.f.a(7, 70, 5) == 0);

    ops.walkCardinal(-90.0F, 30);
    ops.walkCardinal(0.0F, 40);
    ops.input(() -> ((tk) mc.h).a("/kill"));
    ops.await("dead", 200, () -> mc.h.Y <= 0);
    ops.tick(2);
    ops.input(((tk) mc.h)::p_);
    ops.await("respawn-no-bed", 300, () -> mc.h != null && mc.h.Y == 20 && mc.r == null);
    ops.await("chunks-49-after", 300, () -> ops.chunksLoaded(0, 0, 3) >= 49);
    record("stage.r07_broken_bed_respawn", "dim=" + mc.h.m + " health=" + mc.h.Y);

    if (Display.isCreated()) {
      throw new IllegalStateException("LWJGL display became created during rare session");
    }
    ops.logout();
    record("stage.r08_logout", "clean=true headless=true");
  }

  private void swapHotbar(int invSlot, int hotbarIdx) throws Exception {
    ops.click(0, invSlot, 0);
    ops.click(0, 36 + hotbarIdx, 0);
    ops.click(0, invSlot, 0);
  }

  private dl findSheep() {
    for (Object e : mc.f.b) {
      if (e instanceof dl) {
        return (dl) e;
      }
    }
    return null;
  }

  private fz findBoat() {
    for (Object e : mc.f.b) {
      if (e instanceof fz) {
        return (fz) e;
      }
    }
    return null;
  }

  private yl findCart() {
    for (Object e : mc.f.b) {
      if (e instanceof yl) {
        return (yl) e;
      }
    }
    return null;
  }

  List<String> snapshot() {
    return java.util.Collections.unmodifiableList(new ArrayList<>(state));
  }

  private void record(String key, String value) {
    state.add(key + " " + value);
  }
}
