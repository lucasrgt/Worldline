import java.io.File;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.Chunk;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.ConvertProgressUpdater;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.ISaveHandler;
import net.minecraft.src.Item;
import net.minecraft.src.ItemInWorldManager;
import net.minecraft.src.ItemStack;
import net.minecraft.src.MapData;
import net.minecraft.src.MapStorage;
import net.minecraft.src.McRegionChunkLoader;
import net.minecraft.src.MinecraftException;
import net.minecraft.src.RegionFile;
import net.minecraft.src.RegionFileCache;
import net.minecraft.src.SaveConverterMcRegion;
import net.minecraft.src.SaveOldDir;
import net.minecraft.src.StatList;
import net.minecraft.src.TileEntityNote;
import net.minecraft.src.TileEntityPiston;
import net.minecraft.src.WorldInfo;
import net.minecraft.src.WorldServer;

/** Gap-closing Beta 1.7.3 operations for the RetroMCP-mapped save twin. */
final class MappedSavesGapOps {
  private MappedSavesGapOps() {
  }

  static void configureNoteBlockEx(WorldServer w, int x, int y, int z, byte note,
      boolean prevRed) {
    TileEntityNote music = (TileEntityNote) w.getBlockTileEntity(x, y, z);
    music.note = note;
    music.previousRedstoneState = prevRed;
    music.onInventoryChanged();
  }

  static void placeMovingPiston(WorldServer w, int x, int y, int z, int blockId, int meta,
      int facing, boolean extending, boolean renderHead, float progress) {
    w.setBlockAndMetadataWithNotify(x, y, z, 36, facing);
    TileEntityPiston te = new TileEntityPiston(blockId, meta, facing, extending, renderHead);
    SavesSeeds.writeFloat(te, TileEntityPiston.class, "progress", progress);
    SavesSeeds.writeFloat(te, TileEntityPiston.class, "lastProgress", progress);
    w.setBlockTileEntity(x, y, z, te);
    te.onInventoryChanged();
  }

  static void createAndLoginPlayerEx(MinecraftServer server, WorldServer targetWorld, int dim,
      String username, double x, double y, double z, float yaw, float pitch, int health, int fire,
      int air, float fallDistance, boolean sleeping, int sleepTimer, int[] bedSpawn,
      int[][] mainSlots, int[][] armorSlots) {
    EntityPlayerMP player = new EntityPlayerMP(server, targetWorld, username,
        new ItemInWorldManager(targetWorld));
    player.playerNetServerHandler = MappedSavesNet.create();
    player.dimension = dim;
    player.setLocationAndAngles(x, y, z, yaw, pitch);
    player.health = health;
    player.fire = fire;
    player.air = air;
    player.onGround = true;
    SavesSeeds.writeFloat(player, Entity.class, "fallDistance", fallDistance);
    SavesSeeds.writeBoolean(player, EntityPlayer.class, "sleeping", sleeping);
    SavesSeeds.writeInt(player, EntityPlayer.class, "sleepTimer", sleepTimer);
    if (bedSpawn != null) {
      player.setSpawnChunk(new ChunkCoordinates(bedSpawn[0], bedSpawn[1], bedSpawn[2]));
    }
    for (int[] s : mainSlots) {
      player.inventory.mainInventory[s[0]] = new ItemStack(s[1], s[2], s[3]);
    }
    for (int[] s : armorSlots) {
      player.inventory.armorInventory[s[0]] = new ItemStack(s[1], s[2], s[3]);
    }
    server.configManager.playerLoggedIn(player);
  }

  static void reloadAndLoginPlayerEx(MinecraftServer server, WorldServer overworld,
      String username) {
    EntityPlayerMP player = new EntityPlayerMP(server, overworld, username,
        new ItemInWorldManager(overworld));
    player.playerNetServerHandler = MappedSavesNet.create();
    server.configManager.readPlayerDataFromFile(player);
    player.setWorldHandler(server.getWorldManager(player.dimension));
    server.configManager.playerLoggedIn(player);
  }

