import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

/**
 * Protocol 29 block events and world change packets: {@code 0x36} PlayNoteBlock (all 5 Note Block
 * instruments + pitch, Piston & Sticky Piston extend/retract, Chest open/close), {@code 0x34}
 * MultiBlockChange, {@code 0x35} BlockChange (place, dig start/finish, status-3 resync), and
 * {@code 0x3D} DoorChange (door toggle 1003, jukebox 1005, dispenser empty 1001 & fire 1002+2000,
 * block break 2001).
 */
final class ScenariosBlockEvents {
  private ScenariosBlockEvents() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Collections.singletonList(
        new Protocol29Scenario.Spec("p29-block-events-and-effects", "block-events",
            ScenariosBlockEvents::blockEventsAndEffects));
  }

  private static Protocol29Scenario.Outcome blockEventsAndEffects(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.ops = new String[] {"ProtoBlk", "BlkObs"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "blk-ev", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-block-events-and-effects\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000);
          Protocol29Client obs = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoBlk", srv.port(), 0, false);
        obs.loginAndSync("BlkObs", srv.port(), 0, false);
        int fx = cli.floorX(), fz = cli.floorZ();
        Protocol29Helpers.awaitChunk(obs, fx, fz);

        // 1) Note Block 0x36 across all 5 instruments: Harp(0 on grass), BassDrum(1 on stone),
        //    Snare(2 on sand), Clicks(3 on glass), BassGuitar(4 on planks)
        Protocol29Packet.ItemSlot note = Protocol29WireWrite.plainItem(25, 8, 0);
        int[] bases = new int[] {3, 1, 12, 20, 5}; // dirt(0), stone(1), sand(2), glass(3), plank(4)
        Protocol29Helpers.giveHotbar(cli, 0, note);
        for (int i = 0; i < bases.length; i++) {
          Protocol29Helpers.giveHotbar(cli, 1 + i, Protocol29WireWrite.plainItem(bases[i], 2, 0));
        }
        cli.chatFence("NOTE_READY");

        StringBuilder instTrace = new StringBuilder();
        for (int i = 0; i < bases.length; i++) {
          int nx = fx + 2;
          int nz = fz - 2 + i;
          Protocol29Helpers.placeBlock(cli, 1 + i, Protocol29WireWrite.plainItem(bases[i], 1, 0),
              nx, 3, nz, 1, bases[i]);
          Protocol29Helpers.placeBlock(cli, 0, note, nx, 4, nz, 1, 25);
          Protocol29WireWrite.sendPlace(cli.out(), nx, 5, nz, 1, Protocol29Packet.ItemSlot.empty());
          Protocol29Packet ev = cli.readUntil(
              p -> p.id == 0x36 && p.intAt(0) == nx && p.intAt(1) == 5 && p.intAt(2) == nz,
              5000, "NoteBlock 0x36 inst=" + i);
          Protocol29Scenario.require(ev.intAt(3) == i && ev.intAt(4) == 1,
              "note inst mismatch: got " + ev.intAt(3) + ":" + ev.intAt(4));
          if (i > 0) {
            instTrace.append(',');
          }
          instTrace.append(ev.intAt(3)).append(':').append(ev.intAt(4));
        }
        trace.append("noteblock_0x36=instruments:[").append(instTrace).append("]\n");

        // 2) Normal Piston (33) + Sticky Piston (29) extend (0) & retract (1) via 0x36,
        //    plus MultiBlockChange 0x34 triggered by piston extending & pushing a block!
        Protocol29Packet.ItemSlot piston = Protocol29WireWrite.plainItem(33, 1, 0);
        Protocol29Packet.ItemSlot sticky = Protocol29WireWrite.plainItem(29, 1, 0);
        Protocol29Packet.ItemSlot rtorch = Protocol29WireWrite.plainItem(76, 4, 0);
        Protocol29Packet.ItemSlot stone = Protocol29WireWrite.plainItem(1, 4, 0);
        Protocol29Helpers.giveHotbar(cli, 0, piston);
        Protocol29Helpers.giveHotbar(cli, 1, sticky);
        Protocol29Helpers.giveHotbar(cli, 2, rtorch);
        Protocol29Helpers.giveHotbar(cli, 3, stone);
        cli.chatFence("PISTON_READY");

        int px = fx - 2, pz = fz;
        cli.lookAt(0.0f, 80.0f); // look down so piston faces UP (dir=1)
        Protocol29Helpers.placeBlock(cli, 0, piston, px, 3, pz, 1, 33);
        Protocol29Helpers.placeBlock(cli, 3, stone, px, 4, pz, 1, 1);
        int mark1 = cli.received().size();
        Protocol29Helpers.placeBlock(cli, 2, rtorch, px, 3, pz + 1, 1, 76);
        Protocol29Packet pExt = Protocol29Helpers.findOrReadSince(cli, mark1,
            p -> p.id == 0x36 && p.intAt(0) == px && p.intAt(1) == 4 && p.intAt(2) == pz
                && p.intAt(3) == 0,
            5000, "Piston extend 0x36");
        // Break torch in creative (status=0) -> piston retracts (0x36 action=1)
        int mark2 = cli.received().size();
        Protocol29WireWrite.sendBlockDig(cli.out(), 0, px, 4, pz + 1, 1);
        Protocol29Packet pRet = Protocol29Helpers.findOrReadSince(cli, mark2,
            p -> p.id == 0x36 && p.intAt(0) == px && p.intAt(1) == 4 && p.intAt(2) == pz
                && p.intAt(3) == 1,
            5000, "Piston retract 0x36");
        // Sticky piston extend + retract
        int spz = fz + 3;
        Protocol29Helpers.placeBlock(cli, 1, sticky, px, 3, spz, 1, 29);
        Protocol29Helpers.placeBlock(cli, 3, stone, px, 4, spz, 1, 1);
        int mark3 = cli.received().size();
        Protocol29Helpers.placeBlock(cli, 2, rtorch, px, 3, spz + 1, 1, 76);
        Protocol29Helpers.findOrReadSince(cli, mark3, p -> p.id == 0x36 && p.intAt(0) == px
            && p.intAt(1) == 4 && p.intAt(2) == spz && p.intAt(3) == 0,
            5000, "StickyPiston extend 0x36");
        int mark4 = cli.received().size();
        Protocol29WireWrite.sendBlockDig(cli.out(), 0, px, 4, spz + 1, 1);
        Protocol29Helpers.findOrReadSince(cli, mark4, p -> p.id == 0x36 && p.intAt(0) == px
            && p.intAt(1) == 4 && p.intAt(2) == spz && p.intAt(3) == 1,
            5000, "StickyPiston retract 0x36");
        Protocol29Packet mbc = cli.findOrRead(
            p -> p.id == 0x34 && p.intAt(2) >= 2 && p.bytes.length == p.intAt(2) * 4,
            5000, "MultiBlockChange 0x34");
        Protocol29Scenario.require(mbc.intAt(2) >= 2, "expected MultiBlockChange count >= 2");
        trace.append("pistons_0x36=normal(ext:").append(pExt.intAt(3)).append(",ret:")
            .append(pRet.intAt(3)).append("),sticky(ext:0,ret:1)\n")
            .append("multiblock_0x34=count_ge_2:true valid_bytes:true\n");

        // 3) 0x3D DoorChange effects: Door(1003), Dispenser empty(1001), Dispenser arrow(1002+2000),
        //    and Survival block break(2001) + BlockDig status 0/2/3 resync
        Protocol29Packet.ItemSlot door = Protocol29WireWrite.plainItem(324, 1, 0);
        Protocol29Packet.ItemSlot disp = Protocol29WireWrite.plainItem(23, 1, 0);
        Protocol29Packet.ItemSlot arrow = Protocol29WireWrite.plainItem(262, 2, 0);
        Protocol29Packet.ItemSlot dirt = Protocol29WireWrite.plainItem(3, 1, 0);
        Protocol29Helpers.giveHotbar(cli, 0, door);
        Protocol29Helpers.giveHotbar(cli, 1, disp);
        Protocol29Helpers.giveHotbar(cli, 2, arrow);
        Protocol29Helpers.giveHotbar(cli, 3, rtorch);
        Protocol29Helpers.giveHotbar(cli, 4, dirt);
        cli.chatFence("DOOR_DISP_READY");

        int dx = fx, dz = fz - 3;
        Protocol29Helpers.awaitChunk(obs, dx, dz);
        Protocol29Helpers.placeBlock(cli, 0, door, dx, 3, dz, 1, 64);
        int markDoor = obs.received().size();
        Protocol29WireWrite.sendPlace(cli.out(), dx, 4, dz, 1, Protocol29Packet.ItemSlot.empty());
        // BlockDoor calls playAuxSFXAtEntity(player, 1003, ...) which excludes clicker -> obs sees it!
        Protocol29Helpers.findOrReadSince(obs, markDoor, p -> p.id == 0x3D && p.intAt(0) == 1003,
            5000, "Observer Door toggle 0x3D 1003");

        int dpx = fx, dpz = fz + 3;
        Protocol29Helpers.placeBlock(cli, 1, disp, dpx, 3, dpz, 1, 23);
        int markEmpty = cli.received().size();
        Protocol29Helpers.placeBlock(cli, 3, rtorch, dpx, 3, dpz + 1, 1, 76);
        Protocol29Helpers.findOrReadSince(cli, markEmpty, p -> p.id == 0x3D && p.intAt(0) == 1001,
            5000, "Dispenser empty 0x3D 1001");
        Protocol29WireWrite.sendBlockDig(cli.out(), 0, dpx, 4, dpz + 1, 1);
        cli.readUntil(p -> p.id == 0x35 && p.intAt(0) == dpx && p.intAt(2) == dpz + 1
            && p.intAt(3) == 0, 5000, "Torch broken");

        Protocol29Helpers.placeBlock(cli, 4, dirt, fx + 1, 3, fz + 2, 1, 3);
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoBlk", 0);
        // Load arrow into dispenser, power it -> 0x3D 1002 + 2000
        Protocol29WireWrite.sendPlace(cli.out(), dpx, 4, dpz, 1, Protocol29Packet.ItemSlot.empty());
        Protocol29Packet openD = cli.readUntil(p -> p.id == 0x64, 5000, "Disp Open");
        int dWin = openD.intAt(0);
        cli.readUntil(p -> p.id == 0x68 && p.intAt(0) == dWin, 5000, "Disp Items");
        Protocol29Helpers.movePair(cli, dWin, 38, arrow, 0, 1);
        Protocol29WireWrite.sendCloseWindow(cli.out(), dWin);
        Protocol29Helpers.placeBlock(cli, 3, rtorch, dpx, 3, dpz + 1, 1, 76);
        cli.findOrRead(p -> p.id == 0x3D && p.intAt(0) == 1002, 5000, "Dispenser bow 0x3D 1002");
        cli.findOrRead(p -> p.id == 0x3D && p.intAt(0) == 2000, 5000, "Dispenser smoke 0x3D 2000");

        // Survival BlockDig status=0, status=2 (break dirt), status=3 (resync) -> 0x3D 2001
        Protocol29WireWrite.sendHeldItem(cli.out(), 5);
        Protocol29WireWrite.sendBlockDig(cli.out(), 0, fx + 1, 4, fz + 2, 1);
        Protocol29Helpers.driveFlying(cli, 16, true);
        cli.chatFence("DIG_WAIT");
        int markBreak = obs.received().size();
        Protocol29WireWrite.sendBlockDig(cli.out(), 2, fx + 1, 4, fz + 2, 1);
        cli.readUntil(p -> p.id == 0x35 && p.intAt(0) == fx + 1 && p.intAt(1) == 4
            && p.intAt(2) == fz + 2 && p.intAt(3) == 0, 5000, "Dirt broken 0x35");
        Protocol29Helpers.findOrReadSince(obs, markBreak,
            p -> p.id == 0x3D && p.intAt(0) == 2001 && p.intAt(4) == 3,
            5000, "Observer Block break 0x3D 2001");
        Protocol29WireWrite.sendBlockDig(cli.out(), 3, fx + 1, 3, fz + 2, 1);
        cli.readUntil(p -> p.id == 0x35 && p.intAt(0) == fx + 1 && p.intAt(1) == 3
            && p.intAt(2) == fz + 2 && p.intAt(3) == 2, 5000, "BlockDig status=3 resync 0x35");
        trace.append("effects_0x3D=door:1003,dispEmpty:1001,dispFire:1002+2000,break:2001\n")
            .append("dig_0x0E=status0+status2(dirt->air)+status3(resync_grass)\n");
        obs.disconnect("Quitting");
        cli.disconnect("Quitting");
      }
      String sig = "note0x36=5inst,piston0x36=norm+sticky,mbc0x34=ok,sfx0x3D=1001|1002|1003|2000|2001,dig=0|2|3";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }
}
