package worldline.b173server;
import static worldline.b173server.B173FixtureSupport.*;

import worldline.api.BlockFace;
import worldline.api.BlockPosition;
import worldline.api.BlockState;
import worldline.api.PlayerPose;
import worldline.api.RemoteChunkSnapshot;
import worldline.api.RemoteIncomingHit;
import worldline.api.RemoteInventoryView;
import worldline.api.RemoteMobMovement;
import worldline.api.RemoteMobSpawn;

/** Raised-platform zombie fixture plus one Packet8 melee absorb and food heal. */
public final class B173ArmorReductionAccess {
  public static final int[] LEATHER = {298, 299, 300, 301};
  public static final int[] IRON = {306, 307, 308, 309};
  public static final int[] DIAMOND = {310, 311, 312, 313};
  private B173ArmorReductionAccess() {
  }

  public static final class Pad {
    public final BlockPosition top, spawner;
    public final int column;
    Pad(BlockPosition top, BlockPosition spawner, int column) {
      this.top = top;
      this.spawner = spawner;
      this.column = column;
    }
  }

  public static Pad raise(B173WireClient actor, int cx, int cz) throws Exception {
    RemoteChunkSnapshot initial = actor.awaitRemoteChunk(cx, cz).chunkAt(cx, cz);
    BlockPosition top = foundation(initial, cx, cz);
    int column = 0;
    actor.selectHeldSlot(0);
    while (water(initial.blockAt(local(top.x(), cx), top.y() + 1, local(top.z(), cz)).legacyId())) {
      top = place(actor, top, BlockFace.UP, 1);
      actor.moveAndObserve(0D, 1D, 0D, 1);
      require(++column <= 15, "water column exceeded armor-reduction fixture");
    }
    for (int lift = 0; lift < 8; lift++) {
      top = place(actor, top, BlockFace.UP, 1);
      actor.moveAndObserve(0D, 1D, 0D, 1);
      column++;
    }
    actor.selectHeldSlot(1);
    for (int r = 1; r <= 3; r++) {
      for (int z = -r + 1; z < r; z++) {
        grass(actor, new BlockPosition(top.x() - r + 1, top.y(), top.z() + z), BlockFace.WEST);
        grass(actor, new BlockPosition(top.x() + r - 1, top.y(), top.z() + z), BlockFace.EAST);
      }
      for (int x = -r + 1; x < r; x++) {
        grass(actor, new BlockPosition(top.x() + x, top.y(), top.z() - r + 1), BlockFace.NORTH);
        grass(actor, new BlockPosition(top.x() + x, top.y(), top.z() + r - 1), BlockFace.SOUTH);
      }
      grass(actor, new BlockPosition(top.x() - r, top.y(), top.z() - r + 1), BlockFace.NORTH);
      grass(actor, new BlockPosition(top.x() - r, top.y(), top.z() + r - 1), BlockFace.SOUTH);
      grass(actor, new BlockPosition(top.x() + r, top.y(), top.z() - r + 1), BlockFace.NORTH);
      grass(actor, new BlockPosition(top.x() + r, top.y(), top.z() + r - 1), BlockFace.SOUTH);
    }
    actor.selectHeldSlot(0);
    for (int d = -3; d <= 3; d++) {
      wall(actor, new BlockPosition(top.x() - 3, top.y(), top.z() + d));
      wall(actor, new BlockPosition(top.x() + 3, top.y(), top.z() + d));
      wall(actor, new BlockPosition(top.x() + d, top.y(), top.z() - 3));
      wall(actor, new BlockPosition(top.x() + d, top.y(), top.z() + 3));
    }
    actor.selectHeldSlot(2);
    go(actor, BlockFace.UP.adjacent(top));
    BlockPosition spawner = place(actor, top, BlockFace.UP, 52);
    worldline.test.WorldlineSmokeAwait.observe(actor, 5);
    return new Pad(top, spawner, column);
  }

  public static RemoteMobSpawn near(B173WireClient actor, BlockPosition spawner) {
    for (int n = 0; n < 32; n++) {
      RemoteMobSpawn spawn = actor.awaitMobSpawn(54);
      double dx = spawn.x() - (spawner.x() + 0.5D), dz = spawn.z() - (spawner.z() + 0.5D);
      if (dx * dx + dz * dz <= 12.25D && Math.abs(spawn.y() - spawner.y()) <= 2D
          && spawn.legacyType() == 54 && spawn.entityId() != actor.state().entityId())
        return spawn;
    }
    throw new IllegalStateException("nearby zombie type 54 absent");
  }

  public static RemoteIncomingHit absorb(B173WireClient actor, int entity, double[] at) {
    int min = 1;
    if (actor.health() < 20)
      heal(actor);
    double floorY = actor.moveAndObserve(0D, 0D, 0D, 1).resulting().y();
    approach(actor, at[0], floorY, at[2] - 1.5D, 2.5D, false);
    for (int attempt = 0; attempt < 8; attempt++) {
      if (actor.health() < 20)
        heal(actor);
      if (actor.health() != 20)
        continue;
      for (int n = 0; n < 80 && actor.health() >= 20; n++) {
        RemoteMobMovement step = actor.channel().inbound().mobs().takeMovement(entity);
        if (step != null) {
          at[0] = step.toX();
          at[1] = step.toY();
          at[2] = step.toZ();
          approach(actor, at[0], floorY, at[2] - 1.5D, 1.2D, false);
        } else
          worldline.test.WorldlineSmokeAwait.observe(actor, 1);
      }
      int after = actor.health();
      if (after <= 0 || after >= 20)
        continue;
      RemoteIncomingHit hit = actor.awaitIncomingHit(after);
      if (hit.healthBefore() == 20 && hit.damage() >= min)
        return hit;
      heal(actor);
    }
    throw new IllegalStateException("zombie Packet8 melee absent health=" + actor.health());
  }

