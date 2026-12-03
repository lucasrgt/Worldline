import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Dedicated Protocol 29 container scenarios for 1.2.5 Brewing Stand ({@code 0x64} type 5,
 * {@code 0x69} brew-time countdown, {@code 0x67} brewed potion output) and Enchanting Table
 * ({@code 0x64} type 4, bookshelf-boosted {@code 0x69} levels, {@code 0x6C}
 * {@code Packet108EnchantItem}, GZIP-NBT enchanted output {@code 0x67}, and {@code 0x2B} XP
 * deduction).
 */
final class ScenariosBrewingEnchant {
  private ScenariosBrewingEnchant() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Arrays.asList(
        new Protocol29Scenario.Spec("p29-window-brewing-stand", "windows",
            ScenariosBrewingEnchant::brewingStand),
        new Protocol29Scenario.Spec("p29-window-enchanting-table", "windows",
            ScenariosBrewingEnchant::enchantingTable));
  }

  private static Protocol29Scenario.Outcome brewingStand(Path workDir, Path jar) throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.ops = new String[] {"ProtoBrew"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "win-brew", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-window-brewing-stand\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoBrew", srv.port(), 0, false);
        int fx = cli.floorX(), fz = cli.floorZ();

        Protocol29Packet.ItemSlot stand = Protocol29WireWrite.plainItem(379, 1, 0);
        Protocol29Packet.ItemSlot water = Protocol29WireWrite.plainItem(373, 1, 0);
        Protocol29Packet.ItemSlot wart = Protocol29WireWrite.plainItem(372, 1, 0);
        Protocol29Helpers.giveHotbar(cli, 0, stand);
        Protocol29Helpers.giveHotbar(cli, 1, water);
        Protocol29Helpers.giveHotbar(cli, 2, wart);
        cli.chatFence("BREW_SLOTS");

        Protocol29Helpers.placeBlock(cli, 0, stand, fx + 2, 3, fz, 1, 117);
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoBrew", 0);

        Protocol29WireWrite.sendPlace(cli.out(), fx + 2, 4, fz, 1,
            Protocol29Packet.ItemSlot.empty());
        Protocol29Packet open = cli.readUntil(p -> p.id == 0x64, 5000, "Brewing OpenWindow");
        int win = open.intAt(0);
        Protocol29Scenario.require(open.intAt(1) == 5 && open.intAt(2) == 4
            && "container.brewing".equals(open.strAt(0)), "unexpected brewing 0x64");
        Protocol29Packet items = cli.readUntil(
            p -> p.id == 0x68 && p.intAt(0) == win, 5000, "Brewing WindowItems");
        Protocol29Scenario.require(items.intAt(1) == 40, "brewing 0x68 expected 40");
        Protocol29Packet initBar = cli.findOrRead(
            p -> p.id == 0x69 && p.intAt(0) == win && p.intAt(1) == 0 && p.intAt(2) == 0,
            5000, "initial brewing 0x69");
        trace.append("open_0x64=win:").append(win).append(" type:5 title:container.brewing ")
            .append("slots:4 inv_0x68:40 init_0x69=bar0:").append(initBar.intAt(2)).append('\n');

        // Hotbar slots in BrewingStand container are 31..39: water=32, wart=33
        Protocol29Helpers.movePair(cli, win, 32, water, 0, 1);
        Protocol29Helpers.movePair(cli, win, 33, wart, 3, 3);

        boolean sawStart = false;
        boolean sawMid = false;
        boolean sawZeroAfterStart = false;
        boolean sawAwkward = false;
        int prevVal = 9999;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(35);
        while (!(sawStart && sawMid && sawZeroAfterStart && sawAwkward)
            && System.nanoTime() < deadline) {
          try {
            Protocol29Packet p = cli.readNext(150);
            if (p == null) {
              throw new IllegalStateException("EOF while brewing");
            }
            if (p.id == 0x69 && p.intAt(0) == win && p.intAt(1) == 0) {
              int v = p.intAt(2);
              if (!sawStart && v >= 350 && v <= 400) {
                sawStart = true;
                prevVal = v;
              } else if (sawStart) {
                Protocol29Scenario.require(v <= prevVal, "brewTime increased: " + prevVal + "->" + v);
                prevVal = v;
                if (v > 0 && v <= 200) {
                  sawMid = true;
                }
                if (v == 0) {
                  sawZeroAfterStart = true;
                }
              }
            } else if (p.id == 0x67 && p.intAt(0) == win && p.intAt(1) == 0) {
              Protocol29Packet.ItemSlot out = p.items.get(0);
              if (out.itemId == 373 && out.damage == 16) {
                sawAwkward = true;
              }
            }
          } catch (java.net.SocketTimeoutException ignored) {
            Protocol29WireWrite.sendFlying(cli.out(), true);
          }
        }
        Protocol29Scenario.require(sawStart && sawMid && sawZeroAfterStart && sawAwkward,
            "brewing incomplete: start=" + sawStart + " mid=" + sawMid
                + " zero=" + sawZeroAfterStart + " awkward=" + sawAwkward);
        trace.append("brew_0x69=countdown_400_to_0:monotonic\n")
            .append("output_0x67=slot:0 item:373:1:16\n");
        Protocol29WireWrite.sendCloseWindow(cli.out(), win);
        cli.disconnect("Quitting");
      }
      String sig = "open=brewing4,inv68=40,bar0x69=400->0,output0x67=373:1:16";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static Protocol29Scenario.Outcome enchantingTable(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.ops = new String[] {"ProtoEnch"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "win-ench", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-window-enchanting-table\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoEnch", srv.port(), 0, false);
        int tx = cli.floorX() + 3, tz = cli.floorZ();

        Protocol29Packet.ItemSlot table = Protocol29WireWrite.plainItem(116, 1, 0);
        Protocol29Packet.ItemSlot shelf = Protocol29WireWrite.plainItem(47, 16, 0);
        Protocol29Packet.ItemSlot sword = Protocol29WireWrite.plainItem(276, 1, 0);
        Protocol29Helpers.giveHotbar(cli, 0, table);
        Protocol29Helpers.giveHotbar(cli, 1, shelf);
        Protocol29Helpers.giveHotbar(cli, 2, sword);
        cli.chatFence("ENCH_SLOTS");

        Protocol29Helpers.placeBlock(cli, 0, table, tx, 3, tz, 1, 116);
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoEnch", 0);

        // Give 5000 XP so player easily affords any enchantment tier (max 50)
        srv.command("xp ProtoEnch 5000");
        Protocol29Packet xpBefore = cli.readUntil(
            p -> p.id == 0x2B && p.intAt(0) >= 40, 5000, "Experience 0x2B before enchant");
        int lvlBefore = xpBefore.intAt(0);

        // Phase 1: 0 bookshelves -> bar2 in [1..8]
        Protocol29WireWrite.sendPlace(cli.out(), tx, 4, tz, 1, Protocol29Packet.ItemSlot.empty());
        Protocol29Packet open1 = cli.readUntil(p -> p.id == 0x64, 5000, "Enchant OpenWindow 1");
        int win1 = open1.intAt(0);
        Protocol29Scenario.require(open1.intAt(1) == 4 && open1.intAt(2) == 9
            && "Enchanting".equals(open1.strAt(0)), "unexpected enchanting 0x64");
        Protocol29Packet items1 = cli.readUntil(
            p -> p.id == 0x68 && p.intAt(0) == win1, 5000, "Enchant WindowItems 1");
        Protocol29Scenario.require(items1.intAt(1) == 37, "enchanting 0x68 expected 37");
        Protocol29Helpers.movePair(cli, win1, 30, sword, 0, 1); // hotbar slot 2 -> idx 30
        int[] lvlsNoShelf = readThreeEnchantBars(cli, win1, true);
        Protocol29Scenario.require(lvlsNoShelf[2] >= 1 && lvlsNoShelf[2] <= 5,
            "unboosted bar2 out of range: " + lvlsNoShelf[2]);
        Protocol29Helpers.movePair(cli, win1, 0, sword, 30, 3);
        Protocol29WireWrite.sendCloseWindow(cli.out(), win1);
        cli.chatFence("ENCH_NOSHELF_DONE");

        // Phase 2: Surround table with 30 bookshelves (2 layers at y=4 and y=5 -> 1.2.5 max;
        // calcItemStackEnchantability guarantees bar2 in [16..50], disjoint from 0-shelf [1..5])
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoEnch", 1);
        int[][] shelfPos = new int[][] {
            {-2, -2}, {-1, -2}, {0, -2}, {1, -2}, {2, -2},
            {-2, 2}, {-1, 2}, {0, 2}, {1, 2}, {2, 2},
            {2, -1}, {2, 0}, {2, 1}, {-2, -1}, {-2, 1}
        };
        for (int[] off : shelfPos) {
          Protocol29Helpers.placeBlock(cli, 1, shelf, tx + off[0], 3, tz + off[1], 1, 47);
          Protocol29Helpers.placeBlock(cli, 1, shelf, tx + off[0], 4, tz + off[1], 1, 47);
        }
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoEnch", 0);

        Protocol29WireWrite.sendPlace(cli.out(), tx, 4, tz, 1, Protocol29Packet.ItemSlot.empty());
        Protocol29Packet open2 = cli.readUntil(p -> p.id == 0x64, 5000, "Enchant OpenWindow 2");
        int win2 = open2.intAt(0);
        cli.readUntil(p -> p.id == 0x68 && p.intAt(0) == win2, 5000, "Enchant WindowItems 2");
        Protocol29Helpers.movePair(cli, win2, 30, sword, 0, 10);
        int[] lvlsShelf = readThreeEnchantBars(cli, win2, true);
        Protocol29Scenario.require(lvlsShelf[2] >= 16,
            "bookshelf-boosted bar2 expected >= 16, got " + lvlsShelf[2]);

        // Send C2S 0x6C Packet108EnchantItem (button 0 -> cheapest valid tier)
        Protocol29WireExtra.sendEnchantItem(cli.out(), win2, 0);
        Protocol29Packet outSlot = cli.readUntil(
            p -> p.id == 0x67 && p.intAt(0) == win2 && p.intAt(1) == 0
                && p.items.get(0).itemId == 276 && p.items.get(0).nbtRawLen > 0,
            5000, "Enchanted sword SetSlot 0x67");
        int enchCount = Protocol29WireExtra.verifyEnchantmentTag(outSlot.items.get(0).nbtGzip);
        Protocol29Scenario.require(enchCount >= 1, "expected >= 1 enchantment in NBT");
        Protocol29Packet xpAfter = cli.findOrRead(
            p -> p.id == 0x2B && p.intAt(0) < lvlBefore, 5000, "XP deduction 0x2B");
        Protocol29Scenario.require(xpAfter.intAt(0) < lvlBefore, "XP level did not decrease");
        int[] lvlsReset = readThreeEnchantBars(cli, win2, false);
        Protocol29Scenario.require(lvlsReset[0] == 0 && lvlsReset[1] == 0 && lvlsReset[2] == 0,
            "bars did not reset to 0 after enchant");

        trace.append("open_0x64=type:4 title:Enchanting slots:9 inv_0x68:37\n")
            .append("bars_0_shelves=all_positive:true bar2_le_5:true\n")
            .append("bars_30_shelves=all_positive:true bar2_ge_16:true\n")
            .append("c2s_0x6C=button:0 enchanted_0x67_item:276 nbt_valid_ench:true\n")
            .append("xp_0x2B=deducted:true bars_reset_zero:true\n");
        Protocol29WireWrite.sendCloseWindow(cli.out(), win2);
        cli.disconnect("Quitting");
      }
      String sig = "open=enchant9,inv68=37,shelves30=bar2>=16,c2s0x6C=ok,nbtEnch=valid,xpDeduct=true";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static int[] readThreeEnchantBars(Protocol29Client cli, int win, boolean wantPositive)
      throws Exception {
    int[] bars = new int[] {-1, -1, -1};
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while (System.nanoTime() < deadline) {
      Protocol29Packet p = cli.readUntil(
          pkt -> pkt.id == 0x69 && pkt.intAt(0) == win, 5000, "Enchant UpdateProgressbar 0x69");
      int idx = p.intAt(1);
      int val = p.intAt(2);
      if (idx >= 0 && idx < 3) {
        if ((wantPositive && val > 0) || (!wantPositive && val == 0)) {
          bars[idx] = val;
        }
      }
      if (bars[0] >= 0 && bars[1] >= 0 && bars[2] >= 0) {
        return bars;
      }
    }
    throw new IllegalStateException("incomplete enchant bars: " + Arrays.toString(bars));
  }
}
