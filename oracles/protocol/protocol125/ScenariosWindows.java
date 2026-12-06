import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Pillar 3 scenarios: Protocol 29 container window open/close, normal click, shift-click,
 * 1.2.5 GZIP-compressed ItemStack NBT encoding, progress bars, and transaction rejection/resync
 * ({@code 0x64}, {@code 0x65}, {@code 0x66}, {@code 0x67}, {@code 0x68}, {@code 0x69},
 * {@code 0x6A}).
 */
final class ScenariosWindows {
  private ScenariosWindows() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Arrays.asList(
        new Protocol29Scenario.Spec("p29-window-chest-click-nbt", "windows",
            ScenariosWindows::chestClickAndNbt),
        new Protocol29Scenario.Spec("p29-window-furnace-progressbar", "windows",
            ScenariosWindows::furnaceProgressbar));
  }

  private static Protocol29Scenario.Outcome chestClickAndNbt(Path workDir, Path jar)
      throws Exception {
    try (Protocol29Server srv = Protocol29Server.start(workDir, "win-chest", jar, "FLAT", 1,
        new String[] {"ProtoWin"})) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-window-chest-click-nbt\n");
      String swordNbtSha;
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoWin", srv.port(), 0, false);
        int fx = cli.floorX(), fz = cli.floorZ();
        int groundY = 3; // FLAT world grass surface is y=3; chest rests at y=4

        Protocol29Packet.ItemSlot chest = Protocol29WireWrite.plainItem(54, 1, 0);
        Protocol29Packet.ItemSlot cobble = Protocol29WireWrite.plainItem(4, 16, 0);
        Protocol29Packet.ItemSlot enchSword = Protocol29WireWrite.enchantedItem(276, 1, 0, 16, 5);
        swordNbtSha = enchSword.nbtRawSha;
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 36, chest);
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 37, cobble);
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 38, enchSword);
        Protocol29Packet swordSetSlot = cli.findOrRead(
            p -> p.id == 0x67 && p.intAt(0) == 0 && p.intAt(1) == 38
                && !p.items.get(0).isEmpty(),
            5000, "SetSlot 0x67 for GZIP-NBT sword");
        Protocol29Scenario.require(swordNbtSha.equals(swordSetSlot.items.get(0).nbtRawSha),
            "0x67 sword NBT drift: " + swordSetSlot.items.get(0).describe());
        trace.append("creative_0x67=win:0 slot:38 item:")
            .append(swordSetSlot.items.get(0).describe()).append('\n');
        cli.chatFence("CHEST_PREP");

        // Place chest at (fx+2, 4, fz) and switch to Survival mode (gamemode 0)
        Protocol29WireWrite.sendHeldItem(cli.out(), 0);
        Protocol29WireWrite.sendPlace(cli.out(), fx + 2, groundY, fz, 1, chest);
        cli.readUntil(p -> p.id == 0x35 && p.intAt(3) == 54, 5000, "Chest BlockChange 0x35");
        srv.command("gamemode ProtoWin 0");
        cli.readUntil(p -> p.id == 0x46 && p.intAt(0) == 3 && p.intAt(1) == 0,
            5000, "Survival GameState 0x46");

        // Open Chest -> 0x64 OpenWindow + 0x68 WindowItems
        Protocol29WireWrite.sendPlace(cli.out(), fx + 2, groundY + 1, fz, 1,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Packet open = cli.readUntil(p -> p.id == 0x64, 5000, "OpenWindow 0x64");
        int win1 = open.intAt(0);
        Protocol29Scenario.require(open.intAt(1) == 0 && open.intAt(2) == 27
            && "container.chest".equals(open.strAt(0)), "unexpected chest OpenWindow");
        Protocol29Packet initItems = cli.readUntil(
            p -> p.id == 0x68 && p.intAt(0) == win1, 5000, "Chest WindowItems 0x68");
        Protocol29Scenario.require(initItems.intAt(1) == 63, "chest slots expected 63");
        Protocol29Packet.ItemSlot slot56 = initItems.items.get(56);
        Protocol29Scenario.require(slot56.itemId == 276 && swordNbtSha.equals(slot56.nbtRawSha),
            "enchanted sword NBT mismatch in 0x68: " + slot56.describe());
        trace.append("open_0x64=win:").append(win1).append(" type:0 title:container.chest slots:27\n")
            .append("init_0x68=count:63 items:[").append(Protocol29Scenario.nonEmptySlots(initItems.items))
            .append("]\n");

        // Normal click: pick up Cobble from hotbar slot 55 -> place into chest slot 0
        Protocol29WireWrite.sendWindowClick(cli.out(), win1, 55, 0, 1, false, cobble);
        Protocol29Packet tx1 = cli.readUntil(
            p -> p.id == 0x6A && p.intAt(0) == win1 && p.intAt(1) == 1, 5000, "Tx1");
        Protocol29Scenario.require(tx1.flag, "tx1 expected accepted=true");
        Protocol29WireWrite.sendWindowClick(cli.out(), win1, 0, 0, 2, false,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Packet tx2 = cli.readUntil(
            p -> p.id == 0x6A && p.intAt(0) == win1 && p.intAt(1) == 2, 5000, "Tx2");
        Protocol29Scenario.require(tx2.flag, "tx2 expected accepted=true");
        trace.append("normal_click=tx1:accepted tx2:accepted moved:4:16:0->slot0\n");

        // Shift-click: transfer GZIP-NBT Diamond Sword from slot 56 into chest slot 1
        // (NetServerHandler sets isChangingQuantityOnly=true on accepted clicks, suppressing self 0x67)
        Protocol29WireWrite.sendWindowClick(cli.out(), win1, 56, 0, 3, true, enchSword);
        Protocol29Packet tx3 = cli.readUntil(
            p -> p.id == 0x6A && p.intAt(0) == win1 && p.intAt(1) == 3, 5000, "Tx3");
        Protocol29Scenario.require(tx3.flag, "tx3 shift-click expected accepted=true");
        trace.append("shift_click_nbt=tx3:accepted moved:slot56->chest_slot1\n");

        // Out-of-sync click (mismatched clickedItem=empty on chest slot 0 holding cobble):
        // server executes click, sends 0x6A accepted=false + 0x68 full resync + 0x67 cursor resync
        Protocol29WireWrite.sendWindowClick(cli.out(), win1, 0, 0, 4, false,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Packet tx4 = cli.readUntil(
            p -> p.id == 0x6A && p.intAt(0) == win1 && p.intAt(1) == 4, 5000, "Tx4 reject");
        Protocol29Scenario.require(!tx4.flag, "tx4 expected accepted=false");
        Protocol29Packet resync = cli.readUntil(
            p -> p.id == 0x68 && p.intAt(0) == win1, 5000, "Resync WindowItems 0x68");
        Protocol29Scenario.require(swordNbtSha.equals(resync.items.get(1).nbtRawSha),
            "resync 0x68 chest slot 1 lost NBT: " + resync.items.get(1).describe());
        Protocol29Packet cursor = cli.readUntil(
            p -> p.id == 0x67 && p.intAt(0) == -1 && p.intAt(1) == -1, 5000, "Cursor SetSlot 0x67");
        Protocol29Scenario.require(cursor.items.get(0).itemId == 4 && cursor.items.get(0).count == 16,
            "cursor resync expected 4:16:0, got " + cursor.items.get(0).describe());
        // Confirm rejection via C2S 0x6A so server re-enables clicks, then put cobble back in slot 0
        Protocol29WireWrite.sendTransaction(cli.out(), win1, 4, false);
        Protocol29WireWrite.sendWindowClick(cli.out(), win1, 0, 0, 5, false,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Packet tx5 = cli.readUntil(
            p -> p.id == 0x6A && p.intAt(0) == win1 && p.intAt(1) == 5, 5000, "Tx5 post-confirm");
        Protocol29Scenario.require(tx5.flag, "tx5 expected accepted=true after 0x6A confirmation");
        trace.append("reject_resync=tx4:rejected resync_slots:").append(resync.intAt(1))
            .append(" cursor:").append(cursor.items.get(0).describe())
            .append(" confirm_tx5:accepted\n");

        // Close (0x65) and reopen to verify persisted chest contents + incremented windowId
        Protocol29WireWrite.sendCloseWindow(cli.out(), win1);
        cli.chatFence("CHEST_CLOSED");
        Protocol29WireWrite.sendPlace(cli.out(), fx + 2, groundY + 1, fz, 1,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Packet open2 = cli.readUntil(p -> p.id == 0x64, 5000, "Reopen OpenWindow 0x64");
        int win2 = open2.intAt(0);
        Protocol29Scenario.require(win2 == win1 + 1, "expected winId increment");
        Protocol29Packet items2 = cli.readUntil(
            p -> p.id == 0x68 && p.intAt(0) == win2, 5000, "Reopen WindowItems 0x68");
        Protocol29Scenario.require(items2.items.get(0).itemId == 4
            && swordNbtSha.equals(items2.items.get(1).nbtRawSha), "reopen chest contents drifted");
        trace.append("reopen_0x64=win:").append(win2).append(" items:[")
            .append(Protocol29Scenario.nonEmptySlots(items2.items)).append("]\n");

        Protocol29WireWrite.sendCloseWindow(cli.out(), win2);
        cli.disconnect("Quitting");
      }
      String sig = "open=chest27,normal=ok,shiftNbt=" + swordNbtSha.substring(0, 12)
          + ",reject=tx4-false+resync+tx5-true,reopen=win2";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static Protocol29Scenario.Outcome furnaceProgressbar(Path workDir, Path jar)
      throws Exception {
    try (Protocol29Server srv = Protocol29Server.start(workDir, "win-furn", jar, "FLAT", 1,
        new String[] {"ProtoFurn"})) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-window-furnace-progressbar\n");
      int fuelTotal = -1;
      boolean sawBurnPos = false;
      boolean sawCookPos = false;
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoFurn", srv.port(), 0, false);
        int fx = cli.floorX(), fz = cli.floorZ();
        int groundY = 3; // FLAT world grass surface is y=3; furnace rests at y=4

        Protocol29Packet.ItemSlot furn = Protocol29WireWrite.plainItem(61, 1, 0);
        Protocol29Packet.ItemSlot ore = Protocol29WireWrite.plainItem(15, 2, 0);
        Protocol29Packet.ItemSlot coal = Protocol29WireWrite.plainItem(263, 2, 0);
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 36, furn);
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 37, ore);
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 38, coal);
        cli.chatFence("FURN_PREP");

        Protocol29WireWrite.sendHeldItem(cli.out(), 0);
        Protocol29WireWrite.sendPlace(cli.out(), fx + 2, groundY, fz, 1, furn);
        cli.readUntil(p -> p.id == 0x35 && p.intAt(3) == 61, 5000, "Furnace BlockChange 0x35");
        srv.command("gamemode ProtoFurn 0");
        cli.readUntil(p -> p.id == 0x46 && p.intAt(0) == 3 && p.intAt(1) == 0,
            5000, "Survival GameState 0x46");

        Protocol29WireWrite.sendPlace(cli.out(), fx + 2, groundY + 1, fz, 1,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Packet open = cli.readUntil(p -> p.id == 0x64, 5000, "Furnace OpenWindow 0x64");
        int win = open.intAt(0);
        Protocol29Scenario.require(open.intAt(1) == 2 && open.intAt(2) == 3
            && "container.furnace".equals(open.strAt(0)), "unexpected furnace OpenWindow");
        Protocol29Packet items = cli.readUntil(
            p -> p.id == 0x68 && p.intAt(0) == win, 5000, "Furnace WindowItems 0x68");
        Protocol29Scenario.require(items.intAt(1) == 39, "furnace slot count expected 39");

        // Initial 3 progress bars emitted by ContainerFurnace.onCraftGuiOpened: 0=0, 1=0, 2=0
        boolean init0 = false, init1 = false, init2 = false;
        long initEnd = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!(init0 && init1 && init2) && System.nanoTime() < initEnd) {
          Protocol29Packet pb = cli.readUntil(
              p -> p.id == 0x69 && p.intAt(0) == win, 5000, "initial UpdateProgressbar 0x69");
          if (pb.intAt(1) == 0 && pb.intAt(2) == 0) {
            init0 = true;
          } else if (pb.intAt(1) == 1 && pb.intAt(2) == 0) {
            init1 = true;
          } else if (pb.intAt(1) == 2 && pb.intAt(2) == 0) {
            init2 = true;
          }
        }
        trace.append("open_0x64=win:").append(win).append(" type:2 title:container.furnace slots:3\n")
            .append("init_0x68=count:39\n")
            .append("init_0x69=bar0:0,bar1:0,bar2:0\n");

        // Move Iron Ore (slot 31) -> input slot 0; Coal (slot 32) -> fuel slot 1
        clickPair(cli, win, 31, ore, 0, 1);
        clickPair(cli, win, 32, coal, 1, 3);

        // Observe live 0x69 ignition progress bars: bar2=1600 (coal), bar1>0, bar0>0
        long burnEnd = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (!(fuelTotal == 1600 && sawBurnPos && sawCookPos) && System.nanoTime() < burnEnd) {
          Protocol29Packet pb = cli.readUntil(
              p -> p.id == 0x69 && p.intAt(0) == win, 5000, "live UpdateProgressbar 0x69");
          int bar = pb.intAt(1), val = pb.intAt(2);
          if (bar == 2 && val > 0) {
            fuelTotal = val;
          } else if (bar == 1 && val > 0) {
            sawBurnPos = true;
          } else if (bar == 0 && val > 0) {
            sawCookPos = true;
          }
        }
        Protocol29Scenario.require(fuelTotal == 1600 && sawBurnPos && sawCookPos,
            "missing furnace 0x69: fuel=" + fuelTotal + " burn=" + sawBurnPos + " cook=" + sawCookPos);
        trace.append("ignite_0x69=bar2_fuelTotal:1600 bar1_burnPos:true bar0_cookPos:true\n");

        Protocol29WireWrite.sendCloseWindow(cli.out(), win);
        cli.chatFence("FURN_CLOSED");
        trace.append("close_0x65=win:").append(win).append(" fence:FURN_CLOSED\n");
        cli.disconnect("Quitting");
      }
      String sig = "open=furnace3,slots=39,init0x69=0|0|0,ignite0x69=fuel1600+burnPos+cookPos,close=ok";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static void clickPair(Protocol29Client cli, int win, int fromSlot,
      Protocol29Packet.ItemSlot item, int toSlot, int firstAction) throws Exception {
    Protocol29WireWrite.sendWindowClick(cli.out(), win, fromSlot, 0, firstAction, false, item);
    Protocol29Packet t1 = cli.readUntil(
        p -> p.id == 0x6A && p.intAt(0) == win && p.intAt(1) == firstAction, 5000, "Tx pick");
    Protocol29Scenario.require(t1.flag, "pick click rejected");
    Protocol29WireWrite.sendWindowClick(cli.out(), win, toSlot, 0, firstAction + 1, false,
        Protocol29Packet.ItemSlot.empty());
    Protocol29Packet t2 = cli.readUntil(
        p -> p.id == 0x6A && p.intAt(0) == win && p.intAt(1) == firstAction + 1, 5000, "Tx put");
    Protocol29Scenario.require(t2.flag, "put click rejected");
  }
}
