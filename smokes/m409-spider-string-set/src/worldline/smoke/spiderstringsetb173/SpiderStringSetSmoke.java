package worldline.smoke.spiderstringsetb173;
import static worldline.b173server.B173FixtureSupport.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Duration;
import worldline.api.*;
import worldline.b173server.*;

/** Kills spawned spider Packet24 type 52, collects Packet21 string 287, and places cobweb 30. */
public final class SpiderStringSetSmoke {
  private static final RemoteItemStack STRING = new RemoteItemStack(287, 1, 0);
  private static final BlockState WEB = new BlockState(30, 0);
  private SpiderStringSetSmoke() {
  }
  public static void main(String[] a) throws Exception {
    if (a.length != 7)
      throw new IllegalArgumentException(
          "usage: SpiderStringSetSmoke server.jar workspace port seed username chunkX chunkZ");
    Path jar = Paths.get(a[0]), workspace = Paths.get(a[1]);
    int port = Integer.parseInt(a[2]);
    long seed = Long.parseLong(a[3]);
    String user = a[4];
    int cx = Integer.parseInt(a[5]), cz = Integer.parseInt(a[6]);
    require(seed == 17320110707L && user.equals("SpidrStr409") && user.length() <= 16,
        "spider-string identity drift");
    Duration timeout = Duration.ofSeconds(180);
    B173DedicatedServer server =
        B173DedicatedServer.monsters(jar, workspace, port, seed, timeout, 3, true);
    B173WireClient actor = new B173WireClient("127.0.0.1", port, user, timeout);
    BlockPosition top, spawner, web;
    int column;
    try {
      server.boot();
      B173PlayerSeed.writeInventory(workspace, user, 4.5D, 60D, 4.5D, new int[] {0, 1, 2, 3, 4, 5},
          new int[] {1, 2, 30, 52, 276, 320}, new int[] {32, 48, 1, 1, 1, 8},
          new int[] {0, 0, 0, 0, 0, 0});
      actor.connect();
      actor.synchronizePose();
      require(actor.awaitInventory().occupiedSlots() == 6, "spider-string inventory drift");
      RemoteChunkSnapshot initial = actor.awaitRemoteChunk(cx, cz).chunkAt(cx, cz);
      top = B173SpiderStringAccess.foundation(initial, cx, cz);
      column = 0;
      actor.selectHeldSlot(0);
      while (
          water(initial.blockAt(local(top.x(), cx), top.y() + 1, local(top.z(), cz)).legacyId())) {
        top = place(actor, top, BlockFace.UP, 1);
        actor.moveAndObserve(0D, 1D, 0D, 1);
        require(++column <= 15, "water column exceeded spider-string fixture");
      }
      for (int lift = 0; lift < 8; lift++) {
        top = place(actor, top, BlockFace.UP, 1);
        actor.moveAndObserve(0D, 1D, 0D, 1);
        column++;
      }
      actor.selectHeldSlot(1);
      for (int r = 1; r <= 3; r++) {
        for (int z = -r + 1; z < r; z++) {
          B173SpiderStringAccess.grass(
              actor, new BlockPosition(top.x() - r + 1, top.y(), top.z() + z), BlockFace.WEST);
          B173SpiderStringAccess.grass(
              actor, new BlockPosition(top.x() + r - 1, top.y(), top.z() + z), BlockFace.EAST);
        }
        for (int x = -r + 1; x < r; x++) {
          B173SpiderStringAccess.grass(
              actor, new BlockPosition(top.x() + x, top.y(), top.z() - r + 1), BlockFace.NORTH);
          B173SpiderStringAccess.grass(
              actor, new BlockPosition(top.x() + x, top.y(), top.z() + r - 1), BlockFace.SOUTH);
        }
        B173SpiderStringAccess.grass(
            actor, new BlockPosition(top.x() - r, top.y(), top.z() - r + 1), BlockFace.NORTH);
        B173SpiderStringAccess.grass(
            actor, new BlockPosition(top.x() - r, top.y(), top.z() + r - 1), BlockFace.SOUTH);
        B173SpiderStringAccess.grass(
            actor, new BlockPosition(top.x() + r, top.y(), top.z() - r + 1), BlockFace.NORTH);
        B173SpiderStringAccess.grass(
            actor, new BlockPosition(top.x() + r, top.y(), top.z() + r - 1), BlockFace.SOUTH);
      }
      actor.selectHeldSlot(3);
      spawner = place(actor, top, BlockFace.UP, 52);
      worldline.test.WorldlineSmokeAwait.observe(actor, 5);
      actor.close();
      awaitPlayers(server, 0);
      server.save();
    } finally {
      actor.close();
      server.close();
    }
    B173SpawnerSeed.entity(workspace, spawner, "Spider");
    server = B173DedicatedServer.monsters(jar, workspace, port, seed, timeout, 3, true);
    final B173WireClient liveActor = actor = new B173WireClient("127.0.0.1", port, user, timeout);
    try {
      server.boot();
      actor.connect();
      actor.synchronizePose();
      require(actor.awaitInventory().occupiedSlots() >= 1, "spider-string reload inventory drift");
      RemoteDroppedItem silk = null;
      int kills = 0, hunts = 0;
      B173SpiderStringAccess.go(actor, top);
      server.setTime(14000L);
      while (silk == null) {
        require(++hunts <= 48, "official spider string hunt exhausted");
        RemoteMobSpawn spider = B173SpiderStringAccess.near(actor, 52, spawner);
        require(spider.legacyType() == 52 && spider.entityId() != actor.state().entityId()
                && spider.legacyType() != 90,
            "spider Packet24 identity drift");
        if (!B173SpiderStringAccess.kill(actor, spider, top))
          continue;
        require(++kills <= 19, "official spider string drop absent after bounded kills");
        silk = worldline.test.WorldlineSmokeAwait.awaitEntityOrNull(actor,
            () -> liveActor.peekDroppedItem(STRING), value -> value != null, "spider string drop", 20);
      }
      require(silk.item().legacyId() == 287, "spider Packet21 string id drift");
      B173SpiderStringAccess.step(actor, top.x() - 1.5D, top.y() + 2.1D, top.z() + 0.5D, top);
      int webSlot = B173SpiderStringAccess.find(actor.inventory(), 30);
      require(webSlot >= 36, "cobweb 30 lost");
      actor.selectHeldSlot(webSlot - 36);
      web = place(actor, new BlockPosition(top.x() - 1, top.y(), top.z()), BlockFace.UP, 30);
      require(worldline.test.WorldlineSmokeAwait.observe(actor, 5)
                  .blockAt(web.x(), web.y(), web.z())
                  .equals(WEB),
          "live cobweb 30 drift");
      actor.close();
      awaitPlayers(server, 0);
      server.save();
      String evidence = "column=" + column + ",platform=7x7-48grass,spawner=" + cell(spawner)
          + ",entityid=Spider,mob=type52,night=14000,sword=276,drop=packet21-287,cobweb=" + web.x()
          + ":" + web.y() + ":" + web.z() + ":30:0,kills<=19,clients=1,disconnect=clean";
      String trace = "v1|server=official-b1.7.3|seed=" + seed
          + "|fixture=raised-7x7-grass-platform+spawner52+cobweb30|cause=nbt-entityid-spider+time-14000+diamond-sword-packet7+packet15-item30|wire=packet24-type52+packet38-status3+packet29+packet21-287+packet53-cobweb30|oracle=spider-string-drop-and-cobweb-place|"
          + evidence;
      System.out.println("WORLDLINE_M409_STRING=" + evidence);
      System.out.println("WORLDLINE_M409_TRACE=" + trace);
      System.out.println("WORLDLINE_M409_SIGNATURE=" + sha(trace));
    } finally {
      actor.close();
      server.close();
    }
  }
  private static String cell(BlockPosition p) {
    return p.x() + ":" + p.y() + ":" + p.z() + ":52:0";
  }
  private static void require(boolean v, String m) {
    if (!v)
      throw new IllegalStateException(m);
  }
}
