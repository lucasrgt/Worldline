import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Targeted persistence coverage scenarios shared across Beta 1.7.3 and Minecraft 1.2.5:
 * RegionFileCache >= 256 eviction, full concrete Entity/TileEntity round-trip + cold reload,
 * NBT & persistence edge guards, MapData/MapInfo bounds + dirty-column sync, and 1.2.5 full-block
 * McRegion-to-Anvil conversion.
 */
final class SavesPersistCases {
  private static final String[] B173_SIMPLE_ENTITIES = {
      "Boat", "Chicken", "Cow", "Giant", "Monster", "Skeleton", "Spider", "Zombie", "Ghast",
      "Squid", "Snowball"
  };
  private static final String[] MC125_EXTRA_ENTITIES = {
      "Boat", "CaveSpider", "Chicken", "Cow", "EnderCrystal", "EnderDragon", "EyeOfEnderSignal",
      "Fireball", "Ghast", "Giant", "MushroomCow", "Silverfish", "Skeleton",
      "SmallFireball", "SnowMan", "Snowball", "Spider", "Squid", "ThrownEnderpearl",
      "ThrownExpBottle", "Zombie", "Blaze"
  };

  private SavesPersistCases() {
  }

  static void regionCacheEviction(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, false);
    game.create(runDir, SavesRandom.WORLD_SEED);
    game.preloadChunk(SavesGame.OVERWORLD, 0, 0);
    game.preloadChunk(SavesGame.OVERWORLD, -1, -1);
    game.setBlock(SavesGame.OVERWORLD, 2, 70, 2, 41, 0);
    game.setBlock(SavesGame.OVERWORLD, -2, 70, -2, 57, 0);
    game.drainLighting(SavesGame.OVERWORLD);

