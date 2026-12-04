package worldline.b173server;
import static worldline.b173server.B173FixtureSupport.*;

import worldline.api.BlockFace;
import worldline.api.BlockPosition;
import worldline.api.PlayerPose;
import worldline.api.RemoteChunkSnapshot;
import worldline.api.RemoteInventoryView;
import worldline.api.RemoteMobMovement;
import worldline.api.RemoteMobSpawn;

/** Smoke-only view of EntitySheep data-watcher index 16 and sheep approach. */
public final class B173SheepStateAccess {
  private B173SheepStateAccess() {
  }

  public static int metadata(B173WireClient client, int entity) {
    if (client == null || entity < 0)
      throw new IllegalArgumentException("invalid sheep state request");
    return client.channel().inbound().mobs().size(entity);
  }

  public static int awaitMetadata(B173WireClient client, int entity, int expected) {
    for (int tick = 0; tick < 80; tick++) {
      int value = metadata(client, entity);
      if (value == expected)
        return value;
      client.sustainTicks(1);
    }
    throw new IllegalStateException("sheep metadata did not reach " + expected);
  }

  public static RemoteMobSpawn[] pair(B173WireClient a, BlockPosition top, int targetMeta) {
    RemoteMobSpawn target = null, control = null;
    for (int n = 0; n < 32 && (target == null || control == null); n++) {
      RemoteMobSpawn s = a.awaitMobSpawn(91);
      if (!onPad(s, top))
        continue;
      int m = metadata(a, s.entityId());
      if (targetMeta < 0) {
        if (target == null)
          target = s;
        else if (control == null && s.entityId() != target.entityId())
          control = s;
      } else if (target == null && m == targetMeta) {
        target = s;
      } else if (control == null && m == 0) {
        control = s;
      }
    }
    if (target == null || control == null || target.entityId() == control.entityId())
      throw new IllegalStateException("platform sheep Packet24 pair absent");
    return new RemoteMobSpawn[] {target, control};
  }

  private static boolean onPad(RemoteMobSpawn s, BlockPosition top) {
    double dx = s.x() - (top.x() + 0.5D), dz = s.z() - (top.z() + 0.5D);
    return dx * dx + dz * dz <= 36D && Math.abs(s.y() - top.y()) <= 4D;
  }

  public static void approach(B173WireClient a, RemoteMobSpawn mob) {
    double x = mob.x(), y = mob.y(), z = mob.z();
    for (int step = 0; step < 32; step++) {
      RemoteMobMovement move;
      while ((move = a.pollMobMovement(mob.entityId())) != null) {
        x = move.toX();
        y = move.toY();
        z = move.toZ();
      }
      PlayerPose here = a.moveAndObserve(0D, 0D, 0D, 1).resulting();
      double dx = x - here.x(), dy = y + 1D - here.y(), dz = z - here.z(),
             d = Math.sqrt(dx * dx + dy * dy + dz * dz);
      if (d <= 2.5D)
        return;
      double s = Math.min(1D, 0.65D / d);
      a.moveAndObserve(dx * s, dy * s, dz * s, 1);
    }
  }

  public static void dye(B173WireClient a, RemoteMobSpawn mob, int damage) {
    int slot = find(a.inventory(), 351, damage);
    require(slot >= 36, "red dye absent");
    a.selectHeldSlot(slot - 36);
    approach(a, mob);
    B173ShearsAccess.dyeMob(a, mob.entityId());
    worldline.test.WorldlineSmokeAwait.observe(a, 5);
  }

  public static void shear(B173WireClient a, RemoteMobSpawn mob) {
    int slot = find(a.inventory(), 359, -1);
    require(slot >= 36, "shears absent");
    a.selectHeldSlot(slot - 36);
    approach(a, mob);
    B173ShearsAccess.useOnMob(a, mob.entityId());
    worldline.test.WorldlineSmokeAwait.observe(a, 5);
  }

  public static void grass(B173WireClient a, BlockPosition support, BlockFace face)
      throws Exception {
    place(a, support, face, 2);
  }

  public static BlockPosition foundation(RemoteChunkSnapshot q, int cx, int cz) {
    for (int x = 4; x <= 11; x++)
      for (int z = 4; z <= 11; z++)
        for (int y = 126; y >= 1; y--)
          if (q.blockAt(x, y, z).legacyId() == 3 && water(q.blockAt(x, y + 1, z).legacyId()))
            return new BlockPosition(cx * 16 + x, y, cz * 16 + z);
    throw new IllegalStateException("no deterministic M506 foundation");
  }

  private static int find(RemoteInventoryView view, int id, int damage) {
    for (int slot = 36; slot <= 44; slot++)
      if (!view.slot(slot).empty() && view.slot(slot).item().legacyId() == id
          && (damage < 0 || view.slot(slot).item().damage() == damage))
        return slot;
    return -1;
  }

  private static void require(boolean v, String m) {
    if (!v)
      throw new IllegalStateException(m);
  }
}