  public static void heal(B173WireClient actor) {
    if (actor.health() == 0)
      throw new IllegalStateException("actor died during armor reduction");
    for (int n = 0; n < 6 && actor.health() < 20; n++) {
      int food = hotbar(actor, 322);
      if (food < 36)
        food = hotbar(actor, 320);
      require(food >= 36, "heal food 322/320 absent");
      int before = actor.inventory().slot(food).item().count(), hp = actor.health();
      actor.selectHeldSlot(food - 36);
      actor.useSelectedItemInAir();
      for (int tick = 0; tick < 20; tick++) {
        worldline.test.WorldlineSmokeAwait.observe(actor, 1);
        if ((actor.inventory().slot(food).empty()
                || actor.inventory().slot(food).item().count() < before)
            && actor.health() > hp)
          break;
      }
    }
    require(actor.awaitHealth(20) == 20, "heal failed health=" + actor.health());
    worldline.test.WorldlineSmokeAwait.observe(actor, 2);
  }

  public static void settle(B173WireClient actor) {
    worldline.test.WorldlineSmokeAwait.observe(actor, 10);
  }

  public static void go(B173WireClient actor, BlockPosition p) {
    PlayerPose here = actor.moveAndObserve(0D, 0D, 0D, 1).resulting();
    while (here.y() < p.y() + 3.0D)
      here = actor.moveAndObserve(0D, Math.min(1.0D, p.y() + 3.0D - here.y()), 0D, 1).resulting();
    approach(actor, p.x() + 0.5D, p.y() + 3.0D, p.z() - 1.4D, 0.25D, true);
    here = actor.moveAndObserve(0D, 0D, 0D, 1).resulting();
    while (here.y() > p.y() + 0.1D)
      here = actor.moveAndObserve(0D, -Math.min(1.0D, here.y() - p.y()), 0D, 1).resulting();
    approach(actor, p.x() + 0.5D, p.y() + 0.0D, p.z() - 1.4D, 0.8D, true);
  }

  public static void retreat(B173WireClient actor, BlockPosition top) {
    double y = actor.moveAndObserve(0D, 0D, 0D, 1).resulting().y();
    while (y < top.y() + 4.0D)
      y = actor.moveAndObserve(0D, Math.min(1.0D, top.y() + 4.0D - y), 0D, 1).resulting().y();
    approach(actor, top.x() + 0.5D, top.y() + 4.0D, top.z() - 12.5D, 0.8D, true);
  }

  public static String cell(BlockPosition p) {
    return p.x() + ":" + p.y() + ":" + p.z() + ":52:0";
  }

  private static void approach(
      B173WireClient actor, double x, double y, double z, double reach, boolean required) {
    for (int step = 0; step < (required ? 48 : 16); step++) {
      PlayerPose here = actor.moveAndObserve(0D, 0D, 0D, 1).resulting();
      double dx = x - here.x(), dy = y - here.y(), dz = z - here.z();
      double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
      if (dist <= reach)
        return;
      double scale = Math.min(1D, 0.65D / dist);
      PlayerPose next = actor.moveAndObserve(dx * scale, dy * scale, dz * scale, 1).resulting();
      double moved = Math.hypot(next.x() - here.x(), next.z() - here.z());
      if (moved < 0.05D && Math.hypot(dx, dz) > 0.1D) {
        double hd = Math.hypot(dx, dz), sx = -dz / hd * 0.65D, sz = dx / hd * 0.65D;
        actor.moveAndObserve(sx, 0D, sz, 1);
      }
    }
    if (required)
      throw new IllegalStateException("movement cap missed armor-reduction target");
  }

  private static int hotbar(B173WireClient actor, int id) {
    RemoteInventoryView view = actor.inventory();
    for (int slot = 36; slot <= 44; slot++)
      if (!view.slot(slot).empty() && view.slot(slot).item().legacyId() == id)
        return slot;
    return -1;
  }


  private static void grass(B173WireClient actor, BlockPosition support, BlockFace face)
      throws Exception {
    place(actor, support, face, 2);
  }

  private static void wall(B173WireClient actor, BlockPosition floor) throws Exception {
    place(actor, floor, BlockFace.UP, 1);
  }

  private static BlockPosition foundation(RemoteChunkSnapshot q, int cx, int cz) {
    for (int x = 4; x <= 11; x++)
      for (int z = 4; z <= 11; z++)
        for (int y = 126; y >= 1; y--)
          if (q.blockAt(x, y, z).legacyId() == 3 && water(q.blockAt(x, y + 1, z).legacyId()))
            return new BlockPosition(cx * 16 + x, y, cz * 16 + z);
    throw new IllegalStateException("no deterministic armor-reduction foundation");
  }

  private static void require(boolean v, String m) {
    if (!v)
      throw new IllegalStateException(m);
  }
}
