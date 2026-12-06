import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Beta 1.7.3 gap-closing cases for TileEntity NBT round-trips at boundary and edge values across
 * all 8 vanilla Beta 1.7.3 TileEntity types (Sign, Chest, Furnace, Trap, Music, RecordPlayer,
 * MobSpawner, and Piston).
 */
final class SavesB173TileCases {
  private SavesB173TileCases() {
  }

  static void tileEntitiesEdgeValues(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, false);
    game.create(runDir, SavesRandom.WORLD_SEED);
    for (int cx = -1; cx <= 1; cx++) {
      for (int cz = -1; cz <= 1; cz++) {
        game.preloadChunk(SavesGame.OVERWORLD, cx, cz);
      }
    }
    SavesFixtures.buildPlatform(game, SavesGame.OVERWORLD, -8, 16, -8, 16, 80, 1);

    // 1. Signs: empty 4 lines, exact boundary 1/14/15/15, wall sign with 4 over-15 lines.
    game.setBlock(SavesGame.OVERWORLD, 0, 81, 0, 63, 0);
    game.configureSign(SavesGame.OVERWORLD, 0, 81, 0, new String[] {"", "", "", ""});
    game.setBlock(SavesGame.OVERWORLD, 2, 81, 0, 63, 4);
    game.configureSign(SavesGame.OVERWORLD, 2, 81, 0,
        new String[] {"A", "12345678901234", "123456789012345", "abcdefghijklmno"});
    game.setBlock(SavesGame.OVERWORLD, 4, 81, -1, 1, 0);
    game.setBlock(SavesGame.OVERWORLD, 4, 81, 0, 68, 3);
    game.configureSign(SavesGame.OVERWORLD, 4, 81, 0, new String[] {
        "1234567890123456", "ABCDEFGHIJKLMNOPQRST",
        "012345678901234567890123456789", "ZZZZZZZZZZZZZZZZ"
    });

    // 2. Chests: single empty, single full (27 slots), double chest (full left + sparse right).
    game.setBlock(SavesGame.OVERWORLD, 0, 81, 4, 54, 0);
    game.setBlock(SavesGame.OVERWORLD, -2, 81, 4, 54, 0);
    fillFullChest(game, -2, 81, 4, 0);
    game.setBlock(SavesGame.OVERWORLD, 2, 81, 4, 54, 0);
    game.setBlock(SavesGame.OVERWORLD, 3, 81, 4, 54, 0);
    fillFullChest(game, 2, 81, 4, 1);
    game.setChestSlot(SavesGame.OVERWORLD, 3, 81, 4, 0, 310, 1, 360);
    game.setChestSlot(SavesGame.OVERWORLD, 3, 81, 4, 13, 276, 1, 1561);
    game.setChestSlot(SavesGame.OVERWORLD, 3, 81, 4, 26, 4, 64, 0);

    // 3. Furnaces: max-burn active (3 slots, cook=198 -> 199 on save tick), min-burn (2 -> 1), idle.
    game.setBlock(SavesGame.OVERWORLD, 6, 81, 4, 62, 2);
    game.setFurnaceSlot(SavesGame.OVERWORLD, 6, 81, 4, 0, 14, 64, 0);
    game.setFurnaceSlot(SavesGame.OVERWORLD, 6, 81, 4, 1, 263, 64, 0);
    game.setFurnaceSlot(SavesGame.OVERWORLD, 6, 81, 4, 2, 266, 63, 0);
    game.configureFurnace(SavesGame.OVERWORLD, 6, 81, 4, 20000, 20000, 198);
    game.setBlock(SavesGame.OVERWORLD, 8, 81, 4, 62, 2);
    game.setFurnaceSlot(SavesGame.OVERWORLD, 8, 81, 4, 0, 15, 1, 0);
    game.setFurnaceSlot(SavesGame.OVERWORLD, 8, 81, 4, 1, 280, 1, 0);
    game.configureFurnace(SavesGame.OVERWORLD, 8, 81, 4, 2, 100, 0);
    game.setBlock(SavesGame.OVERWORLD, 10, 81, 4, 61, 3);

