import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Protocol 29 Forge 1.2.5 scenarios covering 0x84 TileEntityData on a first-party probe
 * TileEntity, Forge >127 entity spawning (0xFA PacketEntitySpawn type 1), and Nether dimension
 * transfer with FML dimension announcements.
 */
final class ScenariosForgeWorld {
  private ScenariosForgeWorld() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Arrays.asList(
        new Protocol29Scenario.Spec("p29-forge-tile-entity-0x84", "forge-tile-entity",
            ScenariosForgeWorld::tileEntityData0x84),
        new Protocol29Scenario.Spec("p29-forge-dimension-and-entity-spawn", "forge-dim-entity",
            ScenariosForgeWorld::dimensionAndEntitySpawn));
  }

  private static Protocol29Scenario.Outcome tileEntityData0x84(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.ops = new String[] {"TeBuilder", "TeViewer"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "f-te84", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-forge-tile-entity-0x84\n");
      int bx;
      int bz;
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        Protocol29ForgeClient.forgeLoginAndSync(cli, "TeBuilder", srv.port(),
            new String[] {Protocol29ForgeClient.FORGE_MOD_STR,
                Protocol29ForgeClient.PROBE_MOD_STR});
        bx = cli.floorX() + 2;
        bz = cli.floorZ();
        Protocol29Helpers.awaitChunk(cli, bx, bz);

        Protocol29Packet.ItemSlot blockItem = Protocol29WireWrite.plainItem(
            Protocol29ForgeClient.PROBE_BLOCK_ID, 4, 0);
        Protocol29Helpers.giveHotbar(cli, 0, blockItem);
        cli.chatFence("TE_BLOCK_SLOT");

        int teMark = cli.received().size();
        Protocol29Helpers.placeBlock(cli, 0, blockItem, bx, 3, bz, 1,
            Protocol29ForgeClient.PROBE_BLOCK_ID);
        Protocol29Packet initTe = Protocol29Helpers.findOrReadSince(cli, teMark,
            p -> p.id == 0x84 && p.intAt(0) == bx && p.intAt(1) == 4 && p.intAt(2) == bz,
            5000, "initial Probe TE 0x84");
        Protocol29Scenario.require(initTe.intAt(3) == 1 && initTe.intAt(4) == 101
            && initTe.intAt(5) == 202 && initTe.intAt(6) == 303,
            "unexpected initial 0x84: " + Arrays.toString(initTe.ints));

        int updMark = cli.received().size();
        Protocol29WireExtra.sendTileEntityData(cli.out(), bx, 4, bz, 7, 11, 22, 33);
        Protocol29Packet updTe = Protocol29Helpers.findOrReadSince(cli, updMark,
            p -> p.id == 0x84 && p.intAt(0) == bx && p.intAt(1) == 4 && p.intAt(2) == bz
                && p.intAt(3) == 7,
            5000, "updated Probe TE 0x84");
        Protocol29Scenario.require(updTe.intAt(4) == 11 && updTe.intAt(5) == 22
            && updTe.intAt(6) == 1033,
            "unexpected updated 0x84: " + Arrays.toString(updTe.ints));

        int logMark = srv.logCount();
        Protocol29WireExtra.sendTileEntityData(cli.out(), bx + 2, 10, bz + 2, 9, 1, 2, 3);
        srv.awaitLogSince(logMark,
            "Received a TileEntityData packet for a location that did not have a TileEntity:", 5);
        cli.chatFence("TE_AFTER_WARN");
        cli.disconnect("Quitting");

        trace.append("initial_0x84=action:").append(initTe.intAt(3))
            .append(",c1:").append(initTe.intAt(4))
            .append(",c2:").append(initTe.intAt(5))
            .append(",c3:").append(initTe.intAt(6)).append('\n')
            .append("c2s_update_0x84=action:").append(updTe.intAt(3))
            .append(",c1:").append(updTe.intAt(4))
            .append(",c2:").append(updTe.intAt(5))
            .append(",c3:").append(updTe.intAt(6)).append('\n')
            .append("missing_te_warn=logged\n");
      }

      try (Protocol29Client viewer = Protocol29Client.connect(srv.port(), 5000)) {
        Protocol29ForgeClient.forgeLoginAndSync(viewer, "TeViewer", srv.port(),
            new String[] {Protocol29ForgeClient.FORGE_MOD_STR,
                Protocol29ForgeClient.PROBE_MOD_STR});
        Protocol29Helpers.awaitChunk(viewer, bx, bz);
        Protocol29Packet syncTe = viewer.findOrRead(
            p -> p.id == 0x84 && p.intAt(0) == bx && p.intAt(1) == 4 && p.intAt(2) == bz,
            5000, "Viewer synced Probe TE 0x84");
        Protocol29Scenario.require(syncTe.intAt(3) == 7 && syncTe.intAt(4) == 11
            && syncTe.intAt(5) == 22 && syncTe.intAt(6) == 1033,
            "viewer 0x84 mismatch: " + Arrays.toString(syncTe.ints));
        viewer.disconnect("Quitting");
        trace.append("viewer_sync_0x84=action:").append(syncTe.intAt(3))
            .append(",c1:").append(syncTe.intAt(4))
            .append(",c2:").append(syncTe.intAt(5))
            .append(",c3:").append(syncTe.intAt(6)).append('\n');
      }
      String sig = "0x84=init(1,101,202,303)+c2s(7,11,22,1033)+viewerSync+warn";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static Protocol29Scenario.Outcome dimensionAndEntitySpawn(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.allowNether = true;
    cfg.ops = new String[] {"DimSpawn"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "f-diment", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-forge-dimension-and-entity-spawn\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        Protocol29ForgeClient.LoginInfo info = Protocol29ForgeClient.forgeLoginAndSync(cli,
            "DimSpawn", srv.port(),
            new String[] {Protocol29ForgeClient.FORGE_MOD_STR,
                Protocol29ForgeClient.PROBE_MOD_STR});

        // 1) Forge >127 Entity Spawn (0xFA "Forge" PacketEntitySpawn type 1) & Destroy (0x1D)
        int spawnMark = cli.received().size();
        Protocol29ForgeClient.sendUtf8(cli, Protocol29ForgeClient.CH_FORGE,
            "SPAWN_ENTITY:thrower");
        Protocol29Packet ackPkt = Protocol29ForgeClient.awaitChannelPrefix(cli, spawnMark,
            Protocol29ForgeClient.CH_FORGE, "ENTITY_SPAWNED:", 5000);
        String ack = new String(ackPkt.bytes, StandardCharsets.UTF_8);
        int spawnedEid = Integer.parseInt(ack.split(":")[1]);

        Protocol29Packet forgeSpawn = Protocol29Helpers.findOrReadSince(cli, spawnMark,
            p -> p.id == 0xFA && "Forge".equals(p.strAt(0)) && p.bytes.length > 0
                && (p.bytes[0] & 0xFF) == 1,
            5000, "Forge PacketEntitySpawn type 1");
        Protocol29ForgeClient.EntitySpawnData sp = Protocol29ForgeClient.decodeEntitySpawn(
            forgeSpawn.bytes);
        Protocol29Scenario.require(sp.modId == info.probeModId && sp.entityId == spawnedEid
            && sp.typeId == Protocol29ForgeClient.PROBE_ENTITY_TYPE_ID
            && sp.throwerId == cli.entityId && sp.metadata.contains("16:2=77")
            && sp.speedX == 2000 && sp.speedY == 800 && sp.speedZ == -1000
            && sp.probeTag == 0x125F0125 && "forge-spawn-probe".equals(sp.probeLabel),
            "unexpected Forge PacketEntitySpawn modId=" + sp.modId + "/" + info.probeModId
                + " eid=" + sp.entityId + "/" + spawnedEid + " type=" + sp.typeId
                + " thrower=" + sp.throwerId + "/" + cli.entityId + " dw=" + sp.metadata
                + " vel=" + sp.speedX + "," + sp.speedY + "," + sp.speedZ
                + " tag=" + sp.probeTag + " label=" + sp.probeLabel);

        int despawnMark = cli.received().size();
        Protocol29ForgeClient.sendUtf8(cli, Protocol29ForgeClient.CH_FORGE, "DESPAWN_LAST");
        Protocol29Helpers.findOrReadSince(cli, despawnMark,
            p -> p.id == 0x1D && p.intAt(0) == spawnedEid, 5000, "DestroyEntity 0x1D");
        Protocol29ForgeClient.awaitChannelPrefix(cli, despawnMark,
            Protocol29ForgeClient.CH_FORGE, "ENTITY_DESPAWNED:" + spawnedEid, 5000);

        trace.append("forge_entity_spawn=typeId:").append(sp.typeId)
            .append(",modIdMatch:").append(sp.modId == info.probeModId)
            .append(",eidDelta:").append(sp.entityId - cli.entityId)
            .append(",throwerMatch:").append(sp.throwerId == cli.entityId)
            .append(",vel:").append(sp.speedX).append(',').append(sp.speedY).append(',')
            .append(sp.speedZ)
            .append(",dw:").append(sp.metadata)
            .append(",spawnData:0x").append(Integer.toHexString(sp.probeTag))
            .append(':').append(sp.probeLabel).append('\n')
            .append("entity_destroy_0x1D=true\n");

        // 2) Forge Nether dimension transfer & return (0x09 Respawn + FML announceDimensionChange)
        int px = cli.floorX() + 3;
        int pz = cli.floorZ();
        Protocol29Helpers.awaitChunk(cli, px, pz);
        Protocol29Packet.ItemSlot obs = Protocol29WireWrite.plainItem(49, 16, 0);
        Protocol29Packet.ItemSlot flint = Protocol29WireWrite.plainItem(259, 1, 0);
        Protocol29Helpers.giveHotbar(cli, 0, obs);
        Protocol29Helpers.giveHotbar(cli, 1, flint);
        cli.chatFence("FORGE_PORTAL_TOOLS");
        for (int dz = -1; dz <= 2; dz++) {
          Protocol29Helpers.placeBlock(cli, 0, obs, px, 3, pz + dz, 1, 49);
        }
        for (int y = 4; y <= 6; y++) {
          Protocol29Helpers.placeBlock(cli, 0, obs, px, y, pz - 1, 1, 49);
          Protocol29Helpers.placeBlock(cli, 0, obs, px, y, pz + 2, 1, 49);
        }
        Protocol29Helpers.placeBlock(cli, 0, obs, px, 7, pz - 1, 1, 49);
        Protocol29Helpers.placeBlock(cli, 0, obs, px, 8, pz - 1, 3, 49);
        Protocol29Helpers.placeBlock(cli, 0, obs, px, 8, pz, 3, 49);
        Protocol29Helpers.placeBlock(cli, 0, obs, px, 7, pz + 2, 1, 49);
        Protocol29WireWrite.sendHeldItem(cli.out(), 1);
        Protocol29WireWrite.sendPlace(cli.out(), px, 4, pz, 1, flint);
        cli.readUntil(p -> p.id == 0x35 && p.intAt(3) == 90, 5000, "Portal Block 90");

        Protocol29Helpers.driveFlying(cli, 25, true);
        cli.chatFence("FORGE_PORTAL_COOLDOWN");
        Protocol29Packet toNether = enterPortal(cli, px + 0.5D, 5.0D, pz + 0.5D, -1);
        Protocol29Scenario.require(toNether.intAt(1) == 1 && toNether.intAt(2) == 1
            && toNether.intAt(3) == 128,
            "Nether Respawn fields: " + Arrays.toString(toNether.ints));
        double npX = cli.posX;
        double npY = cli.posY;
        double npZ = cli.posZ;
        cli.echoPosition(true);
        cli.readUntil(p -> p.id == 0x33, 10000, "Nether MapChunk 0x33");
        trace.append("nether_transfer=dim:-1,fml_dim_changed:true,chunk_0x33:true\n");

        boolean alongX = Math.abs(npX - Math.round(npX)) < 0.01D;
        double outX = alongX ? npX : npX + 1.0D;
        double outZ = alongX ? npZ + 1.0D : npZ;
        Protocol29Helpers.moveTo(cli, outX, npY, outZ, true);
        Protocol29Helpers.driveFlying(cli, 25, true);
        cli.chatFence("FORGE_NETHER_COOLDOWN");
        Protocol29Packet backOw = enterPortal(cli, npX, npY, npZ, 0);
        Protocol29Scenario.require(backOw.intAt(0) == 0 && backOw.intAt(3) == 256,
            "Overworld return fields");
        trace.append("overworld_return=dim:0,fml_dim_changed:true\n");
        cli.disconnect("Quitting");
      }
      String sig = "entitySpawn=type200+thrower+ISpawnHandler,dimTransfer=0->-1->0+FML";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static Protocol29Packet enterPortal(Protocol29Client cli, double x, double y, double z,
      int expectDim) throws Exception {
    Protocol29Helpers.moveTo(cli, x, y, z, true);
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
    long nextFly = System.nanoTime();
    Protocol29Packet respawn = null;
    boolean gotPos = false;
    boolean dimEvent = false;
    String dimPrefix = "DIM_CHANGED:" + expectDim + ":eid=" + cli.entityId;
    while (respawn == null || !gotPos || !dimEvent) {
      long now = System.nanoTime();
      Protocol29Scenario.require(now < deadline,
          "timed out waiting for Forge dimension transfer to " + expectDim);
      if (now >= nextFly) {
        Protocol29WireWrite.sendFlying(cli.out(), true);
        nextFly = now + TimeUnit.MILLISECONDS.toNanos(25);
      }
      try {
        Protocol29Packet p = cli.readNext(30);
        Protocol29Scenario.require(p != null, "EOF during dimension transfer to " + expectDim);
        if (p.id == 0x09 && p.intAt(0) == expectDim) {
          respawn = p;
        } else if (respawn != null && p.id == 0x0D) {
          gotPos = true;
        } else if (p.id == 0xFA && Protocol29ForgeClient.CH_FORGE.equals(p.strAt(0))
            && new String(p.bytes, StandardCharsets.UTF_8).equals(dimPrefix)) {
          dimEvent = true;
        }
      } catch (java.net.SocketTimeoutException ignored) {
      }
    }
    return respawn;
  }
}
