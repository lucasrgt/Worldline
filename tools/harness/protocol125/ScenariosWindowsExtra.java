import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

/**
 * Extended container window scenarios: 2x2 inventory crafting, 3x3 workbench ({@code 0x64} type 1)
 * with matrix drop on close, double chest ({@code 0x64} type 0, 54 slots) with {@code 0x36} lid
 * viewer count, right-click half split, merge, and outside-window drop ({@code slot=-999}), plus
 * dispenser ({@code 0x64} type 3) and server-forced {@code 0x65} CloseWindow on walk-away.
 */
final class ScenariosWindowsExtra {
  private ScenariosWindowsExtra() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Collections.singletonList(
        new Protocol29Scenario.Spec("p29-window-workbench-doublechest-dispenser", "windows",
            ScenariosWindowsExtra::workbenchDoubleChestDispenser));
  }

  private static Protocol29Scenario.Outcome workbenchDoubleChestDispenser(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.ops = new String[] {"ProtoCont"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "win-cont", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-window-workbench-doublechest-dispenser\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoCont", srv.port(), 0, false);
        int fx = cli.floorX(), fz = cli.floorZ();

        Protocol29Packet.ItemSlot log = Protocol29WireWrite.plainItem(17, 2, 0);
        Protocol29Packet.ItemSlot bench = Protocol29WireWrite.plainItem(58, 1, 0);
        Protocol29Packet.ItemSlot chest = Protocol29WireWrite.plainItem(54, 2, 0);
        Protocol29Packet.ItemSlot disp = Protocol29WireWrite.plainItem(23, 1, 0);
        Protocol29Packet.ItemSlot cobble = Protocol29WireWrite.plainItem(4, 16, 0);
        Protocol29Packet.ItemSlot arrow = Protocol29WireWrite.plainItem(262, 4, 0);
        Protocol29Helpers.giveHotbar(cli, 0, log);
        Protocol29Helpers.giveHotbar(cli, 1, bench);
        Protocol29Helpers.giveHotbar(cli, 2, chest);
        Protocol29Helpers.giveHotbar(cli, 3, disp);
        Protocol29Helpers.giveHotbar(cli, 4, cobble);
        Protocol29Helpers.giveHotbar(cli, 5, arrow);
        cli.chatFence("CONT_SLOTS");

        // Place workbench, double chest, and dispenser before switching to survival
        Protocol29Helpers.placeBlock(cli, 1, bench, fx + 2, 3, fz - 1, 1, 58);
        Protocol29Helpers.placeBlock(cli, 2, chest, fx + 2, 3, fz, 1, 54);
        Protocol29Helpers.placeBlock(cli, 2, chest, fx + 2, 3, fz + 1, 1, 54);
        Protocol29Helpers.placeBlock(cli, 3, disp, fx + 2, 3, fz + 3, 1, 23);
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoCont", 0);

        // 1) 2x2 inventory crafting (window 0): 1 Log (17) -> 4 Planks (5:4:0)
        Protocol29Helpers.clickAccept(cli, 0, 36, 0, 1, false, log);
        Protocol29Helpers.clickAccept(cli, 0, 1, 1, 2, false, Protocol29Packet.ItemSlot.empty());
        Protocol29Helpers.clickAccept(cli, 0, 36, 0, 3, false, Protocol29Packet.ItemSlot.empty());
        Protocol29Packet.ItemSlot planks4 = Protocol29WireWrite.plainItem(5, 4, 0);
        Protocol29Helpers.clickAccept(cli, 0, 0, 0, 4, true, planks4);
        cli.chatFence("CRAFT_2X2");
        trace.append("craft_2x2=win:0 in:17:1:0 out:5:4:0 shift_taken:true\n");

        // 2) 3x3 Workbench (type 1, 9 slots, 0x68 count=46): 2 Planks -> 4 Sticks + close drop
        Protocol29WireWrite.sendPlace(cli.out(), fx + 2, 4, fz - 1, 1,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Packet wbOpen = cli.readUntil(p -> p.id == 0x64, 5000, "Workbench OpenWindow");
        int wbWin = wbOpen.intAt(0);
        Protocol29Scenario.require(wbOpen.intAt(1) == 1 && wbOpen.intAt(2) == 9
            && "Crafting".equals(wbOpen.strAt(0)), "unexpected workbench 0x64");
        Protocol29Packet wbItems = cli.readUntil(
            p -> p.id == 0x68 && p.intAt(0) == wbWin, 5000, "Workbench WindowItems");
        Protocol29Scenario.require(wbItems.intAt(1) == 46, "workbench slots expected 46");
        int plankSlot = findSlot(wbItems, 5);
        Protocol29Helpers.clickAccept(cli, wbWin, plankSlot, 0, 10, false, planks4);
        Protocol29Helpers.clickAccept(cli, wbWin, 1, 1, 11, false,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Helpers.clickAccept(cli, wbWin, 4, 1, 12, false,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Helpers.clickAccept(cli, wbWin, plankSlot, 0, 13, false,
            Protocol29Packet.ItemSlot.empty());
        // Craft output slot 0 holds 4 Sticks (280:4:0)
        Protocol29Packet.ItemSlot sticks4 = Protocol29WireWrite.plainItem(280, 4, 0);
        Protocol29Helpers.clickAccept(cli, wbWin, 0, 0, 14, true, sticks4);
        // Leave 1 plank in matrix slot 2 so closing drops it as 0x15 PickupSpawn
        Protocol29Packet.ItemSlot planks2 = Protocol29WireWrite.plainItem(5, 2, 0);
        Protocol29Helpers.clickAccept(cli, wbWin, plankSlot, 0, 15, false, planks2);
        Protocol29Helpers.clickAccept(cli, wbWin, 2, 1, 16, false,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Helpers.clickAccept(cli, wbWin, plankSlot, 0, 17, false,
            Protocol29Packet.ItemSlot.empty());
        Protocol29WireWrite.sendCloseWindow(cli.out(), wbWin);
        Protocol29Packet dropMatrix = cli.readUntil(
            p -> p.id == 0x15 && p.intAt(1) == 5 && p.intAt(2) == 1,
            5000, "Workbench close leftover PickupSpawn 0x15");
        trace.append("workbench_0x64=type:1 title:Crafting slots:9 inv_0x68:46 ")
            .append("crafted:280:4:0 close_drop:5:").append(dropMatrix.intAt(2)).append('\n');

        // 3) Double Chest (type 0, 54 slots, 0x68 count=90) + 0x36 lid open/close + split/merge/drop
        Protocol29WireWrite.sendPlace(cli.out(), fx + 2, 4, fz, 1,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Packet dcOpen = cli.readUntil(p -> p.id == 0x64, 5000, "DoubleChest OpenWindow");
        int dcWin = dcOpen.intAt(0);
        Protocol29Scenario.require(dcOpen.intAt(1) == 0 && dcOpen.intAt(2) == 54
            && "Large chest".equals(dcOpen.strAt(0)),
            "unexpected double chest 0x64: " + dcOpen.strAt(0) + " slots=" + dcOpen.intAt(2));
        Protocol29Packet dcItems = cli.readUntil(
            p -> p.id == 0x68 && p.intAt(0) == dcWin, 5000, "DoubleChest WindowItems");
        Protocol29Scenario.require(dcItems.intAt(1) == 90, "double chest 0x68 expected 90");
        cli.findOrRead(p -> p.id == 0x36 && p.intAt(3) == 1 && p.intAt(4) == 1,
            5000, "DoubleChest open lid 0x36");

        int cobSlot = findSlot(dcItems, 4);
        // Right-click split 16 -> pick up 8, put 8 into slot 0, pick remaining 8, merge into slot 0
        Protocol29Helpers.clickAccept(cli, dcWin, cobSlot, 1, 20, false, cobble);
        Protocol29Helpers.clickAccept(cli, dcWin, 0, 0, 21, false,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Packet.ItemSlot cob8 = Protocol29WireWrite.plainItem(4, 8, 0);
        Protocol29Helpers.clickAccept(cli, dcWin, cobSlot, 0, 22, false, cob8);
        Protocol29Helpers.clickAccept(cli, dcWin, 0, 0, 23, false, cob8);
        // Pick up merged 16 from slot 0 and drop outside window (slot=-999, btn=0)
        Protocol29Helpers.clickAccept(cli, dcWin, 0, 0, 24, false, cobble);
        int markDrop = cli.received().size();
        Protocol29Helpers.clickAccept(cli, dcWin, -999, 0, 25, false,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Helpers.findOrReadSince(cli, markDrop,
            p -> p.id == 0x15 && p.intAt(1) == 4 && p.intAt(2) == 16,
            5000, "Outside-window drop PickupSpawn 0x15");
        Protocol29WireWrite.sendCloseWindow(cli.out(), dcWin);
        cli.readUntil(p -> p.id == 0x36 && p.intAt(3) == 1 && p.intAt(4) == 0,
            5000, "DoubleChest close lid 0x36");
        trace.append("doublechest_0x64=type:0 title:Large-chest slots:54 inv_0x68:90 ")
            .append("lid_0x36:1->0 split_merge:16->8+8->16 outside_drop:4:16:0\n");

        // 4) Dispenser (type 3, 9 slots, 0x68 count=45) + walk-away server-forced 0x65 CloseWindow
        Protocol29WireWrite.sendPlace(cli.out(), fx + 2, 4, fz + 3, 1,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Packet dOpen = cli.readUntil(p -> p.id == 0x64, 5000, "Dispenser OpenWindow");
        int dWin = dOpen.intAt(0);
        Protocol29Scenario.require(dOpen.intAt(1) == 3 && dOpen.intAt(2) == 9
            && "container.dispenser".equals(dOpen.strAt(0)), "unexpected dispenser 0x64");
        Protocol29Packet dItems = cli.readUntil(
            p -> p.id == 0x68 && p.intAt(0) == dWin, 5000, "Dispenser WindowItems");
        Protocol29Scenario.require(dItems.intAt(1) == 45, "dispenser 0x68 expected 45");
        int arrSlot = findSlot(dItems, 262);
        Protocol29Helpers.movePair(cli, dWin, arrSlot, arrow, 0, 30);
        // Walk 12 blocks away so ContainerDispenser.canInteractWith() fails -> S2C 0x65
        Protocol29Helpers.moveTo(cli, cli.posX - 12.0D, 4.0D, cli.posZ, true);
        Protocol29Packet s2cClose = cli.readUntil(
            p -> p.id == 0x65 && p.intAt(0) == dWin, 5000, "Server-forced CloseWindow 0x65");
        trace.append("dispenser_0x64=type:3 title:container.dispenser slots:9 inv_0x68:45 ")
            .append("forced_close_0x65=win:").append(s2cClose.intAt(0)).append('\n');

        cli.disconnect("Quitting");
      }
      String sig = "craft2x2=ok,wb3x3=type1+drop,dblChest=type0:54+lid+split+drop999,disp=type3+s2cClose";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static int findSlot(Protocol29Packet windowItems, int itemId) {
    for (int i = 0; i < windowItems.items.size(); i++) {
      if (windowItems.items.get(i).itemId == itemId) {
        return i;
      }
    }
    throw new IllegalStateException("item " + itemId + " not found in WindowItems");
  }
}
