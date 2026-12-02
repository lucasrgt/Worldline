import java.util.ArrayList;
import java.util.List;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * Deterministic 13-stage scripted multiplayer session driven through the untouched official
 * Beta 1.7.3 client JAR ({@code Minecraft}, {@code NetClientHandler}, {@code PlayerControllerMP},
 * {@code EntityClientPlayerMP}). Records client-observed state checkpoints after each stage.
 */
final class OfficialClientSession {
  private final OfficialClientStubs.HeadlessMinecraft mc;
  private final nb net;
  private final OfficialClientOps ops;
  private final List<String> state = new ArrayList<>();

  OfficialClientSession(OfficialClientStubs.HeadlessMinecraft mc, nb net,
      WireNetCounter counter, WireTickClient tick) {
    this.mc = mc;
    this.net = net;
    this.ops = new OfficialClientOps(mc, net, counter, tick);
  }

  List<String> execute() throws Exception {
    stageLoginAndSpawn();
    stageWalkDigPickupPlace();
    stageInventoryAndWorkbenchCraft();
    stageChatAndMobHit();
    stageIgnitePortalDeathRespawnNether();
    stageLogout();
    return java.util.Collections.unmodifiableList(new ArrayList<>(state));
  }

  private void stageLoginAndSpawn() throws Exception {
    net.b(new mp(mc.k.b));
    ops.await("login+pose", 200, () -> mc.f != null && mc.h != null && mc.r == null);
    ops.await("overworld-chunks-49", 400, () -> ops.chunksLoaded(0, 0, 3) >= 49);
    ops.await("initial-inventory", 80, () -> ops.slot(0) != null && ops.slot(0).c == 284);
    ops.await("pig-tracked", 80, () -> ops.findPig() != null);
    record("stage.01_login_spawn", "dim=" + mc.h.m + " health=" + mc.h.Y + " pos=" + ops.posStr()
        + " chunks49=" + ops.chunksLoaded(0, 0, 3) + " inv=" + ops.hotbarSummary());
  }

  private void stageWalkDigPickupPlace() throws Exception {
    ops.walkCardinal(-90.0F, 5);
    record("stage.02_walk", "pos=" + ops.posStr() + " onGround=" + mc.h.aX);

    mc.N = true;
    mc.h.aS = -90.0F;
    mc.h.aT = 62.0F;
    mc.h.c.c = 0;
    ops.tick(1);
    Mouse.worldlinePush(0, true, 0, 0, 0);
    for (int i = 0; i < 15 && mc.f.a(10, 70, 8) == 3; i++) {
      ops.tick(1);
    }
    Mouse.worldlinePush(0, false, 0, 0, 0);
    ops.tick(1);
    ops.await("dirt-broken", 300, () -> mc.f.a(10, 70, 8) == 0 && ops.hasDroppedItem());
    record("stage.03_dig", "block_10_70_8=" + mc.f.a(10, 70, 8)
        + " shovelDmg=" + ops.slot(0).i());

    ops.walkCardinal(-90.0F, 3);
    ops.await("dirt-picked-up", 400, () -> ops.countItem(3) >= 1);
    record("stage.04_pickup", "pos=" + ops.posStr() + " dirtCount=" + ops.countItem(3)
        + " inv=" + ops.hotbarSummary());

    mc.h.c.c = 1;
    // look at the top of (12, 69, 8), so the pick finds the block the click targets
    mc.h.aT = 36.0F;
    ops.tick(1);
    ops.clickBlock(1, 12, 69, 8, 1);
    ops.await("cobble-placed", 300, () -> mc.f.a(12, 70, 8) == 4);
    ops.await("cobble-decremented", 200, () -> ops.slot(1) != null && ops.slot(1).a == 7);
    record("stage.05_place",
        "block_12_70_8=" + mc.f.a(12, 70, 8) + " cobbleLeft=" + ops.slot(1).a);
  }