    // 4. Dispensers: full 9-slot & empty 9-slot.
    game.setBlock(SavesGame.OVERWORLD, 0, 81, 8, 23, 3);
    int[][] dispItems = {
        {0, 262, 64, 0}, {1, 332, 16, 0}, {2, 344, 16, 0}, {3, 4, 64, 0}, {4, 261, 1, 0},
        {5, 259, 1, 63}, {6, 263, 1, 0}, {7, 35, 32, 14}, {8, 331, 64, 0}
    };
    for (int[] s : dispItems) {
      game.setDispenserSlot(SavesGame.OVERWORLD, 0, 81, 8, s[0], s[1], s[2], s[3]);
    }
    game.setBlock(SavesGame.OVERWORLD, 2, 81, 8, 23, 3);

    // 5. Note blocks: note=0 (prevRed=true), note=24, note=30 (clamps to 24), note=-5 (clamps to 0).
    game.setBlock(SavesGame.OVERWORLD, 4, 81, 8, 25, 0);
    game.configureNoteBlockEx(SavesGame.OVERWORLD, 4, 81, 8, (byte) 0, true);
    game.setBlock(SavesGame.OVERWORLD, 6, 81, 8, 25, 0);
    game.configureNoteBlockEx(SavesGame.OVERWORLD, 6, 81, 8, (byte) 24, false);
    game.setBlock(SavesGame.OVERWORLD, 8, 81, 8, 25, 0);
    game.configureNoteBlockEx(SavesGame.OVERWORLD, 8, 81, 8, (byte) 30, true);
    game.setBlock(SavesGame.OVERWORLD, 10, 81, 8, 25, 0);
    game.configureNoteBlockEx(SavesGame.OVERWORLD, 10, 81, 8, (byte) -5, false);

    // 6. Jukeboxes: Record=2256, Record=2257, Record=0 (omitted in NBT).
    game.setBlock(SavesGame.OVERWORLD, 0, 81, 12, 84, 1);
    game.configureJukebox(SavesGame.OVERWORLD, 0, 81, 12, 2256);
    game.setBlock(SavesGame.OVERWORLD, 2, 81, 12, 84, 1);
    game.configureJukebox(SavesGame.OVERWORLD, 2, 81, 12, 2257);
    game.setBlock(SavesGame.OVERWORLD, 4, 81, 12, 84, 0);
    game.configureJukebox(SavesGame.OVERWORLD, 4, 81, 12, 0);

    // 7. Mob spawners: Skeleton:0, Creeper:799, Spider:-1, Zombie:32767.
    game.setBlock(SavesGame.OVERWORLD, 6, 81, 12, 52, 0);
    game.configureSpawner(SavesGame.OVERWORLD, 6, 81, 12, "Skeleton", 0);
    game.setBlock(SavesGame.OVERWORLD, 8, 81, 12, 52, 0);
    game.configureSpawner(SavesGame.OVERWORLD, 8, 81, 12, "Creeper", 799);
    game.setBlock(SavesGame.OVERWORLD, 10, 81, 12, 52, 0);
    game.configureSpawner(SavesGame.OVERWORLD, 10, 81, 12, "Spider", -1);
    game.setBlock(SavesGame.OVERWORLD, 12, 81, 12, 52, 0);
    game.configureSpawner(SavesGame.OVERWORLD, 12, 81, 12, "Zombie", 32767);

    // 8. Moving piston TileEntity (block 36) -> all vanilla TileEntity types.
    if (game.is125()) {
      game.placeMovingPiston(SavesGame.OVERWORLD, 14, 81, 12, 1, 0, 3, true, false, 0.5F);
    } else {
      game.placeMovingPistonB173(SavesGame.OVERWORLD, 14, 81, 12, 1, 0, 3, true, false, 0.5F);
    }
    if (game.is125()) {
      game.setChestSlotEnchanted(SavesGame.OVERWORLD, 2, 81, 4, 10, 276, 1, 50,
          new int[][] {{16, 5}, {21, 3}});
      game.setBlock(SavesGame.OVERWORLD, 0, 81, 14, 116, 0);
      game.setBlock(SavesGame.OVERWORLD, 2, 81, 14, 117, 7);
      game.setBrewingSlot(SavesGame.OVERWORLD, 2, 81, 14, 0, 373, 1, 16);
      game.setBrewingSlot(SavesGame.OVERWORLD, 2, 81, 14, 1, 373, 1, 8194);
      game.setBrewingSlot(SavesGame.OVERWORLD, 2, 81, 14, 2, 373, 1, 16396);
      game.setBrewingSlot(SavesGame.OVERWORLD, 2, 81, 14, 3, 377, 1, 0);
      game.configureBrewingStand(SavesGame.OVERWORLD, 2, 81, 14, 0);
      game.setBlock(SavesGame.OVERWORLD, 4, 81, 14, 117, 0);
      game.setBlock(SavesGame.OVERWORLD, 6, 81, 14, 119, 0);
      game.setBlock(SavesGame.OVERWORLD, 8, 81, 14, 93, 2);
      game.scheduleBlockTick(SavesGame.OVERWORLD, 8, 81, 14, 93, 8);
      game.setBlock(SavesGame.OVERWORLD, 10, 82, 14, 12, 0);
      game.scheduleBlockTick(SavesGame.OVERWORLD, 10, 82, 14, 12, 6);
    }

