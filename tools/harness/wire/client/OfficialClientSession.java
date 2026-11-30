import java.util.ArrayList;
import java.util.List;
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

  OfficialClientSession(OfficialClientStubs.HeadlessMinecraft mc, nb net) {
    this.mc = mc;
    this.net = net;
    this.ops = new OfficialClientOps(mc, net);
  }

  List<String> execute() throws Exception {
    stageLoginAndSpawn();
    stageWalkDigPickupPlace();
    stageInventoryAndWorkbenchCraft();
    stageChatAndMobHit();
    stageIgnitePortalDeathRespawnNether();
    stageLogout();
    return List.copyOf(state);
  }

  private void stageLoginAndSpawn() throws Exception {
    net.b(new mp(mc.k.b));
    ops.await("login+pose", 200, () -> mc.f != null && mc.h != null && mc.r == null);
    ops.await("overworld-chunks-49", 400, () -> ops.chunksLoaded(0, 0, 3) >= 49);
    ops.await("initial-inventory", 80, () -> ops.slot(0) != null && ops.slot(0).c == 277);
    ops.await("pig-tracked", 80, () -> ops.findPig() != null);
    record("stage.01_login_spawn", "dim=" + mc.h.m + " health=" + mc.h.Y + " pos=" + ops.posStr()
        + " chunks49=" + ops.chunksLoaded(0, 0, 3) + " inv=" + ops.hotbarSummary());
  }

  private void stageWalkDigPickupPlace() throws Exception {
    ops.walkCardinal(-90.0F, 5);
    record("stage.02_walk", "pos=" + ops.posStr() + " onGround=" + mc.h.aX);

    mc.h.aS = -90.0F;
    mc.h.aT = 20.0F;
    mc.h.c.c = 0;
    ops.tick(1);
    mc.h.J();
    mc.c.a(2, 70, 0, 4);
    for (int i = 0; i < 12 && mc.f.a(2, 70, 0) == 3; i++) {
      ops.tick(1);
      mc.c.c(2, 70, 0, 4);
    }
    ops.await("dirt-broken", 60, () -> mc.f.a(2, 70, 0) == 0);
    record("stage.03_dig", "block_2_70_0=" + mc.f.a(2, 70, 0) + " shovelDmg=" + ops.slot(0).i());

    ops.walkCardinal(-90.0F, 6);
    ops.await("dirt-picked-up", 80, () -> ops.countItem(3) >= 1);
    record("stage.04_pickup", "pos=" + ops.posStr() + " dirtCount=" + ops.countItem(3)
        + " inv=" + ops.hotbarSummary());

    mc.h.c.c = 1;
    ops.tick(1);
    mc.h.J();
    mc.c.a(mc.h, mc.f, ops.slot(1), 3, 69, 0, 1);
    ops.await("cobble-placed", 60, () -> mc.f.a(3, 70, 0) == 4);
    ops.await("cobble-decremented", 40, () -> ops.slot(1) != null && ops.slot(1).a == 7);
    record("stage.05_place",
        "block_3_70_0=" + mc.f.a(3, 70, 0) + " cobbleLeft=" + ops.slot(1).a);
  }

  private void stageInventoryAndWorkbenchCraft() throws Exception {
    ops.click(0, 38, 0);
    ops.click(0, 1, 1);
    ops.click(0, 38, 0);
    ops.await("planks-preview", 40, () -> mc.h.d.b(0).a() != null && mc.h.d.b(0).a().c == 5);
    ops.click(0, 0, 0);
    ops.click(0, 42, 0);
    ops.await("planks-stored", 40, () -> ops.slot(6) != null && ops.slot(6).c == 5
        && ops.slot(6).a == 4);
    record("stage.06_inv_craft_2x2", "inv=" + ops.hotbarSummary());

    ops.walkCardinal(90.0F, 11);
    mc.h.c.c = 7;
    ops.tick(1);
    mc.c.a(mc.h, mc.f, null, 0, 70, -2, 1);
    ops.await("workbench-open", 60, () -> mc.h.e.f != 0);
    int wid = mc.h.e.f;
    ops.await("workbench-synced", 40, () -> mc.h.e.b(43).a() != null && mc.h.e.b(43).a().c == 5);
    ops.click(wid, 43, 0);
    ops.click(wid, 1, 1);
    ops.click(wid, 4, 1);
    ops.click(wid, 43, 0);
    ops.await("sticks-preview", 40, () -> mc.h.e.b(0).a() != null && mc.h.e.b(0).a().c == 280);
    ops.click(wid, 0, 0);
    ops.click(wid, 44, 0);
    mc.h.r();
    ops.await("sticks-stored", 40, () -> mc.h.e.f == 0 && ops.slot(7) != null
        && ops.slot(7).c == 280);
    record("stage.07_workbench_craft", "inv=" + ops.hotbarSummary());
  }

  private void stageChatAndMobHit() throws Exception {
    ((tk) mc.h).a("hello worldline wire");
    ops.await("chat-echo", 60, () -> ops.hasChat("<WirePlayer> hello worldline wire"));
    record("stage.08_chat", "received=true");

    ops.walkCardinal(0.0F, 6);
    mc.h.c.c = 3;
    ops.tick(1);
    wh pig = ops.findPig();
    if (pig == null) {
      throw new IllegalStateException("tracked Pig missing before mob hit");
    }
    mc.h.J();
    mc.c.b(mc.h, pig);
    ops.tick(8);
    record("stage.09_mob_hit", "pigAlive=" + (!pig.be) + " swordDmg=" + ops.slot(3).i());
  }

  private void stageIgnitePortalDeathRespawnNether() throws Exception {
    ops.walkCardinal(180.0F, 6);
    ops.walkCardinal(90.0F, 10);
    mc.h.c.c = 4;
    ops.tick(1);
    mc.h.J();
    mc.c.a(mc.h, mc.f, ops.slot(4), -4, 69, 0, 1);
    ops.await("portal-lit", 60, () -> mc.f.a(-4, 70, 0) == 90);
    record("stage.10_portal_lit", "block_m4_70_0=" + mc.f.a(-4, 70, 0));

    ((tk) mc.h).a("/kill");
    ops.await("player-dead", 80, () -> mc.h.Y <= 0);
    ops.tick(4);
    record("stage.11_death", "health=" + mc.h.Y);

    ((tk) mc.h).p_();
    ops.await("player-respawned", 100, () -> mc.h != null && mc.h.Y == 20 && mc.r == null);
    ops.tick(2);
    record("stage.12_respawn", "dim=" + mc.h.m + " health=" + mc.h.Y + " pos=" + ops.posStr());

    ops.walkToZ(0.5D, 0.0F, 40);
    ops.walkToX(-3.7D, 90.0F, 30);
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
    mc.f.q();
    BoundedSleep.millis(120);
    net.b();
    record("stage.14_logout", "clean=true headless=true");
  }

  private void record(String key, String value) {
    state.add(key + " " + value);
  }
}
