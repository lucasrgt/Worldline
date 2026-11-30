import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * Deterministic 19-stage Minecraft 1.2.5 multiplayer session driven through the untouched official
 * 1.2.5 client JAR. Covers all 14 Beta 1.7.3 parity stages plus 1.2.5-specific XP pickup,
 * enchanting (with conditional GZIP NBT), eating & hunger, potion + milk effect add/remove, and
 * EntityVillager interaction check (confirming no trading GUI exists in 1.2.5).
 */
final class OfficialClient125Session {
  private final OfficialClient125Stubs.HeadlessMinecraft mc;
  private final adl net;
  private final OfficialClient125Ops ops;
  private final String host;
  private final int port;
  private final List<String> state = new ArrayList<>();

  OfficialClient125Session(OfficialClient125Stubs.HeadlessMinecraft mc, adl net,
      String host, int port, WireNetCounter counter, WireTickClient tick) {
    this.mc = mc;
    this.net = net;
    this.ops = new OfficialClient125Ops(mc, net, counter, tick);
    this.host = host;
    this.port = port;
  }

  List<String> execute() throws Exception {
    stageLoginAndSpawn();
    stageWalkDigPickupPlace();
    stageInventoryAndWorkbenchCraft();
    stageChatMobAndVillager();
    stageXpEnchantEatAndPotion();
    stagePortalDeathRespawnNetherLogout();
    return List.copyOf(state);
  }

  private void stageLoginAndSpawn() throws Exception {
    net.c(new jf(mc.k.b, host, port));
    ops.await("login+pose", 200, () -> mc.f != null && mc.h != null && mc.s == null);
    ops.await("overworld-chunks-49", 400, () -> ops.chunksLoaded(0, 0, 3) >= 49);
    ops.await("initial-inventory", 80, () -> ops.slot(0) != null && ops.slot(0).c == 284);
    ops.await("mobs+xp-tracked", 80,
        () -> ops.findPig() != null && ops.findVillager() != null && ops.hasXpOrb());
    record("stage.01_login_spawn", "dim=" + mc.h.aB + " health=" + mc.h.bx
        + " food=" + mc.h.as.a() + " pos=" + ops.posStr()
        + " chunks49=" + ops.chunksLoaded(0, 0, 3) + " inv=" + ops.invSummary(9));
  }

  private void stageWalkDigPickupPlace() throws Exception {
    ops.walkCardinal(-90.0F, 5);
    record("stage.02_walk", "pos=" + ops.posStr() + " onGround=" + mc.h.z);

    mc.R = true;
    mc.h.u = -90.0F;
    mc.h.v = 62.0F;
    mc.h.ap.c = 0;
    ops.tick(1);
    Mouse.worldlinePush(0, true, 0, 0, 0);
    for (int i = 0; i < 15 && mc.f.a(10, 70, 8) == 3; i++) {
      ops.tick(1);
    }
    Mouse.worldlinePush(0, false, 0, 0, 0);
    ops.tick(1);
    ops.awaitNet("dirt-broken", 300, () -> mc.f.a(10, 70, 8) == 0 && ops.hasDroppedItem());
    ops.waitServerTicks(10);
    record("stage.03_dig", "block_10_70_8=" + mc.f.a(10, 70, 8)
        + " shovelDmg=" + ops.slot(0).i());

    ops.walkCardinal(-90.0F, 4);
    ops.tick(6);
    ops.awaitNet("dirt-picked-up", 300, () -> ops.countItem(3) >= 1);
    record("stage.04_pickup", "pos=" + ops.posStr() + " dirtCount=" + ops.countItem(3)
        + " inv=" + ops.invSummary(9));

    mc.h.ap.c = 1;
    ops.tick(1);
    mc.h.ax();
    // Pass stack copy so Packet15Place always serializes pre-place count (avoids vanilla live-ref race).
    mc.c.a(mc.h, mc.f, ops.slot(1).k(), 12, 69, 8, 1);
    ops.awaitNet("cobble-placed", 300, () -> mc.f.a(12, 70, 8) == 4);
    ops.awaitNet("cobble-decremented", 200, () -> ops.slot(1) != null && ops.slot(1).a == 7);
    record("stage.05_place",
        "block_12_70_8=" + mc.f.a(12, 70, 8) + " cobbleLeft=" + ops.slot(1).a);
  }