    game.drainLighting(SavesGame.OVERWORLD);
    game.stopServer();
    game.drainIo();
  }

  static void tileEntitiesEdgeReload(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, false);
    File worldDir = new File(runDir, "world");
    String ext = game.is125() ? ".mca" : ".mcr";
    List<int[]> chunks = SavesRegionScan.presentChunks(new File(worldDir, "region"), ext);
    game.create(runDir, SavesRandom.WORLD_SEED);
    for (int[] c : chunks) {
      game.preloadChunk(SavesGame.OVERWORLD, c[0], c[1]);
      game.markChunkModified(SavesGame.OVERWORLD, c[0], c[1]);
    }
    List<String> checks = new ArrayList<String>();
    checks.add("sign_empty=" + game.inspectTileEntity(0, 0, 81, 0));
    checks.add("sign_exact=" + game.inspectTileEntity(0, 2, 81, 0));
    checks.add("sign_trunc=" + game.inspectTileEntity(0, 4, 81, 0));
    checks.add("chest_empty=" + game.inspectTileEntity(0, 0, 81, 4));
    checks.add("chest_full_cnt=" + countSlots(game.inspectTileEntity(0, -2, 81, 4)));
    checks.add("dchest_left_cnt=" + countSlots(game.inspectTileEntity(0, 2, 81, 4)));
    checks.add("dchest_right=" + game.inspectTileEntity(0, 3, 81, 4));
    checks.add("furnace_max=" + game.inspectTileEntity(0, 6, 81, 4));
    checks.add("furnace_min=" + game.inspectTileEntity(0, 8, 81, 4));
    checks.add("furnace_idle=" + game.inspectTileEntity(0, 10, 81, 4));
    checks.add("disp_full_cnt=" + countSlots(game.inspectTileEntity(0, 0, 81, 8)));
    checks.add("disp_empty=" + game.inspectTileEntity(0, 2, 81, 8));
    checks.add("note_0=" + game.inspectTileEntity(0, 4, 81, 8));
    checks.add("note_24=" + game.inspectTileEntity(0, 6, 81, 8));
    checks.add("note_clamp_hi=" + game.inspectTileEntity(0, 8, 81, 8));
    checks.add("note_clamp_lo=" + game.inspectTileEntity(0, 10, 81, 8));
    checks.add("juke_2256=" + game.inspectTileEntity(0, 0, 81, 12));
    checks.add("juke_2257=" + game.inspectTileEntity(0, 2, 81, 12));
    checks.add("juke_0=" + game.inspectTileEntity(0, 4, 81, 12));
    checks.add("spawner_0=" + game.inspectTileEntity(0, 6, 81, 12));
    checks.add("spawner_799=" + game.inspectTileEntity(0, 8, 81, 12));
    checks.add("spawner_neg1=" + game.inspectTileEntity(0, 10, 81, 12));
    checks.add("spawner_max=" + game.inspectTileEntity(0, 12, 81, 12));
    checks.add("piston=" + game.inspectTileEntity(0, 14, 81, 12));

    SavesB173Cases.require(checks.get(0).endsWith("Sign[|||]"), checks.get(0));
    SavesB173Cases.require(checks.get(2)
        .endsWith("Sign[123456789012345|ABCDEFGHIJKLMNO|012345678901234|ZZZZZZZZZZZZZZZ]"),
        checks.get(2));
    SavesB173Cases.require(checks.get(4).endsWith("=27"), checks.get(4));
    SavesB173Cases.require(checks.get(5).endsWith("=27"), checks.get(5));
    SavesB173Cases.require(checks.get(7).contains("burn=19999 cur=1600 cook=199"), checks.get(7));
    SavesB173Cases.require(checks.get(8).contains("burn=1 cur=100 cook=1"), checks.get(8));
    SavesB173Cases.require(checks.get(10).endsWith("=9"), checks.get(10));
    SavesB173Cases.require(checks.get(12).endsWith("Note[0:false]"), checks.get(12));
    SavesB173Cases.require(checks.get(13).endsWith("Note[24:false]"), checks.get(13));
    SavesB173Cases.require(checks.get(14).endsWith("Note[24:false]"), checks.get(14));
    SavesB173Cases.require(checks.get(15).endsWith("Note[0:false]"), checks.get(15));
    SavesB173Cases.require(checks.get(16).endsWith("RecordPlayer[2256]"), checks.get(16));
    SavesB173Cases.require(checks.get(17).endsWith("RecordPlayer[2257]"), checks.get(17));
    SavesB173Cases.require(checks.get(18).endsWith("RecordPlayer[0]"), checks.get(18));
    SavesB173Cases.require(checks.get(19).endsWith("MobSpawner[Skeleton:0]"), checks.get(19));
    SavesB173Cases.require(checks.get(20).endsWith("MobSpawner[Creeper:799]"), checks.get(20));
    SavesB173Cases.require(checks.get(21).endsWith("MobSpawner[Spider:-1]"), checks.get(21));
    SavesB173Cases.require(checks.get(22).endsWith("MobSpawner[Zombie:32767]"), checks.get(22));
    SavesB173Cases.require(checks.get(23).endsWith("Piston[1:0:3:true:0.5]"), checks.get(23));
    if (game.is125()) {
      String enchChest = game.inspectTileEntity(0, 2, 81, 4);
      String enc = game.inspectTileEntity(0, 0, 81, 14);
      String brewAct = game.inspectTileEntity(0, 2, 81, 14);
      String brewIdle = game.inspectTileEntity(0, 4, 81, 14);
      String portal = game.inspectTileEntity(0, 6, 81, 14);
      SavesB173Cases.require(enchChest.contains("{16:5;21:3}"), enchChest);
      SavesB173Cases.require(enc.startsWith("EnchantTable["), enc);
      SavesB173Cases.require(brewAct.startsWith("Cauldron[brew=400 ")
          && brewAct.contains("3:377x1@0"), brewAct);
      SavesB173Cases.require(brewIdle.equals("Cauldron[brew=0 slots=]"), brewIdle);
      SavesB173Cases.require(portal.startsWith("Airportal["), portal);
      checks.add("ench_chest=true");
      checks.add("enchant_table=" + enc);
      checks.add("brewing_active=" + brewAct);
      checks.add("brewing_idle=" + brewIdle);
      checks.add("end_portal=" + portal);
    }

    SavesB173Cases.writeGuard(runDir, checks);
    game.stopServer();
    game.drainIo();
  }

  private static void fillFullChest(SavesGame game, int x, int y, int z, int variant) {
    for (int slot = 0; slot < 16; slot++) {
      int itemId = variant == 0 ? 35 : 351;
      game.setChestSlot(SavesGame.OVERWORLD, x, y, z, slot, itemId, 64, slot);
    }
    int[][] tools = {
        {16, 270, 1, 59}, {17, 274, 1, 131}, {18, 257, 1, 250}, {19, 285, 1, 32},
        {20, 278, 1, 1561}, {21, 276, 1, 777}, {22, 259, 1, 64}, {23, 359, 1, 238},
        {24, 4, 64, 0}, {25, 264, 64, 0}, {26, 49, 64, 0}
    };
    for (int[] t : tools) {
      game.setChestSlot(SavesGame.OVERWORLD, x, y, z, t[0], t[1], t[2], t[3]);
    }
  }

  private static int countSlots(String summary) {
    int open = summary.indexOf('[');
    int close = summary.lastIndexOf(']');
    if (open < 0 || close <= open + 1) {
      return 0;
    }
    return summary.substring(open + 1, close).split(",").length;
  }
}
