package worldline.b173server;

import java.util.Random;
import worldline.api.BlockFace;
import worldline.api.BlockPosition;
import worldline.api.PlayerPose;
import worldline.api.RemoteInventoryView;
import worldline.api.RemoteMobDeath;
import worldline.api.RemoteMobMovement;
import worldline.api.RemoteMobSpawn;
import worldline.api.RemoteWorldView;

/** Extracted Packet24 type-55 take plus diamond-sword kill used by the slime-split SET. */
public final class B173SlimeAccess {
  public static final int TYPE = 55;

  private B173SlimeAccess() {
  }

  public static boolean slimeChunk(long seed, int cx, int cz) {
    Random random = new Random(seed + (long) (cx * cx * 0x4c1906) + (long) (cx * 0x5ac0db)
            + (long) (cz * cz) * 0x4307a7L + (long) (cz * 0x5f24f)
        ^ 987234911L);
    return random.nextInt(10) == 0;
  }

  public static RemoteWorldView waitChunk(B173WireClient client, int cx, int cz) {
    for (int n = 0; n < 60; n++) {
      client.sustainTicks(10);
      if (client.channel().inbound().cache().snapshot().containsChunk(cx, cz))
        return client.channel().inbound().cache().snapshot();
    }
    return client.awaitRemoteChunk(cx, cz);
  }

  public static RemoteMobSpawn takeSpawn(B173WireClient client, int type) {
    return client.channel().inbound().mobs().take(type);
  }

  public static RemoteMobSpawn hunt(B173WireClient client, int seconds, int cx, int cz) {
    for (int n = 0; n < seconds * 20; n++) {
      client.sustainTicks(1);
      RemoteMobSpawn spawn = takeSpawn(client, TYPE);
      if (ok(spawn, client) && Math.floorDiv((int) Math.floor(spawn.x()), 16) == cx
          && Math.floorDiv((int) Math.floor(spawn.z()), 16) == cz)
        return spawn;
    }
    throw new IllegalStateException("Packet24 type 55 slime absent after " + seconds + "s");
  }

  public static RemoteMobSpawn huntNear(
      B173WireClient client, int seconds, double x, double y, double z) {
    for (int n = 0; n < seconds * 20; n++) {
      heal(client);
      client.sustainTicks(1);
      RemoteMobSpawn spawn = takeSpawn(client, TYPE);
      if (ok(spawn, client) && spawn.x() >= x - 3.8D && spawn.x() <= x + 3.7D
          && spawn.z() >= z - 3.8D && spawn.z() <= z + 3.7D && Math.abs(spawn.y() - y) <= 1.5D)
        return spawn;
    }
    throw new IllegalStateException("nearby Packet24 type 55 slime absent after " + seconds + "s");
  }

  private static boolean free(RemoteWorldView view, double x, double y, double z) {
    int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
    return view.blockAt(bx, by, bz).legacyId() == 0 && view.blockAt(bx, by + 1, bz).legacyId() == 0;
  }

  private static boolean boxFree(RemoteWorldView view, double x, double y, double z) {
    int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
    return view.blockAt(bx, by - 1, bz).legacyId() != 0
        && free(view, x - 0.31D, y, z - 0.31D) && free(view, x + 0.31D, y, z - 0.31D)
        && free(view, x - 0.31D, y, z + 0.31D) && free(view, x + 0.31D, y, z + 0.31D);
  }

  private static boolean ok(RemoteMobSpawn spawn, B173WireClient client) {
    return spawn != null && spawn.legacyType() == TYPE
        && spawn.entityId() != client.state().entityId() && spawn.y() < 16D;
  }

  public static int size(B173WireClient client, RemoteMobSpawn spawn) {
    return client.channel().inbound().mobs().size(spawn.entityId());
  }

