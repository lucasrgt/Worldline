package worldline.b173server;

import java.nio.file.Path;
import worldline.api.BlockPosition;
import worldline.api.PlayerPose;
import worldline.api.RemoteInventoryView;
import worldline.api.RemoteMobMovement;
import worldline.api.RemoteMobSpawn;

/** Smoke-local Packet7 nonlethal wood-sword attack and Packet38 tame-absent wait. */
public final class B173WolfAngerAccess {
  public static final int TYPE = 95, SWORD = 268, BONE = 352;

  private B173WolfAngerAccess() {
  }

  public static void retarget(Path directory, BlockPosition spawner) {
    B173SpawnerSeed.wolf(directory, spawner);
  }

  public static RemoteMobSpawn anger(
      B173WireClient client, BlockPosition spawner, BlockPosition top) {
    if (count(client.inventory(), BONE) > 0)
      throw new IllegalStateException("bone 352 present; wolf-anger-set must not feed bone");
    StringBuilder why = new StringBuilder();
    for (int n = 0; n < 16; n++) {
      RemoteMobSpawn spawn = near(client, spawner, top);
      String result = strikeAndWait(client, spawn, top);
      if (result == null)
        return spawn;
      why.append(" n").append(n).append("=e").append(spawn.entityId()).append(':').append(result);
    }
    throw new IllegalStateException(
        "wolf Packet8 hostility absent after bounded Packet7 strikes" + why);
  }

  public static int tame(B173WireClient client, int entity) {
    return client.channel().inbound().mobs().takeTame(entity);
  }

  private static RemoteMobSpawn near(
      B173WireClient client, BlockPosition spawner, BlockPosition top) {
    for (int n = 0; n < 32; n++) {
      RemoteMobSpawn spawn = client.awaitMobSpawn(TYPE);
      if (spawn.legacyType() != TYPE || spawn.entityId() == client.state().entityId())
        throw new IllegalStateException("wolf Packet24 type 95 identity drift");
      double dx = spawn.x() - (top.x() + 0.5D), dz = spawn.z() - (top.z() + 0.5D);
      if (Math.abs(dx) <= 2.5D && Math.abs(dz) <= 2.5D && Math.abs(spawn.y() - spawner.y()) <= 2D)
        return spawn;
    }
    throw new IllegalStateException("nearby wolf type 95 absent");
  }

  private static String strikeAndWait(
      B173WireClient client, RemoteMobSpawn spawn, BlockPosition top) {
    int entity = spawn.entityId();
    double x = spawn.x(), y = spawn.y(), z = spawn.z();
    close(client, top, x, z, 1.5D);
    int before = client.health();
    if (before < 1 || before > 20)
      throw new IllegalStateException("actor health absent before wolf hostility");
    strike(client, entity);
    if (tame(client, entity) >= 0)
      throw new IllegalStateException("wolf Packet38 status 6/7 after Packet7 without bone");
    if (dead(client, entity))
      return "dead-after-strike";
    if (client.health() < before && client.health() > 0)
      return null;
    for (int n = 0; n < 16; n++) {
      RemoteMobMovement move = client.channel().inbound().mobs().takeMovement(entity);
      if (move != null) {
        x = move.toX();
        y = move.toY();
        z = move.toZ();
      }
      if (dead(client, entity))
        return "dead-wait-h" + client.health();
      close(client, top, x, z, 1.2D);
      client.sustainTicks(10);
      if (tame(client, entity) >= 0)
        throw new IllegalStateException("wolf Packet38 status 6/7 during hostility wait");
      if (dead(client, entity))
        return "dead-wait-h" + client.health();
      if (client.health() < before && client.health() > 0)
        return null;
    }
    return "no-packet8-h" + client.health();
  }

  private static void strike(B173WireClient client, int entity) {
    int sword = find(client.inventory(), SWORD);
    if (sword < 36)
      throw new IllegalStateException("wood sword 268 absent from hotbar");
    client.selectHeldSlot(sword - 36);
    client.attackMob(entity);
    client.sustainTicks(2);
  }

  private static boolean dead(B173WireClient client, int entity) {
    return B173ShearsAccess.peekDeath(client, entity) != null;
  }

  private static void close(
      B173WireClient client, BlockPosition top, double wolfX, double wolfZ, double range) {
    double tx = clamp(wolfX, top.x() - 1.5D, top.x() + 2.5D);
    double tz = clamp(wolfZ, top.z() - 1.5D, top.z() + 2.5D);
    double sx = top.x() + 0.5D, sz = top.z() + 0.5D, ty = top.y() + 1.1D, over = top.y() + 2.1D;
    if (Math.abs(tx - sx) < 0.85D && Math.abs(tz - sz) < 0.85D)
      tz = tz >= sz ? sz + 1.0D : sz - 1.0D;
    for (int n = 0; n < 24; n++) {
      PlayerPose here = client.moveAndObserve(0D, 0D, 0D, 1).resulting();
      double dx = tx - here.x(), dy = ty - here.y(), dz = tz - here.z();
      if (Math.hypot(dx, dz) <= range && Math.abs(dy) <= 0.5D)
        return;
      // Descend only on the target column: a stop 0.7 short could leave the box over the spawner.
      if (Math.abs(here.y() - over) > 0.2D && Math.hypot(dx, dz) > 0.05D) {
        client.moveAndObserve(0D, Math.max(-0.8D, Math.min(0.8D, over - here.y())), 0D, 1);
      } else if (Math.hypot(dx, dz) > 0.05D) {
        double s = Math.min(1D, 0.7D / Math.hypot(dx, dz));
        client.moveAndObserve(dx * s, 0D, dz * s, 1);
      } else {
        client.moveAndObserve(0D, Math.max(-0.8D, Math.min(0.8D, dy)), 0D, 1);
      }
    }
    PlayerPose last = client.moveAndObserve(0D, 0D, 0D, 1).resulting();
    throw new IllegalStateException("movement cap missed arena-contained wolf: at " + last.x() + ","
        + last.y() + "," + last.z() + " target " + tx + "," + ty + "," + tz);
  }

  private static double clamp(double v, double lo, double hi) {
    return Math.max(lo, Math.min(hi, v));
  }

  private static int find(RemoteInventoryView view, int id) {
    for (int slot = 36; slot <= 44; slot++)
      if (!view.slot(slot).empty() && view.slot(slot).item().legacyId() == id)
        return slot;
    return -1;
  }

  private static int count(RemoteInventoryView view, int id) {
    int total = 0;
    for (int slot = 36; slot <= 44; slot++)
      if (!view.slot(slot).empty() && view.slot(slot).item().legacyId() == id)
        total += view.slot(slot).item().count();
    return total;
  }
}
