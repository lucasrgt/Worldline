package worldline.smoke.slimesplitsetb173;
import static worldline.b173server.B173FixtureSupport.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Duration;
import worldline.api.*;
import worldline.b173server.*;

/** Places a slime-chunk spawner below y=16, kills Packet24 type 55, and requires child type-55 Packet24. */
public final class SlimeSplitSetSmoke {
  private static final int[] SLOTS = {0, 1, 2, 3, 100, 101, 102, 103},
                             IDS = {1, 52, 268, 320, 313, 312, 311, 310},
                             COUNTS = {32, 1, 1, 8, 1, 1, 1, 1}, DMG = {0, 0, 0, 0, 0, 0, 0, 0};
  private SlimeSplitSetSmoke() {
  }
  public static void main(String[] a) throws Exception {
    if (a.length != 7)
      throw new IllegalArgumentException(
          "usage: SlimeSplitSetSmoke server.jar workspace port seed username chunkX chunkZ");
    Path jar = Paths.get(a[0]), workspace = Paths.get(a[1]);
    int port = Integer.parseInt(a[2]);
    long seed = Long.parseLong(a[3]);
    String user = a[4];
    int cx = Integer.parseInt(a[5]), cz = Integer.parseInt(a[6]);
    require(user.length() <= 16 && user.equals("SlimeSplt412")
            && B173SlimeAccess.slimeChunk(seed, cx, cz),
        "slime-split identity or slime-chunk drift");
    Duration timeout = Duration.ofSeconds(360);
    B173DedicatedServer server =
        B173DedicatedServer.peaceful(jar, workspace, port, seed, timeout, 5, true);
    B173WireClient scout = new B173WireClient("127.0.0.1", port, user, timeout),
                   actor = new B173WireClient("127.0.0.1", port, user, timeout);
    BlockPosition room, spawner;
    int children = 0, kills = 0;
    try {
      server.boot();
      server.operator(user);
      B173PlayerSeed.writeInventory(workspace, user, 4.5D, 60D, 4.5D, SLOTS, IDS, COUNTS, DMG);
      scout.connect();
      scout.synchronizePose();
      require(scout.awaitInventory().occupiedSlots() == 8, "slime-split scout inventory drift");
      scout.awaitRemoteChunk(0, 0);
      RemoteChunkSnapshot chunk = B173SlimeAccess.waitChunk(scout, cx, cz).chunkAt(cx, cz);
      room = pocket(chunk, cx, cz);
      require(room != null && room.y() < 16, "slime-chunk cave below y=16 absent");
      scout.close();
      awaitPlayers(server, 0);
      B173PlayerSeed.writeInventory(workspace, user, room.x() + 1.5D, room.y(), room.z() + 0.5D,
          new int[] {0, 1, 2, 3, 4, 5, 6, 100, 101, 102, 103},
          new int[] {1, 52, 268, 320, 278, 20, 20, 313, 312, 311, 310},
          new int[] {64, 1, 1, 8, 1, 64, 64, 1, 1, 1, 1},
          new int[] {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
      actor.connect();
      actor.synchronizePose();
      require(actor.awaitInventory().occupiedSlots() >= 8, "slime-split actor inventory drift");
      B173SlimeAccess.waitChunk(actor, cx, cz);
      B173SlimeAccess.go(actor, room.x() + 0.5D, room.y(), room.z() + 0.5D);
      worldline.test.WorldlineSmokeAwait.observe(actor, 5);
      carveCave(actor, room);
      actor.selectHeldSlot(1);
      spawner = place(actor, new BlockPosition(room.x(), room.y() - 1, room.z()), BlockFace.UP, 52);
      require(spawner.y() < 16, "slime spawner was not below y=16");
      worldline.test.WorldlineSmokeAwait.observe(actor, 5);
      actor.close();
      awaitPlayers(server, 0);
      server.save();
    } finally {
      scout.close();
      actor.close();
      server.close();
    }
    B173SpawnerSeed.slime(workspace, spawner);
    B173PlayerSeed.writeInventory(
        workspace, user, room.x() + 1.5D, room.y(), room.z() + 0.5D, SLOTS, IDS, COUNTS, DMG);
    server = B173DedicatedServer.monsters(jar, workspace, port, seed, timeout, 5, true);
    actor = new B173WireClient("127.0.0.1", port, user, timeout);
    try {
      server.boot();
      server.operator(user);
      actor.connect();
      actor.synchronizePose();
      require(actor.awaitInventory().occupiedSlots() >= 1, "slime-split reload inventory drift");
      B173SlimeAccess.waitChunk(actor, cx, cz);
      int cleared = 0;
      while (children < 1) {
        require(++cleared <= 64, "official type-55 split absent after bounded clears");
        RemoteMobSpawn parent = B173SlimeAccess.huntNear(
            actor, 240, spawner.x() + 0.5D, spawner.y(), spawner.z() + 0.5D);
        require(parent.legacyType() == 55 && parent.entityId() != actor.state().entityId()
                && parent.y() < 16D,
            "slime Packet24 type 55 identity drift");
        int size = B173SlimeAccess.size(actor, parent);
        double[] deathPos = B173SlimeAccess.kill(actor, parent);
        if (deathPos == null)
          continue;
        require(++kills <= 19, "official type-55 parent larger than size 1 absent after bounded kills");
        if (size == 1)
          continue;
        children = B173SlimeAccess.children(actor, parent, deathPos[0], deathPos[1], deathPos[2]);
        require(children >= 4, "size " + size + " slime death gave " + children + " of four child Packet24s");
      }
      require(children >= 1, "slime split collapsed to a single Packet24 spawn");
      actor.close();
      awaitPlayers(server, 0);
      server.save();
      String evidence = "chunk=" + cx + ":" + cz + ",room=" + room.x() + ":" + room.y() + ":"
          + room.z() + ",spawner=" + spawner.x() + ":" + spawner.y() + ":" + spawner.z()
          + ":52:0,entityid=Slime,lowy=true,mobs=type55,split=parent-death+child-packet24-type55,sword=268,armor=diamond310+311+312+313,kills<=19,clients=3,disconnect=clean";
      String trace = "v2|server=official-b1.7.3|seed=" + seed
          + "|fixture=slime-chunk-y<16-spawner52|cause=nbt-entityid-slime+wooden-sword-packet7|safety=player-nbt-diamond-armor310+311+312+313|wire=packet24-type55+packet38-status3+packet29+child-packet24-type55|oracle=slime-parent-death-plus-child-spawns|"
          + evidence;
      System.out.println("WORLDLINE_M412_SPLIT=" + evidence);
      System.out.println("WORLDLINE_M412_TRACE=" + trace);
      System.out.println("WORLDLINE_M412_SIGNATURE=" + sha(trace));
    } finally {
      actor.close();
      server.close();
    }
  }
  private static void carveCave(B173WireClient a, BlockPosition room) throws Exception {
    for (int y = room.y() + 3; y >= room.y(); y--)
      for (int dx = -3; dx <= 3; dx++)
        for (int dz = -3; dz <= 3; dz++)
          B173SlimeAccess.mineAir(a, new BlockPosition(room.x() + dx, y, room.z() + dz));
    for (int d = 1; d <= 6; d++)
      for (int dx = -3; dx <= 3; dx++)
        for (int dz = -3; dz <= 3; dz++)
          if (Math.abs(dx) + Math.abs(dz) == d)
            glassCell(a, room.x() + dx, room.y() - 1, room.z() + dz);
    B173SlimeAccess.go(a, room.x() + 1.5D, room.y(), room.z() + 0.5D);
    glassCell(a, room.x(), room.y() - 1, room.z());
    int[][] quads = {{-1, -1, -4, 0, -4, 0}, {2, -1, 1, 4, -4, 0},
        {2, 2, 1, 4, 1, 4}, {-1, 2, -4, 0, 1, 4}};
    for (int[] q : quads) {
      B173SlimeAccess.go(a, room.x() + q[0] + 0.5D, room.y(), room.z() + q[1] + 0.5D);
      for (int dx = q[2]; dx <= q[3]; dx++)
        for (int dz = q[4]; dz <= q[5]; dz++)
          if (Math.max(Math.abs(dx), Math.abs(dz)) == 4) {
            for (int y = dz == -4 ? room.y() + 1 : room.y() + 2; y >= room.y(); y--) {
              B173SlimeAccess.mineAir(a, new BlockPosition(room.x() + dx, y, room.z() + dz));
              if (dx == 4 && dz <= -3 && blockId(a, room.x() + 5, y, room.z() + dz) == 0)
                glassCell(a, room.x() + 5, y, room.z() + dz);
            }
            glassCell(a, room.x() + dx, room.y() - 1, room.z() + dz);
          }
    }
    B173SlimeAccess.go(a, room.x() + 1.5D, room.y(), room.z() + 0.5D);
  }
  private static void glassCell(B173WireClient a, int x, int y, int z) throws Exception {
    if (blockId(a, x, y, z) == 20)
      return;
    B173SlimeAccess.mineAir(a, new BlockPosition(x, y, z));
    if (blockId(a, x, y - 1, z) != 0) {
      B173SlimeAccess.putBlock(a, new BlockPosition(x, y - 1, z), BlockFace.UP, 20);
      return;
    }
    BlockFace[] fs = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST};
    BlockFace[] opp = {BlockFace.SOUTH, BlockFace.NORTH, BlockFace.EAST, BlockFace.WEST};
    BlockPosition pos = new BlockPosition(x, y, z);
    for (int k = 0; k < fs.length; k++) {
      BlockPosition n = fs[k].adjacent(pos);
      if (blockId(a, n.x(), n.y(), n.z()) != 0) {
        B173SlimeAccess.putBlock(a, n, opp[k], 20);
        return;
      }
    }
  }
  private static int blockId(B173WireClient a, int x, int y, int z) {
    return B173SlimeAccess.blockId(a, x, y, z);
  }
  private static BlockPosition pocket(RemoteChunkSnapshot q, int cx, int cz) {
    for (int y = 14; y >= 5; y--)
      for (int x = 2; x <= 13; x++)
        for (int z = 2; z <= 13; z++)
          if (open(q, x, y, z))
            return new BlockPosition(cx * 16 + x, y, cz * 16 + z);
    return null;
  }
  private static boolean open(RemoteChunkSnapshot q, int x, int y, int z) {
    if (!solid(q.blockAt(x, y - 1, z).legacyId()))
      return false;
    for (int dx = -1; dx <= 1; dx++)
      for (int dz = -1; dz <= 1; dz++)
        if (q.blockAt(x + dx, y, z + dz).legacyId() != 0
            || q.blockAt(x + dx, y + 1, z + dz).legacyId() != 0)
          return false;
    return true;
  }
  private static boolean solid(int id) {
    return id == 1 || id == 2 || id == 3 || id == 4 || id == 12 || id == 13 || id == 24;
  }
  private static void require(boolean v, String m) {
    if (!v)
      throw new IllegalStateException(m);
  }
}
