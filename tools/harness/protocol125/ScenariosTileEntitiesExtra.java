import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

/**
 * Extended tile-entity coverage across all vanilla 1.2.5 tile-entity blocks: Chest, Furnace,
 * Dispenser, Brewing Stand, Enchanting Table, Note Block, Jukebox, Piston, MobSpawner, and Sign
 * (verifying chunk-sync description packets plus non-editable sign rejection after chunk reload).
 */
final class ScenariosTileEntitiesExtra {
  private ScenariosTileEntitiesExtra() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Collections.singletonList(
        new Protocol29Scenario.Spec("p29-tile-entity-all-and-sign-lock", "tile-entities",
            ScenariosTileEntitiesExtra::allTileEntitiesAndSignLock));
  }

  private static Protocol29Scenario.Outcome allTileEntitiesAndSignLock(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.ops = new String[] {"TEAll1", "TEAll2"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "te-all", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-tile-entity-all-and-sign-lock\n");
      int baseX, baseZ;
      try (Protocol29Client c1 = Protocol29Client.connect(srv.port(), 5000)) {
        c1.loginAndSync("TEAll1", srv.port(), 0, false);
        baseX = c1.floorX() + 2;
        baseZ = c1.floorZ();

        // Place 10 vanilla tile-entity blocks in a single chunk (y=4):
        // Chest(54), Furnace(61), Dispenser(23), BrewingStand(item 379->block 117),
        // EnchantTable(116), NoteBlock(25), Jukebox(84), Piston(33), Sign(item 323->63), Spawner(52)
        int[][] blocks = new int[][] {
            {54, 54}, {61, 61}, {23, 23}, {379, 117}, {116, 116},
            {25, 25}, {84, 84}, {33, 33}, {323, 63}, {52, 52}
        };
        for (int i = 0; i < blocks.length; i++) {
          int slot = i % 9;
          Protocol29Packet.ItemSlot item = Protocol29WireWrite.plainItem(blocks[i][0], 1, 0);
          Protocol29Helpers.giveHotbar(c1, slot, item);
          if (i == 8 || i == 9) {
            c1.chatFence("TE_SLOT_" + i);
          } else if (i == 0) {
            c1.chatFence("TE_SLOT_0");
          }
          int dz = i - 4;
          Protocol29Helpers.placeBlock(c1, slot, item, baseX, 3, baseZ + dz, 1, blocks[i][1]);
        }

        int noteZ = baseZ + 1;
        int jukeZ = baseZ + 2;
        int signZ = baseZ + 4;
        int spwnZ = baseZ + 5;

        // Tune Note Block (dz=+1) -> 0x36 PlayNoteBlock (harp instrument=0, pitch=1)
        Protocol29WireWrite.sendPlace(c1.out(), baseX, 4, noteZ, 1,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Packet note = c1.readUntil(
            p -> p.id == 0x36 && p.intAt(0) == baseX && p.intAt(1) == 4 && p.intAt(2) == noteZ,
            5000, "NoteBlock PlayNoteBlock 0x36");
        trace.append("note_0x36=inst:").append(note.intAt(3))
            .append(" pitch:").append(note.intAt(4)).append('\n');

        // Jukebox (dz=+2): insert record 13 (2256) -> 0x3D 1005 data=2256, then eject -> data=0
        Protocol29Packet.ItemSlot disc = Protocol29WireWrite.plainItem(2256, 1, 0);
        Protocol29Helpers.giveHotbar(c1, 0, disc);
        c1.chatFence("DISC_READY");
        Protocol29WireWrite.sendHeldItem(c1.out(), 0);
        Protocol29WireWrite.sendPlace(c1.out(), baseX, 4, jukeZ, 1, disc);
        Protocol29Packet play = c1.readUntil(
            p -> p.id == 0x3D && p.intAt(0) == 1005 && p.intAt(4) == 2256,
            5000, "Jukebox insert 0x3D");
        Protocol29WireWrite.sendPlace(c1.out(), baseX, 4, jukeZ, 1,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Packet eject = c1.readUntil(
            p -> p.id == 0x3D && p.intAt(0) == 1005 && p.intAt(4) == 0,
            5000, "Jukebox eject 0x3D");
        trace.append("jukebox_0x3D=insert:").append(play.intAt(4))
            .append(" eject:").append(eject.intAt(4)).append('\n');

        // Edit Sign (dz=+4) -> 0x82 broadcast
        String[] signLines = new String[] {"TileAudit", "All10TEs", "LockedNext", ""};
        Protocol29WireWrite.sendUpdateSign(c1.out(), baseX, 4, signZ, signLines);
        c1.readUntil(p -> p.id == 0x82 && p.intAt(0) == baseX && p.intAt(1) == 4
            && p.intAt(2) == signZ && "TileAudit".equals(p.strAt(0)), 5000, "Sign 0x82");

        // Fresh client joins: verify MobSpawner 0x84 + Sign 0x82 arrive on chunk sync
        try (Protocol29Client c2 = Protocol29Client.connect(srv.port(), 5000)) {
          c2.loginAndSync("TEAll2", srv.port(), 0, false);
          Protocol29Packet sp = c2.findOrRead(
              p -> p.id == 0x84 && p.intAt(0) == baseX && p.intAt(1) == 4 && p.intAt(2) == spwnZ,
              5000, "ChunkSync Spawner 0x84");
          Protocol29Packet sg = c2.findOrRead(
              p -> p.id == 0x82 && p.intAt(0) == baseX && p.intAt(1) == 4 && p.intAt(2) == signZ,
              5000, "ChunkSync Sign 0x82");
          Protocol29Scenario.require(sp.intAt(3) == 1 && sp.intAt(4) == 90, "spawner 0x84 drift");
          Protocol29Scenario.require("TileAudit".equals(sg.strAt(0)), "sign 0x82 drift");
          trace.append("chunk_sync_te=spawner_0x84(action:1,c1:90),sign_0x82(TileAudit)\n");
          c2.disconnect("Quitting");
        }

        // Place & edit a second sign outside the 128-block spawn keep-alive radius so walking away
        // triggers ChunkProviderServer.dropChunk -> Anvil save -> reload with isEditable=false!
        double origX = c1.posX;
        double origZ = c1.posZ;
        Protocol29Helpers.moveTo(c1, origX + 224.0D, 4.0D, origZ, true);
        int farX = c1.floorX() + 2;
        int farZ = c1.floorZ();
        Protocol29Helpers.awaitChunk(c1, farX, farZ);
        Protocol29Packet.ItemSlot signItem = Protocol29WireWrite.plainItem(323, 1, 0);
        Protocol29Helpers.giveHotbar(c1, 0, signItem);
        c1.chatFence("FAR_SIGN_READY");
        Protocol29Helpers.placeBlock(c1, 0, signItem, farX, 3, farZ, 1, 63);
        Protocol29WireWrite.sendUpdateSign(c1.out(), farX, 4, farZ,
            new String[] {"FarSign", "WillLock", "", ""});
        c1.readUntil(p -> p.id == 0x82 && p.intAt(0) == farX && p.intAt(2) == farZ
            && "FarSign".equals(p.strAt(0)), 5000, "Far Sign 0x82");
        Protocol29Helpers.moveTo(c1, origX, 4.0D, origZ, true);
        c1.readUntil(p -> p.id == 0x32 && !p.flag
            && p.intAt(0) == (farX >> 4) && p.intAt(1) == (farZ >> 4),
            8000, "Far chunk PreChunk unload");
        c1.chatFence("FAR_UNLOADED");
        Protocol29Helpers.moveTo(c1, origX + 224.0D, 4.0D, origZ, true);
        c1.readUntil(p -> p.id == 0x82 && p.intAt(0) == farX && p.intAt(2) == farZ,
            8000, "Reloaded Far Sign 0x82");
        int mark = srv.logCount();
        Protocol29WireWrite.sendUpdateSign(c1.out(), farX, 4, farZ,
            new String[] {"Tampered", "", "", ""});
        srv.awaitLogSince(mark, "just tried to change non-editable sign", 5);
        c1.chatFence("SIGN_LOCK_OK");
        trace.append("reloaded_sign_edit=rejected_non_editable:true\n");
        c1.disconnect("Quitting");
      }
      String sig = "placed=10TEs,note0x36=0:1,juke0x3D=2256->0,sync=0x84+0x82,signLock=rejected";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }
}
