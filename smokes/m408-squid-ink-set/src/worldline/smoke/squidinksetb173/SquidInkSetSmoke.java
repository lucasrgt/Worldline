package worldline.smoke.squidinksetb173;
import static worldline.b173server.B173FixtureSupport.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Duration;
import worldline.api.*;
import worldline.b173server.*;

/** Waits for official squid Packet24 type 94 in seed water and observes Packet21 ink sac 351:0. */
public final class SquidInkSetSmoke {
  private SquidInkSetSmoke() {
  }
  public static void main(String[] a) throws Exception {
    if (a.length != 7)
      throw new IllegalArgumentException(
          "usage: SquidInkSetSmoke server.jar workspace port seed username chunkX chunkZ");
    Path jar = Paths.get(a[0]), workspace = Paths.get(a[1]);
    int port = Integer.parseInt(a[2]);
    long seed = Long.parseLong(a[3]);
    String user = a[4];
    int cx = Integer.parseInt(a[5]), cz = Integer.parseInt(a[6]);
    require(seed == 17320110707L && user.equals("SquidInk408") && user.length() <= 16,
        "squid-ink-set identity drift");
    Duration timeout = Duration.ofSeconds(600);
    B173DedicatedServer server =
        B173DedicatedServer.animals(jar, workspace, port, seed, timeout, 7, true);
    B173WireClient actor = new B173WireClient("127.0.0.1", port, user, timeout);
    BlockPosition top, water;
    int column, fluid;
    try {
      server.boot();
      B173PlayerSeed.writeInventory(workspace, user, 4.5D, 60D, 4.5D, new int[] {0, 1, 2},
          new int[] {1, 276, 320}, new int[] {32, 1, 8}, new int[] {0, 0, 0});
      actor.connect();
      actor.synchronizePose();
      require(actor.awaitInventory().occupiedSlots() == 3, "squid-ink-set inventory drift");
      RemoteChunkSnapshot initial = actor.awaitRemoteChunk(cx, cz).chunkAt(cx, cz);
      top = foundation(initial, cx, cz);
      water = new BlockPosition(top.x(), top.y() + 1, top.z());
      fluid = initial.blockAt(local(water.x(), cx), water.y(), local(water.z(), cz)).legacyId();
      require(water(fluid), "seed water habitat absent");
      column = 0;
      actor.selectHeldSlot(0);
      while (
          water(initial.blockAt(local(top.x(), cx), top.y() + 1, local(top.z(), cz)).legacyId())) {
        top = place(actor, top, BlockFace.UP, 1);
        actor.moveAndObserve(0D, 1D, 0D, 1);
        require(++column <= 15, "water column exceeded squid-ink-set fixture");
      }
      require(column >= 1 && actor.health() >= 8, "surface dock escaped water column");
      worldline.test.WorldlineSmokeAwait.observe(actor, 200);
      RemoteDroppedItem ink = killUntil(actor, top);
      require(ink.item().legacyId() == 351 && ink.item().damage() == 0,
          "squid Packet21 ink sac 351:0 absent");
      actor.close();
      awaitPlayers(server, 0);
      server.save();
      String evidence = "column=" + column + ",surface=" + top.x() + ":" + top.y() + ":" + top.z()
          + ":1:0,habitat=" + water.x() + ":" + water.y() + ":" + water.z() + ":" + fluid
          + ":0,mob=type94,death=packet7-sword276+packet38-status3+packet29,drop=packet21-351:0,kills<=8,clients=1,disconnect=clean";
      String trace = "v1|server=official-b1.7.3|seed=" + seed
          + "|fixture=seed-water-column+surface-stone-dock|cause=official-diamond-sword-packet7|wire=packet24-type94+packet38-status3+packet29+packet21-351:0|oracle=squid-in-water-plus-ink-sac-drop|"
          + evidence;
      System.out.println("WORLDLINE_M408_SET=" + evidence);
      System.out.println("WORLDLINE_M408_TRACE=" + trace);
      System.out.println("WORLDLINE_M408_SIGNATURE=" + sha(trace));
    } finally {
      actor.close();
      server.close();
    }
  }
  private static RemoteDroppedItem killUntil(B173WireClient a, BlockPosition top) {
    RemoteDroppedItem found = null;
    int kills = 0;
    while (found == null) {
      require(++kills <= 8, "official squid ink 351:0 absent after bounded kills");
      breathe(a, top);
      RemoteMobSpawn spawn = a.awaitMobSpawn(94);
      require(spawn.legacyType() == 94 && spawn.entityId() != a.state().entityId(),
          "squid Packet24 type 94 identity drift");
      require(wet(a, spawn), "squid Packet24 spawn escaped water habitat");
      kill(a, spawn, top);
      breathe(a, top);
      found = worldline.test.WorldlineSmokeAwait.awaitEntityOrNull(
          a, () -> ink(a), value -> value != null, "squid ink drop", 20);
    }
    require(
        found.item().legacyId() == 351 && found.item().damage() == 0, "squid Packet21 351:0 drift");
    return found;
  }
  private static void kill(B173WireClient a, RemoteMobSpawn spawn, BlockPosition top) {
    int entity = spawn.entityId();
    double x = spawn.x(), y = spawn.y(), z = spawn.z();
    for (int hit = 0; hit < 24 && B173ShearsAccess.peekDeath(a, entity) == null; hit++) {
      RemoteMobMovement move;
      while ((move = a.pollMobMovement(entity)) != null) {
        x = move.toX();
        y = move.toY();
        z = move.toZ();
      }
      close(a, x, y, z, top);
      if (B173ShearsAccess.peekDeath(a, entity) != null)
        break;
      strike(a, entity);
      if (hit % 4 == 3)
        breathe(a, top);
    }
    breathe(a, top);
    RemoteMobDeath death = a.awaitMobDeath(entity);
    require(death.entityId() == entity && death.deathStatus() == 3 && death.destroyPacket() == 29,
        "squid Packet38/29 death drift");
  }
  private static void close(B173WireClient a, double x, double y, double z, BlockPosition top) {
    go(a, top, x, y, z, 2.5D, 2.2D);
  }
  private static void breathe(B173WireClient a, BlockPosition top) {
    PlayerPose p = a.moveAndObserve(0D, 0D, 0D, 1).resulting();
    go(a, top, p.x(), Math.max(p.y(), top.y() + 1.0D), p.z(), 0.1D, 0.05D);
    if (a.moveAndObserve(0D, 0D, 0D, 1).resulting().y() < top.y() + 0.5D)
      go(a, top, top.x() + 0.5D, top.y() + 1.0D, top.z() + 0.5D, 0.45D, 0.05D);
  }
  private static void go(B173WireClient a, BlockPosition top, double tx, double ty, double tz,
      double stop, double diveHoriz) {
    RemoteWorldView view = worldline.test.WorldlineSmokeAwait.observe(a, 1);
    for (int n = 0; n < 280; n++) {
      heal(a);
      PlayerPose here = a.moveAndObserve(0D, 0D, 0D, 1).resulting();
      double dx = tx - here.x(), dy = ty - here.y(), dz = tz - here.z();
      double horiz = Math.sqrt(dx * dx + dz * dz), dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
      if (dist <= stop)
        return;
      if (horiz > diveHoriz) {
        if (here.y() < top.y() + 0.9D && clear(view, here.x(), here.y() + 0.75D, here.z())) {
          a.moveAndObserve(0D, Math.min(0.75D, top.y() + 1.0D - here.y()), 0D, 1);
          continue;
        }
        double s = Math.min(1D, 0.75D / horiz);
        double mx = dx * s, mz = dz * s;
        if (clear(view, here.x() + mx, here.y(), here.z() + mz))
          a.moveAndObserve(mx, 0D, mz, 1);
        else if (here.y() < 120D && clear(view, here.x(), here.y() + 0.8D, here.z()))
          a.moveAndObserve(0D, 0.8D, 0D, 1);
        else
          return;
        continue;
      }
      double s = Math.min(1D, 0.75D / dist);
      double mx = dx * s, my = dy * s, mz = dz * s;
      if (clear(view, here.x() + mx, here.y() + my, here.z() + mz))
        a.moveAndObserve(mx, my, mz, 1);
      else if (Math.abs(my) > 0.05D && clear(view, here.x(), here.y() + my, here.z()))
        a.moveAndObserve(0D, my, 0D, 1);
      else
        return;
    }
  }
  private static boolean clear(RemoteWorldView v, double x, double y, double z) {
    return open(v, x - 0.3D, y, z - 0.3D) && open(v, x + 0.3D, y, z - 0.3D)
        && open(v, x - 0.3D, y, z + 0.3D) && open(v, x + 0.3D, y, z + 0.3D);
  }
  private static boolean open(RemoteWorldView v, double x, double y, double z) {
    int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
    for (int dy = 0; dy <= 1; dy++) {
      int id = by + dy < 0 || by + dy > 127 ? 1 : v.blockAt(bx, by + dy, bz).legacyId();
      if (id != 0 && !water(id))
        return false;
    }
    return true;
  }
  private static void strike(B173WireClient a, int entity) {
    heal(a);
    int sword = find(a.inventory(), 276);
    require(sword >= 36, "diamond sword lost");
    a.selectHeldSlot(sword - 36);
    a.attackMob(entity);
    worldline.test.WorldlineSmokeAwait.observe(a, 10);
    heal(a);
  }
  private static void heal(B173WireClient a) {
    int h = a.health();
    if (h == 0)
      throw new IllegalStateException("actor died during squid ink");
    if (h >= 17)
      return;
    int food = find(a.inventory(), 320);
    if (food < 36)
      return;
    a.selectHeldSlot(food - 36);
    a.useSelectedItemInAir();
    worldline.test.WorldlineSmokeAwait.observe(a, 5);
  }
  private static RemoteDroppedItem ink(B173WireClient a) {
    for (int n = 1; n <= 3; n++) {
      RemoteDroppedItem item = a.peekDroppedItem(new RemoteItemStack(351, n, 0));
      if (item != null)
        return item;
    }
    return null;
  }
  private static boolean wet(B173WireClient a, RemoteMobSpawn spawn) {
    int x = (int) Math.floor(spawn.x()), y = (int) Math.floor(spawn.y()),
        z = (int) Math.floor(spawn.z());
    RemoteWorldView view = worldline.test.WorldlineSmokeAwait.observe(a, 1);
    for (int dy = -1; dy <= 1; dy++) {
      int at = y + dy;
      if (at < 0 || at > 127)
        continue;
      if (water(view.blockAt(x, at, z).legacyId()))
        return true;
    }
    return false;
  }
  private static int find(RemoteInventoryView view, int id) {
    for (int slot = 36; slot <= 44; slot++)
      if (!view.slot(slot).empty() && view.slot(slot).item().legacyId() == id)
        return slot;
    return -1;
  }
  private static BlockPosition foundation(RemoteChunkSnapshot q, int cx, int cz) {
    for (int x = 4; x <= 11; x++)
      for (int z = 4; z <= 11; z++)
        for (int y = 126; y >= 1; y--)
          if (q.blockAt(x, y, z).legacyId() == 3 && water(q.blockAt(x, y + 1, z).legacyId()))
            return new BlockPosition(cx * 16 + x, y, cz * 16 + z);
    throw new IllegalStateException("no deterministic squid-ink-set water foundation");
  }
  private static void require(boolean v, String m) {
    if (!v)
      throw new IllegalStateException(m);
  }
}