  /**
   * Counts the split's child Packet24s. EntityLiving removes a dead slime, and so spawns its children, only
   * after 20 death ticks, so the count polls past that window instead of sampling once at 20 ticks.
   */
  public static int children(
      B173WireClient client, RemoteMobSpawn parent, double px, double py, double pz) {
    int count = 0;
    for (int tick = 0; tick < 80 && count < 4; tick++) {
      client.sustainTicks(1);
      RemoteMobSpawn child;
      while ((child = takeSpawn(client, TYPE)) != null) {
        if (child.entityId() != parent.entityId() && child.legacyType() == TYPE
            && near(child, px, py, pz))
          count++;
      }
    }
    return count;
  }

  public static double[] kill(B173WireClient client, RemoteMobSpawn spawn) {
    int entity = spawn.entityId(), hits = 0;
    double x = spawn.x(), y = spawn.y(), z = spawn.z();
    if (client.channel().inbound().mobs().hurtCount(entity) > 0)
      return null;
    for (int hit = 0; hit < 16; hit++) {
      RemoteMobMovement move;
      while ((move = client.channel().inbound().mobs().takeMovement(entity)) != null) {
        x = move.toX();
        y = move.toY();
        z = move.toZ();
      }
      // Stop at Packet38 status 3: a hit inside the 20-tick death animation takes health below zero,
      // and EntitySlime splits only at exactly zero.
      if (client.channel().inbound().mobs().dying(entity) || B173ShearsAccess.peekDeath(client, entity) != null)
        break;
      close(client, x, y, z);
      if (hit == 0)
        client.sustainTicks(1, true);
      if (client.channel().inbound().mobs().hurtCount(entity) != hits)
        return null;
      if (client.channel().inbound().mobs().dying(entity)
          || B173ShearsAccess.peekDeath(client, entity) != null)
        return hits == 0 ? null : finishDeath(client, entity, x, y, z);
      strike(client, entity);
      int after = client.channel().inbound().mobs().hurtCount(entity);
      if (after > hits + 1)
        return null;
      hits = after;
    }
    return finishDeath(client, entity, x, y, z);
  }

  private static double[] finishDeath(
      B173WireClient client, int entity, double x, double y, double z) {
    if (!client.channel().inbound().mobs().dying(entity)
        && B173ShearsAccess.peekDeath(client, entity) == null)
      return null;
    RemoteMobDeath death = client.awaitMobDeath(entity);
    if (death.entityId() != entity || !death.hurtObserved())
      return null;
    RemoteMobMovement move;
    while ((move = client.channel().inbound().mobs().takeMovement(entity)) != null) {
      x = move.toX();
      y = move.toY();
      z = move.toZ();
    }
    return new double[] {x, y, z};
  }

  public static int blockId(B173WireClient client, int x, int y, int z) {
    return client.channel().inbound().cache().snapshot().blockAt(x, y, z).legacyId();
  }

  public static void mineAir(B173WireClient client, BlockPosition p) {
    int slot = find(client.inventory(), 278);
    if (slot < 36)
      throw new IllegalStateException("diamond pickaxe lost");
    client.selectHeldSlot(slot - 36);
    for (int t = 0; t < 4; t++) {
      int id = blockId(client, p.x(), p.y(), p.z());
      if (id == 0 || id == 7 || (id >= 8 && id <= 11))
        return;
      int ticks = (id == 1 || id == 4) ? 5 : (id == 3 || id == 13 ? 13 : 9);
      client.beginBreak(p);
      client.sustainTicks(ticks, true);
      client.finishBreak(p);
      for (int w = 0; w < 15 && blockId(client, p.x(), p.y(), p.z()) != 0; w++)
        client.sustainTicks(1, true);
    }
  }

  public static void putBlock(
      B173WireClient client, BlockPosition support, BlockFace face, int itemId) throws Exception {
    int slot = find(client.inventory(), itemId);
    if (slot < 36)
      throw new IllegalStateException("cave block " + itemId + " exhausted");
    client.selectHeldSlot(slot - 36);
    B173FixtureSupport.place(client, support, face, itemId);
  }

  public static void go(B173WireClient client, double x, double y, double z) {
    stepSafe(client, x, y, z, 32, 0.15D, 1);
  }