    File evictDir = new File(runDir, "_evict_cache");
    String res;
    try {
      res = game.persistExt().runRegionCacheEviction(evictDir, 260);
    } finally {
      SavesEdgeCases.deleteTree(evictDir);
    }
    SavesB173Cases.require(res.contains("opened=260") && res.contains("verified=true"),
        "region cache eviction failed: " + res);
    game.runSaveAll();
    game.drainIo();
    List<String> guard = new ArrayList<String>();
    guard.add("region_cache=" + res);
    SavesB173Cases.writeGuard(runDir, guard);
  }

  static void allEntitiesRoundtrip(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, false);
    game.create(runDir, SavesRandom.WORLD_SEED);
    for (int cx = -1; cx <= 1; cx++) {
      for (int cz = -1; cz <= 1; cz++) {
        game.preloadChunk(SavesGame.OVERWORLD, cx, cz);
      }
    }
    SavesFixtures.buildPlatform(game, SavesGame.OVERWORLD, -12, 24, -12, 24, 80, 1);
    // Solid wall at z=10 for Painting (facing South/North on valid surface).
    for (int x = 0; x <= 6; x++) {
      for (int y = 81; y <= 84; y++) {
        game.setBlock(SavesGame.OVERWORLD, x, y, 10, 1, 0);
      }
    }
    game.drainLighting(SavesGame.OVERWORLD);

    SavesPersistExt ext = game.persistExt();
    // Common specialized entities across both eras.
    if (game.is125()) {
      game.spawnDroppedItemEnchanted(SavesGame.OVERWORLD, -8.5, 81.0, 0.5, 276, 1, 5, 10, 0,
          new int[][] {{16, 4}, {20, 2}});
    } else {
      game.spawnDroppedItem(SavesGame.OVERWORLD, -8.5, 81.0, 0.5, 276, 1, 5, 10, 0);
    }
    game.spawnArrow(SavesGame.OVERWORLD, -7.5, 81.5, 0.5, 0.0, 0.0, 0.0, true, 3);
    game.spawnMinecart(SavesGame.OVERWORLD, -6.5, 81.0, 0.5, 0, 0, 0.0, 0.0, new int[0][]);
    game.spawnMinecart(SavesGame.OVERWORLD, -5.5, 81.0, 0.5, 1, 0, 0.0, 0.0,
        new int[][] {{0, 264, 3, 0}});
    game.spawnMinecart(SavesGame.OVERWORLD, -4.5, 81.0, 0.5, 2, 120, 0.1, 0.0, new int[0][]);
    game.spawnMob(SavesGame.OVERWORLD, "Pig", -3.5, 81.0, 0.5, 90F, 10, true);

    ext.spawnExtraEntity(SavesGame.OVERWORLD, "Painting", 2.0, 82.0, 11.0, 0, "Kebab");
    ext.spawnExtraEntity(SavesGame.OVERWORLD, "PrimedTnt", -2.5, 81.0, 0.5, 55, "");
    ext.spawnExtraEntity(SavesGame.OVERWORLD, "FallingSand", -1.5, 82.0, 0.5, 12, "4");
    ext.spawnExtraEntity(SavesGame.OVERWORLD, "Creeper", 0.5, 81.0, 0.5, 1, "powered");
    ext.spawnExtraEntity(SavesGame.OVERWORLD, "Sheep", 1.5, 81.0, 0.5, 11, "sheared");
    ext.spawnExtraEntity(SavesGame.OVERWORLD, "Slime", 2.5, 81.0, 0.5, 4, "");
    ext.spawnExtraEntity(SavesGame.OVERWORLD, "PigZombie", 3.5, 81.0, 0.5, 400, "");
    ext.spawnExtraEntity(SavesGame.OVERWORLD, "Wolf", 4.5, 81.0, 0.5, 1, "alice");
    ext.spawnExtraEntity(SavesGame.OVERWORLD, "Wolf", 5.5, 81.0, 0.5, 2, "");

    if (game.is125()) {
      ext.spawnExtraEntity(SavesGame.OVERWORLD, "XPOrb", 6.5, 81.0, 0.5, 17, "25");
      ext.spawnExtraEntity(SavesGame.OVERWORLD, "ThrownPotion", 7.5, 81.5, 0.5, 16389, "");
      ext.spawnExtraEntity(SavesGame.OVERWORLD, "LavaSlime", 8.5, 81.0, 0.5, 2, "");
      ext.spawnExtraEntity(SavesGame.OVERWORLD, "Ozelot", 9.5, 81.0, 0.5, 2, "alice");
      ext.spawnExtraEntity(SavesGame.OVERWORLD, "VillagerGolem", 10.5, 81.0, 0.5, 1, "");
      game.spawn125Entity(SavesGame.OVERWORLD, "Enderman", 11.5, 81.0, 0.5, 45F, 40, 2, null);
      game.spawn125Entity(SavesGame.OVERWORLD, "Villager", 12.5, 81.0, 0.5, 90F, 20, 3, null);
      spawnSimpleGrid(ext, MC125_EXTRA_ENTITIES, -8.5, 4.5);
    } else {
      spawnSimpleGrid(ext, B173_SIMPLE_ENTITIES, -8.5, 4.5);
    }

    game.stopServer();
    game.drainIo();
  }

  static void allEntitiesReload(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, false);
    File worldDir = new File(runDir, "world");
    String ext = game.is125() ? ".mca" : ".mcr";
    List<int[]> chunks = SavesRegionScan.presentChunks(new File(worldDir, "region"), ext);
    game.create(runDir, SavesRandom.WORLD_SEED);
    for (int[] c : chunks) {
      game.preloadChunk(SavesGame.OVERWORLD, c[0], c[1]);
      game.markChunkModified(SavesGame.OVERWORLD, c[0], c[1]);
    }
    String summary = game.persistExt().inspectChunkEntities(SavesGame.OVERWORLD, -1, 1, -1, 1);
    int expectedTypes = game.is125() ? 41 : 23;
    SavesB173Cases.require(summary.startsWith("types=" + expectedTypes + " "),
        "expected " + expectedTypes + " entity types after cold reload, got: " + summary);
    game.stopServer();
    game.drainIo();
    List<String> guard = new ArrayList<String>();
    guard.add("entities=" + summary);
    SavesB173Cases.writeGuard(runDir, guard);
  }

  static void nbtEdgeAndGuards(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, false);
    game.create(runDir, SavesRandom.WORLD_SEED);
    game.preloadChunk(SavesGame.OVERWORLD, 0, 0);
    game.setBlock(SavesGame.OVERWORLD, 2, 70, 2, 22, 0);
    game.drainLighting(SavesGame.OVERWORLD);

    File probeDir = new File(runDir, "_nbt_probe");
    String res;
    try {
      res = game.persistExt().probeNbtAndPersistenceEdges(SavesGame.OVERWORLD, probeDir);
    } finally {
      SavesEdgeCases.deleteTree(probeDir);
    }
    SavesB173Cases.require(res.contains("ok=true"), "NBT/persistence edge probe failed: " + res);
    game.runSaveAll();
    game.drainIo();
    List<String> guard = new ArrayList<String>();
    guard.add("nbt_edges=" + res);
    SavesB173Cases.writeGuard(runDir, guard);
  }

  static void mapsBoundsAndSync(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, true);
    game.create(runDir, SavesRandom.WORLD_SEED);
    game.preloadChunk(SavesGame.OVERWORLD, 0, 0);
    game.preloadChunk(SavesGame.NETHER, 0, 0);
    SavesFixtures.buildPlatform(game, SavesGame.OVERWORLD, -4, 8, -4, 8, 80, 1);
    SavesFixtures.buildPlatform(game, SavesGame.NETHER, -4, 8, -4, 8, 64, 87);
    game.drainLighting(SavesGame.OVERWORLD);
    game.drainLighting(SavesGame.NETHER);

    int mapId = game.allocateMapId(SavesGame.OVERWORLD);
    byte[] colors = new byte[16384];
    for (int i = 0; i < colors.length; i++) {
      colors[i] = (byte) ((i * 13 + 7) & 0x3F);
    }
    game.createAndUseMap(SavesGame.OVERWORLD, mapId, 0, 0, (byte) 0, (byte) 0, colors, null);
    game.createAndLoginPlayerEx(SavesGame.OVERWORLD, "mapperA", 2.5, 81.0, 2.5, 0F, 0F,
        20, 0, 300, 0F, false, 0, null, new int[][] {{0, 358, 1, mapId}}, new int[0][]);
    game.createAndLoginPlayerEx(SavesGame.OVERWORLD, "mapperB", 4.5, 81.0, 4.5, 90F, 0F,
        20, 0, 300, 0F, false, 0, null, new int[][] {{0, 358, 1, mapId}}, new int[0][]);

    File probeDir = new File(runDir, "_map_probe");
    String res;
    try {
      res = game.persistExt().probeMapBoundsAndSync(
          SavesGame.OVERWORLD, probeDir, "mapperA", "mapperB");
    } finally {
      SavesEdgeCases.deleteTree(probeDir);
    }
    SavesB173Cases.require(res.contains("dirty_ok=true") && res.contains("exhaust_null=true"),
        "map bounds/sync probe failed: " + res);
    game.runSaveAll();
    game.drainIo();
    List<String> guard = new ArrayList<String>();
    guard.add("map_sync=" + res);
    SavesB173Cases.writeGuard(runDir, guard);
  }

  static void mcRegionUpgradeFullBlocks(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, true);
    SavesUpgradeBlocksSeed.writeSevenRegionMcRegionWorld(
        new File(runDir, "world"), SavesRandom.WORLD_SEED);
    game.convertMcRegionEdge(runDir);
    game.create(runDir, SavesRandom.WORLD_SEED);
    game.preloadChunk(SavesGame.OVERWORLD, 0, 0);
    game.preloadChunk(SavesGame.OVERWORLD, 1, 0);
    game.preloadChunk(SavesGame.NETHER, 0, 0);
    game.preloadChunk(SavesGame.END, 0, 0);
    SavesB173Cases.require(game.blockIdAt(SavesGame.OVERWORLD, 2, 65, 2) == 54,
        "upgraded Chest at (2,65,2) lost");
    SavesB173Cases.require(game.blockIdAt(SavesGame.NETHER, 0, 1, 0) == 87,
        "upgraded Nether Netherrack lost");
    SavesB173Cases.require(game.blockIdAt(SavesGame.END, 0, 1, 0) == 121,
        "upgraded End stone lost");

    File edgeDir = new File(runDir, "_conv_edge");
    String res;
    try {
      res = game.persistExt().probeAnvilUpgradeEdges(edgeDir);
    } finally {
      SavesEdgeCases.deleteTree(edgeDir);
    }
    SavesB173Cases.require(res.contains("raw256_ok=true"),
        "Anvil upgrade edge probe failed: " + res);
    game.runSaveAll();
    game.drainIo();
    List<String> guard = new ArrayList<String>();
    guard.add("upgrade_edges=" + res);
    SavesB173Cases.writeGuard(runDir, guard);
  }

  private static void spawnSimpleGrid(SavesPersistExt ext, String[] names, double startX,
      double startZ) {
    for (int i = 0; i < names.length; i++) {
      double x = startX + (i % 8) * 3.0;
      double z = startZ + (i / 8) * 3.0;
      ext.spawnExtraEntity(SavesGame.OVERWORLD, names[i], x, 82.0, z, 0, "");
    }
  }

  /**
   * A night fight far from the origin: around x = 4096 the spawner's chunk set crosses a multiple of 256
   * chunks, so its table size decides the order. The mobs strafe: Beta skeletons while they shoot, and in
   * 1.2.5, where the skeleton's new AI stands still, slimes at every jump.
   */
  static void nightFightAt4096(SavesGame game, File runDir) throws IOException {
    SavesCases.writeProperties(runDir, false);
    game.create(runDir, SavesRandom.WORLD_SEED);
    for (int cx = 254; cx <= 258; cx++) {
      for (int cz = -2; cz <= 2; cz++) {
        game.preloadChunk(SavesGame.OVERWORLD, cx, cz);
      }
    }
    SavesFixtures.buildPlatform(game, SavesGame.OVERWORLD, 4088, 4112, -12, 12, 80, 1);
    game.drainLighting(SavesGame.OVERWORLD);
    game.setWorldTime(SavesGame.OVERWORLD, 14000L);
    game.createAndLoginPlayer("fighter", 4100.5, 81.0, 0.5, 0F, 0F, 0.0, 0.0, 0.0, 20, 0F, null,
        new int[0][], new int[0][]);
    game.spawnMob(SavesGame.OVERWORLD, "Skeleton", 4106.5, 81.0, 5.5, 90F, 20, false);
    game.spawnMob(SavesGame.OVERWORLD, game.is125() ? "Slime" : "Skeleton", 4094.5, 81.0, -4.5,
        270F, 20, false);
    for (int tick = 0; tick < 160; tick++) {
      game.tickServer();
    }
    game.runSaveAll();
    game.drainIo();
  }
}