  static void updatePlayerHealthAndFire(MinecraftServer server, String username, int health,
      int fire) {
    EntityPlayerMP player = server.configManager.getPlayerEntity(username);
    if (player == null) {
      throw new IllegalStateException("player not logged in: " + username);
    }
    player.health = health;
    player.fire = fire;
  }

  static long probeSaveFormatWorldTime(File runDir, String worldName) {
    WorldInfo info = new SaveConverterMcRegion(runDir).getWorldInfo(worldName);
    return info == null ? -1L : info.getWorldTime();
  }

  static void convertAlphaToMcRegion(File runDir) {
    StatList.func_27092_a(); // MinecraftServer.main offset 0
    MinecraftServer tempServer = new MinecraftServer();
    SaveConverterMcRegion converter = new SaveConverterMcRegion(runDir);
    if (converter.isOldSaveType("nonexistent")) {
      throw new IllegalStateException("nonexistent world reported as old save type");
    }
    if (!converter.isOldSaveType("world")) {
      throw new IllegalStateException("Alpha world was not recognized as old save type");
    }
    if (!converter.converMapToMCRegion("world", new ConvertProgressUpdater(tempServer))) {
      throw new IllegalStateException("SaveConverterMcRegion.converMapToMCRegion returned false");
    }
    if (converter.isOldSaveType("world")) {
      throw new IllegalStateException("Converted world still reported as old save type");
    }
  }

  static String checkSessionLockGuard(MappedSavesGame game, WorldServer w, boolean viaSaveAll,
      boolean viaUnload, int dim, int cx, int cz) {
    try {
      if (viaSaveAll && !viaUnload) {
        Throwable logged = SavesSeeds.captureSaveAllError(game);
        if (logged != null) {
          Throwable root = SavesSeeds.unwrap(logged);
          if (root instanceof MinecraftException) {
            return "DoTickLogged:MinecraftException:" + root.getMessage();
          }
          throw new IllegalStateException("unexpected logged lock error: " + root, logged);
        }
      } else if (viaSaveAll) {
        game.stopServer();
      } else if (viaUnload) {
        game.queueChunkUnload(dim, cx, cz);
        game.tickServer();
      } else {
        w.checkSessionLock();
      }
      return "OK";
    } catch (Throwable error) {
      Throwable root = SavesSeeds.unwrap(error);
      if (root instanceof MinecraftException) {
        return "MinecraftException:" + root.getMessage();
      }
      throw new IllegalStateException("unexpected lock exception: " + root, error);
    }
  }

  static void createAndUseMap(MinecraftServer server, WorldServer w, int mapId, int xCenter,
      int zCenter, byte mapDim, byte scale, byte[] colors, String holderUsername) {
    String name = "map_" + mapId;
    MapData data = new MapData(name);
    data.field_28164_b = xCenter;
    data.field_28163_c = zCenter;
    data.field_28162_d = mapDim;
    data.field_28161_e = scale;
    System.arraycopy(colors, 0, data.field_28160_f, 0,
        Math.min(colors.length, data.field_28160_f.length));
    data.func_28146_a();
    w.func_28102_a(name, data);
    if (holderUsername != null) {
      EntityPlayerMP player = server.configManager.getPlayerEntity(holderUsername);
      if (player != null) {
        ItemStack stack = new ItemStack(358, 1, mapId);
        Item.field_28021_bb.func_28018_a(stack, w, player, 0, true);
        Item.field_28021_bb.func_28022_b(stack, w, player);
        Item.field_28021_bb.func_28022_b(stack, w, player);
      }
    }
  }

  static void markMapDirty(WorldServer w, String mapName) {
    MapData data = (MapData) w.func_28103_a(MapData.class, mapName);
    if (data == null) {
      throw new IllegalStateException("missing map: " + mapName);
    }
    data.func_28146_a();
  }