  private void stageInventoryAndWorkbenchCraft() throws Exception {
    ops.click(0, 38, 0);
    ops.click(0, 1, 1);
    ops.click(0, 38, 0);
    ops.await("planks-preview", 200,
        () -> mc.h.d.b(0).a() != null && mc.h.d.b(0).a().c == 5);
    ops.click(0, 0, 0);
    ops.click(0, 42, 0);
    ops.await("planks-stored", 200, () -> ops.slot(6) != null && ops.slot(6).c == 5
        && ops.slot(6).a == 4);
    record("stage.06_inv_craft_2x2", "inv=" + ops.hotbarSummary());

    ops.walkCardinal(90.0F, 8);
    mc.h.c.c = 7;
    ops.tick(1);
    ops.clickBlock(1, 8, 70, 6, 1);
    ops.await("workbench-open", 300, () -> mc.h.e.f != 0);
    int wid = mc.h.e.f;
    ops.await("workbench-synced", 200,
        () -> mc.h.e.b(43).a() != null && mc.h.e.b(43).a().c == 5);
    ops.click(wid, 43, 0);
    ops.click(wid, 1, 1);
    ops.click(wid, 4, 1);
    ops.click(wid, 43, 0);
    ops.await("sticks-preview", 200,
        () -> mc.h.e.b(0).a() != null && mc.h.e.b(0).a().c == 280);
    ops.click(wid, 0, 0);
    ops.click(wid, 44, 0);
    ops.input(mc.h::r);
    ops.tick(1);
    ops.await("sticks-stored", 200, () -> mc.h.e.f == 0 && ops.slot(7) != null
        && ops.slot(7).c == 280);
    record("stage.07_workbench_craft", "inv=" + ops.hotbarSummary());
  }

  private void stageChatAndMobHit() throws Exception {
    ops.input(() -> ((tk) mc.h).a("hello worldline wire"));
    ops.await("chat-echo", 300, () -> ops.hasChat("<WirePlayer> hello worldline wire"));
    record("stage.08_chat", "received=true");

    ops.walkCardinal(0.0F, 6);
    mc.h.c.c = 3;
    ops.tick(1);
    wh pig = ops.findPig();
    if (pig == null) {
      throw new IllegalStateException("tracked Pig missing before mob hit");
    }
    ops.clickEntity(0, pig);
    ops.tick(7);
    record("stage.09_mob_hit", "pigAlive=" + (!pig.be) + " swordDmg=" + ops.slot(3).i());
  }

  private void stageIgnitePortalDeathRespawnNether() throws Exception {
    ops.walkCardinal(180.0F, 6);
    ops.walkCardinal(90.0F, 10);
    mc.h.c.c = 4;
    ops.tick(1);
    ops.clickBlock(1, 4, 69, 8, 1);
    ops.await("portal-lit", 300, () -> mc.f.a(4, 70, 8) == 90);
    record("stage.10_portal_lit", "block_4_70_8=" + mc.f.a(4, 70, 8));

    // Step to the SE corner (still inside chunk 0,0) so death drops stay 7+ blocks from respawn.
    ops.walkCardinal(-90.0F, 30);
    ops.walkCardinal(0.0F, 24);
    ops.input(() -> ((tk) mc.h).a("/kill"));
    ops.await("player-dead", 400, () -> mc.h.Y <= 0);
    ops.tick(2);
    record("stage.11_death", "health=" + mc.h.Y);

    ops.input(((tk) mc.h)::p_);
    ops.await("player-respawned", 500, () -> mc.h != null && mc.h.Y == 20 && mc.r == null);
    ops.await("respawn-chunks-49", 400, () -> ops.chunksLoaded(0, 0, 3) >= 49);
    ops.tick(2);
    record("stage.12_respawn", "dim=" + mc.h.m + " health=" + mc.h.Y + " pos=" + ops.posStr());

    ops.walkToZ(8.2D, 0.0F, 40);
    ops.walkToX(4.8D, 90.0F, 30);
    ops.await("nether-dim", 240, () -> mc.h != null && mc.h.m == -1 && mc.r == null);
    int ncx = ((int) Math.floor(mc.h.aM)) >> 4;
    int ncz = ((int) Math.floor(mc.h.aO)) >> 4;
    ops.await("nether-chunks-49", 400, () -> ops.chunksLoaded(ncx, ncz, 3) >= 49);
    record("stage.13_nether", "dim=" + mc.h.m + " health=" + mc.h.Y + " pos=" + ops.posStr()
        + " chunks49=" + ops.chunksLoaded(ncx, ncz, 3));
  }

  private void stageLogout() throws Exception {
    if (Display.isCreated()) {
      throw new IllegalStateException("LWJGL display became created during session");
    }
    ops.logout();
    record("stage.14_logout", "clean=true headless=true");
  }

  List<String> snapshot() {
    return java.util.Collections.unmodifiableList(new ArrayList<>(state));
  }

  private void record(String key, String value) {
    state.add(key + " " + value);
  }
}
