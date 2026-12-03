package worldline.b173server;

import java.util.Random;
import worldline.api.PlayerPose;
import worldline.api.RemoteDroppedItem;
import worldline.api.RemoteInventoryView;
import worldline.api.RemoteItemStack;
import worldline.api.RemoteMobDeath;
import worldline.api.RemoteMobMovement;
import worldline.api.RemoteMobSpawn;
import worldline.api.RemoteWorldView;

/** Packet24 type-55 take, diamond-sword kill, and Packet21 slimeball 341 peek. */
public final class B173SlimeballAccess {
  public static final int TYPE = 55, BALL = 341;

  private B173SlimeballAccess() {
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

  public static RemoteMobSpawn huntNear(
      B173WireClient client, int seconds, double x, double y, double z) {
    for (int n = 0; n < seconds * 20; n++) {
      heal(client);
      client.sustainTicks(1);
      RemoteMobSpawn spawn = client.channel().inbound().mobs().take(TYPE);
      if (ok(spawn, client)) {
        double dx = spawn.x() - x, dy = spawn.y() - y, dz = spawn.z() - z;
        if (dx * dx + dy * dy + dz * dz <= 81D)
          return spawn;
      }
    }
    throw new IllegalStateException("nearby Packet24 type 55 slime absent after " + seconds + "s");
  }

  private static boolean free(RemoteWorldView view, double x, double y, double z) {
    int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
    return view.blockAt(bx, by, bz).legacyId() == 0 && view.blockAt(bx, by + 1, bz).legacyId() == 0;
  }

  private static boolean safeFloor(RemoteWorldView view, double x, double y, double z) {
    int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
    int b1 = view.blockAt(bx, by - 1, bz).legacyId();
    int b2 = view.blockAt(bx, by - 2, bz).legacyId();
    if (b1 == 8 || b1 == 9 || b1 == 10 || b1 == 11 || b2 == 10 || b2 == 11)
      return false;
    return b1 != 0 || b2 != 0;
  }

  private static boolean boxFree(RemoteWorldView view, double x, double y, double z) {
    return safeFloor(view, x, y, z)
        && free(view, x - 0.31D, y, z - 0.31D) && free(view, x + 0.31D, y, z - 0.31D)
        && free(view, x - 0.31D, y, z + 0.31D) && free(view, x + 0.31D, y, z + 0.31D);
  }

  public static RemoteDroppedItem ball(B173WireClient client) {
    for (int n = 1; n <= 2; n++) {
      RemoteDroppedItem item = client.peekDroppedItem(new RemoteItemStack(BALL, n, 0));
      if (item != null)
        return item;
    }
    return null;
  }

  private static boolean ok(RemoteMobSpawn spawn, B173WireClient client) {
    return spawn != null && spawn.legacyType() == TYPE
        && spawn.entityId() != client.state().entityId() && spawn.y() < 16D;
  }

  public static int size(B173WireClient client, RemoteMobSpawn spawn) {
    return client.channel().inbound().mobs().size(spawn.entityId());
  }

  public static double[] kill(B173WireClient client, RemoteMobSpawn spawn) {
    int entity = spawn.entityId();
    double x = spawn.x(), y = spawn.y(), z = spawn.z();
    for (int hit = 0; hit < 16; hit++) {
      RemoteMobMovement move;
      while ((move = client.channel().inbound().mobs().takeMovement(entity)) != null) {
        x = move.toX();
        y = move.toY();
        z = move.toZ();
      }
      close(client, x, y, z);
      if (B173ShearsAccess.peekDeath(client, entity) != null)
        break;
      strike(client, entity);
      if (B173ShearsAccess.peekDeath(client, entity) != null)
        break;
    }
    if (B173ShearsAccess.peekDeath(client, entity) == null)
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

  public static void go(B173WireClient client, double x, double y, double z) {
    stepSafe(client, x, y, z, 32, 1.5D, 1);
  }

  private static void strike(B173WireClient client, int entity) {
    heal(client);
    int sword = find(client.inventory(), 276);
    if (sword < 36)
      throw new IllegalStateException("diamond sword lost");
    client.selectHeldSlot(sword - 36);
    client.attackMob(entity);
    for (int t = 0; t < 10 && B173ShearsAccess.peekDeath(client, entity) == null; t++) {
      client.sustainTicks(1);
      heal(client);
    }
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
      double s = Math.min(1D, 0.65D / dist);
      double mx = dx * s, my = Math.max(-0.5D, Math.min(0.5D, dy * s)), mz = dz * s;
      if (boxFree(view, here.x() + mx, here.y() + my, here.z() + mz)) {
        client.moveAndObserve(mx, my, mz, wait);
      } else if (Math.abs(mx) > 0.05D && boxFree(view, here.x() + mx, here.y(), here.z())) {
        client.moveAndObserve(mx, 0D, 0D, wait);
      } else if (Math.abs(mz) > 0.05D && boxFree(view, here.x(), here.y(), here.z() + mz)) {
        client.moveAndObserve(0D, 0D, mz, wait);
      } else if (boxFree(view, here.x(), here.y(), here.z() + 0.65D)) {
        client.moveAndObserve(0D, 0D, 0.65D, wait);
      } else if (boxFree(view, here.x() + 0.65D, here.y(), here.z())) {
        client.moveAndObserve(0.65D, 0D, 0D, wait);
      } else {
        return;
      }
    }
  }

  private static void heal(B173WireClient client) {
    for (int n = 0; n < 3; n++) {
      int health = client.health();
      if (health == 0)
        throw new IllegalStateException("actor died during slimeball set");
      if (health >= 20)
        return;
      int food = find(client.inventory(), 322);
      if (food < 36)
        return;
      client.selectHeldSlot(food - 36);
      client.useSelectedItemInAir();
      client.sustainTicks(5);
    }
  }

  public static int find(RemoteInventoryView view, int id) {
    for (int slot = 36; slot <= 44; slot++)
      if (!view.slot(slot).empty() && view.slot(slot).item().legacyId() == id)
        return slot;
    return -1;
  }
}