  static void saveWorldInfoDirect(WorldServer w) {
    w.getWorldFile().func_22094_a(w.getWorldInfo());
  }

  static void useMapAndUpdate(MinecraftServer server, WorldServer w, int mapId, String user,
      int updates, int packets, boolean keepHeld) {
    EntityPlayerMP player = server.configManager.getPlayerEntity(user);
    ItemStack stack = new ItemStack(358, 1, mapId);
    for (int i = 0; i < updates; i++) {
      Item.field_28021_bb.func_28018_a(stack, w, player, 0, true);
    }
    for (int i = 0; i < packets; i++) {
      Item.field_28021_bb.func_28022_b(stack, w, player);
    }
    if (!keepHeld) {
      player.inventory.mainInventory[0] = null;
      Item.field_28021_bb.func_28018_a(stack, w, player, 0, false);
    }
  }

  static String probeSaveEdgeFailures(MinecraftServer server, WorldServer w, File tmpDir) {
    try {
      SavesEdgeCases.setupSwapFailureFixture(tmpDir);
      SaveOldDir fail = new SaveOldDir(tmpDir, "fail", true);
      fail.func_22095_a(w.getWorldInfo(), w.playerEntities);
      fail.func_22094_a(w.getWorldInfo());
      boolean newCleaned = !new File(new File(tmpDir, "fail"), "level.dat_new").exists();
      if (!w.playerEntities.isEmpty()) {
        fail.writePlayerData((EntityPlayer) w.playerEntities.get(0));
      }
      fail.func_22093_e();

      boolean lockErr = false;
      try {
        new SaveOldDir(tmpDir, "lockfail", false);
      } catch (RuntimeException expected) {
        lockErr = true;
      }

      WorldInfo copy = new WorldInfo(w.getWorldInfo());
      copy.setIsRaining(!copy.getIsRaining());
      copy.setIsThundering(!copy.getIsThundering());
      int dim = copy.getDimension();

      File badMapDir = new File(tmpDir, "badmap");
      File mixMapDir = new File(tmpDir, "mixmap");
      SavesEdgeCases.setupMapStorageFixtures(badMapDir, mixMapDir);
      new MapStorage(new SaveOldDir(tmpDir, "badmap", false));
      ISaveHandler mixSh = new SaveOldDir(tmpDir, "mixmap", false);
      MapStorage mixMs = new MapStorage(mixSh);
      boolean nullDataErr = false;
      try {
        mixMs.func_28177_a("bad", null);
      } catch (RuntimeException expected) {
        nullDataErr = true;
      }

      SavesEdgeCases.setupAlphaReconvertFixture(tmpDir, SavesRandom.WORLD_SEED);
      SaveConverterMcRegion conv = new SaveConverterMcRegion(tmpDir);
      boolean convOk = conv.converMapToMCRegion("conv", new ConvertProgressUpdater(server));

      File unaligned = SavesEdgeCases.setupUnalignedRegionFile(tmpDir);
      new RegionFile(unaligned).close();
      int unalignedHdr = SavesRegionScan.regionHeaderEntry(unaligned, 0, 0);

      File wrongDir = new File(tmpDir, "wrongloc");
      SavesEdgeCases.setupWrongLocMcr(wrongDir);
      Chunk relocated = new McRegionChunkLoader(wrongDir).loadChunk(w, 0, 0);
      RegionFileCache.func_22122_a();
      return "new_cleaned=" + newCleaned + ":lock_err=" + lockErr + ":dim=" + dim
          + ":null_map=" + nullDataErr + ":reconv=" + convOk
          + ":unaligned_len=" + unaligned.length() + ":hdr0=" + unalignedHdr
          + ":wrong_loc_x=" + (relocated != null ? relocated.xPosition : -1);
    } catch (Exception error) {
      throw new IllegalStateException("probeSaveEdgeFailures failed", error);
    }
  }
}