  private void stageInventoryAndWorkbenchCraft() throws Exception {
    ops.click(0, 38, 0);
    ops.click(0, 1, 1);
    ops.click(0, 38, 0);
    ops.awaitNet("planks-preview", 200,
        () -> mc.h.aq.b(0).b() != null && mc.h.aq.b(0).b().c == 5);
    ops.click(0, 0, 0);
    ops.click(0, 9, 0);
    ops.awaitNet("planks-stored", 200,
        () -> ops.slot(9) != null && ops.slot(9).c == 5 && ops.slot(9).a == 4);
    record("stage.06_inv_craft_2x2", "inv=" + ops.invSummary(12));

    ops.walkCardinal(90.0F, 8);
    mc.h.ap.c = 8;
    ops.tick(1);
    mc.c.a(mc.h, mc.f, null, 8, 70, 6, 1);
    ops.awaitNet("workbench-open", 300, () -> mc.h.ar.f != 0);
    int wid = mc.h.ar.f;
    ops.awaitNet("workbench-synced", 200,
        () -> mc.h.ar.b(10).b() != null && mc.h.ar.b(10).b().c == 5);
    ops.tick(2);
    ops.click(wid, 10, 0);
    ops.click(wid, 1, 1);
    ops.click(wid, 4, 1);
    ops.click(wid, 10, 0);
    ops.awaitNet("sticks-preview", 200,
        () -> mc.h.ar.b(0).b() != null && mc.h.ar.b(0).b().c == 280);
    ops.click(wid, 0, 0);
    ops.click(wid, 11, 0);
    mc.h.af();
    ops.tick(4);
    ops.waitServerTicks(2);
    ops.awaitNet("sticks-stored", 200, () -> mc.h.ar.f == 0
        && ops.slot(10) != null && ops.slot(10).c == 280);
    record("stage.07_workbench_craft", "inv=" + ops.invSummary(12));
  }

  private void stageChatMobAndVillager() throws Exception {
    ((ahv) mc.h).a("hello worldline wire");
    ops.awaitNet("chat-echo", 300, () -> ops.hasChat("<WirePlayer> hello worldline wire"));
    record("stage.08_chat", "received=true");

    ops.walkCardinal(0.0F, 6);
    mc.h.ap.c = 3;
    ops.tick(1);
    qr pig = ops.findPig();
    if (pig == null) {
      throw new IllegalStateException("tracked Pig missing before mob hit");
    }
    mc.h.ax();
    mc.c.b(mc.h, pig);
    ops.tick(8);
    record("stage.09_mob_hit", "pigAlive=" + (!pig.G) + " swordDmg=" + ops.slot(3).i());

    ops.walkUntil(90.0F, 30, () -> mc.h.o <= 6.6D);
    ed villager = ops.findVillager();
    if (villager == null) {
      throw new IllegalStateException("tracked Villager missing");
    }
    mc.c.a(mc.h, villager);
    ops.tick(2);
    record("stage.10_villager_check", "profession=" + villager.u()
        + " windowOpened=" + (mc.h.ar.f != 0));
  }

