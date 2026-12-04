package worldline.b173server;
import static worldline.b173server.B173FixtureSupport.*;

import worldline.api.BlockFace;
import worldline.api.BlockPosition;
import worldline.api.PlayerPose;
import worldline.api.RemoteChunkSnapshot;
import worldline.api.RemoteInventoryView;
import worldline.api.RemoteMobDeath;
import worldline.api.RemoteMobMovement;
import worldline.api.RemoteMobSpawn;

/** Smoke-only spider-platform combat, movement, heal, and lookup helpers. */
public final class B173SpiderStringAccess {
  private B173SpiderStringAccess() {
  }

  public static RemoteMobSpawn near(B173WireClient a, int type, BlockPosition p) {
    for (int n = 0; n < 64; n++) {
      RemoteMobSpawn s = a.awaitMobSpawn(type);
      double dx = Math.abs(s.x() - (p.x() + 0.5D)), dz = Math.abs(s.z() - (p.z() + 0.5D));
      if (dx <= 3.8D && dz <= 3.8D && s.y() >= p.y() - 0.5D && s.y() <= p.y() + 3.0D)
        return s;
    }
    throw new IllegalStateException("nearby spider type " + type + " absent");
  }

  public static void go(B173WireClient a, BlockPosition top) {
    step(a, top.x() + 0.5D, top.y() + 2.1D, top.z() - 1.5D, top);
  }

  public static boolean kill(B173WireClient a, RemoteMobSpawn spawn, BlockPosition top) {
    int entity = spawn.entityId();
    double x = spawn.x(), y = spawn.y(), z = spawn.z();
    for (int hit = 0; hit < 16; hit++) {
      RemoteMobMovement m;
      while ((m = a.pollMobMovement(entity)) != null) {
        x = m.toX();
        y = m.toY();
        z = m.toZ();
      }
      step(a, x, Math.max(y + 1.0D, top.y() + 2.1D), z, top);
      if (B173ShearsAccess.peekDeath(a, entity) != null)
        break;
      strike(a, entity);
      if (B173ShearsAccess.peekDeath(a, entity) != null)
        break;
    }
    if (B173ShearsAccess.peekDeath(a, entity) == null)
      return false;
    RemoteMobDeath death = a.awaitMobDeath(entity);
    require(death.entityId() == entity && death.hurtObserved(), "spider death drift");
    return true;
  }

  public static void step(
      B173WireClient a, double x, double y, double z, BlockPosition top) {
    double minX = top.x() - 2.0D, maxX = top.x() + 3.0D;
    double minZ = top.z() - 2.0D, maxZ = top.z() + 3.0D;
    double tx = Math.max(minX, Math.min(maxX, x));
    double tz = Math.max(minZ, Math.min(maxZ, z));
    double over = top.y() + 2.1D;
    for (int n = 0; n < 24; n++) {
      heal(a);
      PlayerPose here = a.moveAndObserve(0D, 0D, 0D, 1).resulting();
      double dx = tx - here.x(), dy = Math.max(over, y) - here.y(), dz = tz - here.z();
      double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
      if (dist <= 0.3D)
        return;
      if (here.y() < over - 0.1D && Math.hypot(dx, dz) > 0.2D) {
        double lift = Math.min(0.65D, over - here.y());
        a.moveAndObserve(0D, lift, 0D, 1);
        continue;
      }
      double s = Math.min(1D, 0.65D / dist);
      a.moveAndObserve(dx * s, dy * s, dz * s, 1);
    }
  }

  public static int find(RemoteInventoryView view, int id) {
    for (int slot = 36; slot <= 44; slot++)
      if (!view.slot(slot).empty() && view.slot(slot).item().legacyId() == id)
        return slot;
    return -1;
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
    throw new IllegalStateException("no deterministic spider-string foundation");
  }

  private static void strike(B173WireClient a, int entity) {
    heal(a);
    int sword = find(a.inventory(), 276);
    require(sword >= 36, "diamond sword lost");
    a.selectHeldSlot(sword - 36);
    a.attackMob(entity);
    worldline.test.WorldlineSmokeAwait.observe(a, 20);
    heal(a);
  }

  private static void heal(B173WireClient a) {
    int h = a.health();
    if (h == 0)
      throw new IllegalStateException("actor died during spider string");
    if (h >= 20)
      return;
    int food = find(a.inventory(), 320);
    if (food < 36)
      return;
    a.selectHeldSlot(food - 36);
    a.useSelectedItemInAir();
    worldline.test.WorldlineSmokeAwait.observe(a, 5);
  }

  private static void require(boolean v, String m) {
    if (!v)
      throw new IllegalStateException(m);
  }
}
