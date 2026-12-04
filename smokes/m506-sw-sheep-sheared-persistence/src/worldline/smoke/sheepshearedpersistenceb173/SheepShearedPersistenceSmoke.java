package worldline.smoke.sheepshearedpersistenceb173;
import static worldline.b173server.B173FixtureSupport.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Duration;
import worldline.api.*;
import worldline.b173server.*;

/** Freezes EntitySheep color/sheared metadata and persisted Sheared mutation against the official server. */
public final class SheepShearedPersistenceSmoke {
  private static final RemoteItemStack RED_WOOL = new RemoteItemStack(35, 1, 14);
  private SheepShearedPersistenceSmoke() {
  }
  public static void main(String[] a) throws Exception {
    if (a.length != 7)
      throw new IllegalArgumentException(
          "usage: SheepShearedPersistenceSmoke server.jar workspace port seed username chunkX chunkZ");
    Path jar = Paths.get(a[0]), workspace = Paths.get(a[1]);
    int port = Integer.parseInt(a[2]);
    long seed = Long.parseLong(a[3]);
    String user = a[4];
    int cx = Integer.parseInt(a[5]), cz = Integer.parseInt(a[6]);
    Duration timeout = Duration.ofSeconds(120);
    require(seed == 17320110707L && user.equals("Sheared506") && user.length() <= 16,
        "M506 identity drift");
    B173DedicatedServer server =
        B173DedicatedServer.animals(jar, workspace, port, seed, timeout, 3, true);
    B173WireClient actor = new B173WireClient("127.0.0.1", port, user, timeout);
    BlockPosition top = null, firstSpawner = null, secondSpawner = null;
    int column = 0;
    try {
      server.boot();
      server.operator(user);
      B173PlayerSeed.writeInventory(workspace, user, 4.5D, 60D, 4.5D, new int[] {0, 1, 2, 3, 4, 5},
          new int[] {1, 2, 52, 351, 359, 85}, new int[] {32, 48, 2, 8, 1, 24},
          new int[] {0, 0, 0, 1, 0, 0});
      actor.connect();
      actor.synchronizePose();
      require(actor.awaitInventory().occupiedSlots() == 6, "M506 setup inventory drift");
      RemoteChunkSnapshot initial = actor.awaitRemoteChunk(cx, cz).chunkAt(cx, cz);
      top = B173SheepStateAccess.foundation(initial, cx, cz);
      actor.selectHeldSlot(0);
      while (
          water(initial.blockAt(local(top.x(), cx), top.y() + 1, local(top.z(), cz)).legacyId())) {
        top = place(actor, top, BlockFace.UP, 1);
        actor.moveAndObserve(0D, 1D, 0D, 1);
        require(++column <= 15, "water column exceeded M506 fixture");
      }
      for (int lift = 0; lift < 8; lift++) {
        top = place(actor, top, BlockFace.UP, 1);
        actor.moveAndObserve(0D, 1D, 0D, 1);
        column++;
      }
      actor.selectHeldSlot(1);
      for (int r = 1; r <= 2; r++) {
        B173SheepStateAccess.grass(
            actor, new BlockPosition(top.x(), top.y(), top.z() - r + 1), BlockFace.NORTH);
        B173SheepStateAccess.grass(
            actor, new BlockPosition(top.x(), top.y(), top.z() + r - 1), BlockFace.SOUTH);
      }
      for (int z = -2; z <= 2; z++)
        for (int r = 1; r <= 2; r++) {
          B173SheepStateAccess.grass(
              actor, new BlockPosition(top.x() - r + 1, top.y(), top.z() + z), BlockFace.WEST);
          B173SheepStateAccess.grass(
              actor, new BlockPosition(top.x() + r - 1, top.y(), top.z() + z), BlockFace.EAST);
        }
      actor.selectHeldSlot(5);
      for (int x = -2; x <= 2; x++)
        for (int z = -2; z <= 2; z++)
          if (Math.abs(x) == 2 || Math.abs(z) == 2)
            place(actor, new BlockPosition(top.x() + x, top.y(), top.z() + z), BlockFace.UP, 85);
      actor.selectHeldSlot(2);
      firstSpawner = place(actor, top, BlockFace.UP, 52);
      secondSpawner = place(actor, firstSpawner, BlockFace.EAST, 52);
      actor.close();
      awaitPlayers(server, 0);
      server.save();
    } finally {
      actor.close();
      server.close();
    }
    B173SpawnerSeed.twoSheep(workspace, firstSpawner);
    server = B173DedicatedServer.animals(jar, workspace, port, seed, timeout, 3, true);
    final B173WireClient liveActor = actor = new B173WireClient("127.0.0.1", port, user, timeout);
    try {
      server.boot();
      actor.connect();
      actor.synchronizePose();
      actor.awaitInventory();
      RemoteMobSpawn[] firstPair = B173SheepStateAccess.pair(actor, top, -1);
      RemoteMobSpawn red = firstPair[0], control = firstPair[1];
      B173SheepStateAccess.dye(actor, red, 1);
      require(B173SheepStateAccess.awaitMetadata(actor, red.entityId(), 14) == 14,
          "red sheep color metadata absent");
      RemoteDroppedItem before = actor.peekDroppedItem(RED_WOOL);
      B173SheepStateAccess.shear(actor, red);
      require(B173SheepStateAccess.awaitMetadata(actor, red.entityId(), 30) == 30,
          "red sheep sheared metadata absent");
      RemoteDroppedItem after = worldline.test.WorldlineSmokeAwait.awaitEntity(actor,
          ()
              -> liveActor.peekDroppedItem(RED_WOOL),
          value
          -> value != null && (before == null || value.entityId() != before.entityId()),
          "initial red wool", 10);
      require(after != null && B173SheepStateAccess.metadata(actor, control.entityId()) == 0,
          "initial red wool or white control absent");
      actor.close();
      awaitPlayers(server, 0);
      server.save();
    } finally {
      actor.close();
      server.close();
    }
    server = B173DedicatedServer.animals(jar, workspace, port, seed, timeout, 3, true);
    actor = new B173WireClient("127.0.0.1", port, user, timeout);
    try {
      server.boot();
      actor.connect();
      actor.synchronizePose();
      actor.awaitInventory();
      RemoteMobSpawn[] secondPair = B173SheepStateAccess.pair(actor, top, 30);
      RemoteMobSpawn red = secondPair[0], control = secondPair[1];
      require(meta(actor, red) == 30 && meta(actor, control) == 0,
          "persisted sheared/control metadata drift");
      RemoteDroppedItem before = actor.peekDroppedItem(RED_WOOL);
      B173SheepStateAccess.shear(actor, red);
      worldline.test.WorldlineSmokeAwait.observe(actor, 20);
      RemoteDroppedItem after = actor.peekDroppedItem(RED_WOOL);
      require(meta(actor, red) == 30 && same(before, after),
          "already-sheared sheep emitted second wool");
      actor.close();
      awaitPlayers(server, 0);
      server.save();
    } finally {
      actor.close();
      server.close();
    }
    int changed = B173SheepNbtAccess.unshearRed(workspace, cx, cz);
    server = B173DedicatedServer.animals(jar, workspace, port, seed, timeout, 3, true);
    final B173WireClient lastActor = actor = new B173WireClient("127.0.0.1", port, user, timeout);
    try {
      server.boot();
      actor.connect();
      actor.synchronizePose();
      actor.awaitInventory();
      RemoteMobSpawn[] thirdPair = B173SheepStateAccess.pair(actor, top, 14);
      RemoteMobSpawn red = thirdPair[0], control = thirdPair[1];
      require(meta(actor, red) == 14 && meta(actor, control) == 0,
          "mutated unsheared/control metadata drift");
      RemoteDroppedItem before = actor.peekDroppedItem(RED_WOOL);
      B173SheepStateAccess.shear(actor, red);
      require(B173SheepStateAccess.awaitMetadata(actor, red.entityId(), 30) == 30,
          "mutated sheep did not shear");
      RemoteDroppedItem after = worldline.test.WorldlineSmokeAwait.awaitEntity(actor,
          ()
              -> lastActor.peekDroppedItem(RED_WOOL),
          value
          -> value != null && (before == null || value.entityId() != before.entityId()),
          "mutated red wool", 10);
      require(after != null, "mutated sheep emitted no new red wool");
      String evidence = "column=" + column + ",platform=5x5-grass,spawners=" + cell(firstSpawner)
          + "+" + cell(secondSpawner)
          + ",mobs=type91+type91,red=14->30,persisted=30,control=0,repeat=no-new-wool,nbt.Sheared=1->0,mutated=14->30,changed="
          + changed + ",clients=3,restarts=3";
      String trace = "v1|server=official-b1.7.3|seed=" + seed
          + "|fixture=raised-grass+two-sheep-spawners|cause=dye351:1+shears359+save-restart+nbt-Sheared-mutation|wire=packet24-index16+packet40-index16+packet21-wool35:14|oracle=red14+sheared30+white0+persistence+mutation|"
          + evidence;
      System.out.println("WORLDLINE_M506_SET=" + evidence);
      System.out.println("WORLDLINE_M506_TRACE=" + trace);
      System.out.println("WORLDLINE_M506_SIGNATURE=" + sha(trace));
    } finally {
      actor.close();
      server.close();
    }
  }
  private static int meta(B173WireClient a, RemoteMobSpawn m) {
    return B173SheepStateAccess.metadata(a, m.entityId());
  }
  private static boolean same(RemoteDroppedItem a, RemoteDroppedItem b) {
    return a == null ? b == null : b != null && a.entityId() == b.entityId();
  }
  private static String cell(BlockPosition p) {
    return p.x() + ":" + p.y() + ":" + p.z();
  }
  private static void require(boolean v, String m) {
    if (!v)
      throw new IllegalStateException(m);
  }
}