  private static void strike(B173WireClient client, int entity) {
    heal(client);
    int sword = find(client.inventory(), 268);
    if (sword < 36)
      throw new IllegalStateException("wooden sword lost");
    client.selectHeldSlot(sword - 36);
    RemoteWorldView view = client.channel().inbound().cache().snapshot();
    PlayerPose here = client.moveAndObserve(0D, 0D, 0D, 1).resulting();
    int bx = (int) Math.floor(here.x()), by = (int) Math.floor(here.y()), bz = (int) Math.floor(here.z());
    while (by > 1 && view.blockAt(bx, by - 1, bz).legacyId() == 0)
      by--;
    for (int s = 0; s < 8 && here.y() - by > 0.005D; s++)
      here = client.moveAndObserve(0D, -Math.min(0.45D, here.y() - by), 0D, 1).resulting();
    boolean onFloor = Math.abs(here.y() - by) <= 0.01D;
    if (onFloor)
      client.moveBy(0D, -0.04D, 0D);
    client.attackMob(entity);
    if (onFloor)
      client.moveBy(0D, 0.04D, 0D);
    client.sustainTicks(12, true);
  }

  private static void close(B173WireClient client, double x, double y, double z) {
    stepSafe(client, x, y, z, 12, 1.8D, 1);
  }

  private static void stepSafe(
      B173WireClient client, double x, double y, double z, int steps, double stopDist, int wait) {
    RemoteWorldView view = client.channel().inbound().cache().snapshot();
    for (int n = 0; n < steps; n++) {
      heal(client);
      PlayerPose here = client.moveAndObserve(0D, 0D, 0D, 1).resulting();
      double dx = x - here.x(), dy = y - here.y(), dz = z - here.z();
      double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
      if (dist <= stopDist)
        return;
      double s = Math.min(1D, 0.45D / dist);
      double rawMy = Math.abs(dy) < 0.05D ? 0D : dy * s;
      double mx = dx * s, my = Math.max(-0.5D, Math.min(0.5D, rawMy)), mz = dz * s;
      if (boxFree(view, here.x() + mx, here.y() + my, here.z() + mz)) {
        client.moveAndObserve(mx, my, mz, wait);
      } else if (Math.abs(mx) > 0.05D && boxFree(view, here.x() + mx, here.y(), here.z())) {
        client.moveAndObserve(mx, 0D, 0D, wait);
      } else if (Math.abs(mz) > 0.05D && boxFree(view, here.x(), here.y(), here.z() + mz)) {
        client.moveAndObserve(0D, 0D, mz, wait);
      } else if (boxFree(view, here.x(), here.y(), here.z() + 0.45D)) {
        client.moveAndObserve(0D, 0D, 0.45D, wait);
      } else if (boxFree(view, here.x() + 0.45D, here.y(), here.z())) {
        client.moveAndObserve(0.45D, 0D, 0D, wait);
      } else if (boxFree(view, here.x(), here.y(), here.z() - 0.45D)) {
        client.moveAndObserve(0D, 0D, -0.45D, wait);
      } else if (boxFree(view, here.x() - 0.45D, here.y(), here.z())) {
        client.moveAndObserve(-0.45D, 0D, 0D, wait);
      } else {
        return;
      }
    }
  }

  private static void heal(B173WireClient client) {
    int health = client.health();
    if (health == 0)
      throw new IllegalStateException("actor died during slime split");
    if (health < 1 || health > 16)
      return;
    int food = find(client.inventory(), 320);
    if (food < 36)
      return;
    client.selectHeldSlot(food - 36);
    client.useSelectedItemInAir();
    client.sustainTicks(5);
  }

  public static int find(RemoteInventoryView view, int id) {
    for (int slot = 36; slot <= 44; slot++)
      if (!view.slot(slot).empty() && view.slot(slot).item().legacyId() == id)
        return slot;
    return -1;
  }

  private static boolean near(RemoteMobSpawn child, double px, double py, double pz) {
    double dx = child.x() - px, dy = child.y() - py, dz = child.z() - pz;
    return dx * dx + dy * dy + dz * dz <= 36D;
  }
}