  private void stageXpEnchantEatAndPotion() throws Exception {
    ops.walkUntil(90.0F, 20, () -> mc.h.o <= 5.6D);
    ops.walkUntil(180.0F, 45, () -> mc.h.q <= 4.7D);
    ops.walkUntil(90.0F, 40, () -> mc.h.o <= 2.3D);
    ops.tick(12);
    ops.awaitNet("xp-collected", 300, () -> mc.h.aU >= 4);
    record("stage.11_xp_pickup", "level=" + mc.h.aU + " total=" + mc.h.aV);

    ops.walkUntil(-90.0F, 40, () -> mc.h.o >= 5.5D);
    ops.walkUntil(0.0F, 40, () -> mc.h.q >= 6.4D);
    mc.c.a(mc.h, mc.f, null, 7, 70, 6, 1);
    ops.awaitNet("enchant-open", 300, () -> mc.h.ar instanceof gm && mc.h.ar.f != 0);
    int wid = mc.h.ar.f;
    gm ench = (gm) mc.h.ar;
    ops.awaitNet("enchant-synced", 200,
        () -> mc.h.ar.b(31).b() != null && mc.h.ar.b(31).b().c == 272);
    ops.tick(2);
    ops.click(wid, 31, 0);
    ops.click(wid, 0, 0);
    ops.awaitNet("enchant-levels", 200, () -> ench.c[0] > 0);
    int levelBefore = mc.h.aU;
    ((rk) mc.c).a(wid, 0);
    ops.tick(3);
    ops.awaitNet("enchant-applied", 300,
        () -> mc.h.ar.b(0).b() != null && mc.h.ar.b(0).b().o() != null && mc.h.aU < levelBefore);
    ops.click(wid, 0, 0);
    ops.click(wid, 31, 0);
    // Let vanilla 40-tick World.saveWorld (ItemStack.writeToNBT -> setTag("tag")) settle before close.
    ops.await("enchant-nbt-tag", 60, () -> ops.slot(3) != null && ops.slot(3).o() != null
        && "tag".equals(ops.slot(3).o().c()));
    mc.h.af();
    ops.tick(4);
    ops.waitServerTicks(2);
    ops.awaitNet("enchant-closed", 200, () -> mc.h.ar.f == 0
        && ops.slot(3) != null && ops.slot(3).o() != null);
    record("stage.12_enchant", "levelAfter=" + mc.h.aU + " enchanted=" + ops.slot(3).u());

    ops.consumeHeld(5);
    ops.awaitNet("bread-eaten", 200, () -> mc.h.as.a() == 19);
    record("stage.13_eat_hunger", String.format(Locale.ROOT,
        "food=%d sat=%.1f", mc.h.as.a(), mc.h.as.d()));

    ops.consumeHeld(6);
    ops.awaitNet("potion-effect", 200, () -> !mc.h.bS.isEmpty());
    int effectsAfterDrink = mc.h.bS.size();
    ops.consumeHeld(7);
    ops.awaitNet("potion-cleared", 200, () -> mc.h.bS.isEmpty());
    record("stage.14_potion", "afterDrink=" + effectsAfterDrink
        + " afterMilk=" + mc.h.bS.size() + " bucketId=" + ops.slot(7).c);
  }

  private void stagePortalDeathRespawnNetherLogout() throws Exception {
    ops.walkUntil(0.0F, 30, () -> mc.h.q >= 7.8D);
    mc.h.ap.c = 4;
    ops.tick(1);
    mc.h.ax();
    mc.c.a(mc.h, mc.f, ops.slot(4).k(), 4, 69, 8, 1);
    ops.awaitNet("portal-lit", 300, () -> mc.f.a(4, 70, 8) == 90 && ops.slot(4).i() == 1);
    record("stage.15_portal_lit", "block_4_70_8=" + mc.f.a(4, 70, 8));

    ops.walkUntil(-90.0F, 45, () -> mc.h.o >= 11.4D);
    ops.walkUntil(0.0F, 45, () -> mc.h.q >= 13.4D);
    if (mc.h.o < 11.0D || mc.h.q < 13.0D) {
      throw new IllegalStateException("failed to enter SE death alcove: pos=" + ops.posStr());
    }
    ((ahv) mc.h).a("/kill");
    ops.tick(1);
    ops.awaitNet("player-dead", 400, () -> mc.h.bx <= 0);
    ops.waitServerTicks(2);
    record("stage.16_death", "health=" + mc.h.bx);

    ((ahv) mc.h).ag();
    ops.awaitNet("player-respawned", 500, () -> mc.h != null && mc.h.bx == 20 && mc.s == null);
    ops.await("respawn-chunks-49", 400, () -> ops.chunksLoaded(0, 0, 3) >= 49);
    ops.tick(2);
    record("stage.17_respawn", "dim=" + mc.h.aB + " health=" + mc.h.bx + " pos=" + ops.posStr());

    ops.walkUntil(0.0F, 40, () -> mc.h.q >= 8.2D);
    ops.walkUntil(90.0F, 30, () -> mc.h.o <= 4.8D);
    ops.await("nether-dim", 240, () -> mc.h != null && mc.h.aB == -1 && mc.s == null);
    int ncx = ((int) Math.floor(mc.h.o)) >> 4;
    int ncz = ((int) Math.floor(mc.h.q)) >> 4;
    ops.await("nether-chunks-49", 400, () -> ops.chunksLoaded(ncx, ncz, 3) >= 49);
    record("stage.18_nether", "dim=" + mc.h.aB + " health=" + mc.h.bx + " pos=" + ops.posStr()
        + " chunks49=" + ops.chunksLoaded(ncx, ncz, 3));

    if (Display.isCreated()) {
      throw new IllegalStateException("LWJGL display became created during 1.2.5 session");
    }
    ops.logout();
    record("stage.19_logout", "clean=true headless=true");
  }

  List<String> snapshot() {
    return List.copyOf(state);
  }

  private void record(String key, String value) {
    state.add(key + " " + value);
  }
}
