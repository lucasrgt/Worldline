import java.io.File;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.AnvilChunkLoader;
import net.minecraft.src.AnvilSaveConverter;
import net.minecraft.src.AnvilSaveHandler;
import net.minecraft.src.Chunk;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.ChunkProviderServer;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.IChunkLoader;
import net.minecraft.src.IProgressUpdate;
import net.minecraft.src.ISaveHandler;
import net.minecraft.src.Item;
import net.minecraft.src.ItemInWorldManager;
import net.minecraft.src.ItemStack;
import net.minecraft.src.MapData;
import net.minecraft.src.MapStorage;
import net.minecraft.src.MinecraftException;
import net.minecraft.src.RegionFile;
import net.minecraft.src.RegionFileCache;
import net.minecraft.src.SaveFormatOld;
import net.minecraft.src.ThreadedFileIOBase;
import net.minecraft.src.TileEntityNote;
import net.minecraft.src.WorldInfo;
import net.minecraft.src.WorldServer;

/** Gap-closing Minecraft 1.2.5 operations for the RetroMCP-mapped save twin. */
final class MappedSaves125GapOps {
  private MappedSaves125GapOps() {
  }

  static void configureNoteBlockEx(WorldServer w, int x, int y, int z, byte note,
      boolean prevRed) {
    TileEntityNote music = (TileEntityNote) w.getBlockTileEntity(x, y, z);
    music.note = note;
    music.previousRedstoneState = prevRed;
    music.onInventoryChanged();
  }

  static void createAndLoginPlayerEx(MinecraftServer server, WorldServer targetWorld, int dim,
      String username, double x, double y, double z, float yaw, float pitch, int health, int fire,
      int air, float fallDistance, boolean sleeping, int sleepTimer, int[] bedSpawn,
      int[][] mainSlots, int[][] armorSlots) {
    EntityPlayerMP player = new EntityPlayerMP(server, targetWorld, username,
        new ItemInWorldManager(targetWorld));
    player.playerNetServerHandler = MappedSaves125Net.create();
    player.dimension = dim;
    player.setLocationAndAngles(x, y, z, yaw, pitch);
    player.setEntityHealth(health);
    SavesSeeds.writeInt(player, Entity.class, "fire", fire);
    player.setAir(air);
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
    player.playerNetServerHandler = MappedSaves125Net.create();
    server.configManager.readPlayerDataFromFile(player);
    player.setWorld(server.getWorldManager(player.dimension));
    server.configManager.playerLoggedIn(player);
  }

  static void updatePlayerHealthAndFire(MinecraftServer server, String username, int health,
      int fire) {
    EntityPlayerMP player = server.configManager.getPlayerEntity(username);
    if (player == null) {
      throw new IllegalStateException("player not logged in: " + username);
    }
    player.setEntityHealth(health);
    SavesSeeds.writeInt(player, Entity.class, "fire", fire);
  }

  static long probeSaveFormatWorldTime(File runDir, String worldName) {
    WorldInfo info = new AnvilSaveConverter(runDir).getWorldInfo(worldName);
    return info == null ? -1L : info.getWorldTime();
  }

  static String checkSessionLockGuard(MappedSaves125Game game, WorldServer w, boolean viaSaveAll,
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
    data.xCenter = xCenter;
    data.zCenter = zCenter;
    data.dimension = mapDim;
    data.scale = scale;
    System.arraycopy(colors, 0, data.colors, 0, Math.min(colors.length, data.colors.length));
    data.markDirty();
    w.setItemData(name, data);
    if (holderUsername != null) {
      EntityPlayerMP player = server.configManager.getPlayerEntity(holderUsername);
      if (player != null) {
        ItemStack stack = new ItemStack(358, 1, mapId);
        Item.map.onUpdate(stack, w, player, 0, true);
        Item.map.getUpdatePacket(stack, w, player);
        Item.map.getUpdatePacket(stack, w, player);
      }
    }
  }

  static void markMapDirty(WorldServer w, String mapName) {
    MapData data = (MapData) w.loadItemData(MapData.class, mapName);
    if (data == null) {
      throw new IllegalStateException("missing map: " + mapName);
    }
    data.markDirty();
  }

  static void useMapAndUpdate(MinecraftServer server, WorldServer w, int mapId, String user,
      int updates, int packets, boolean keepHeld) {
    EntityPlayerMP player = server.configManager.getPlayerEntity(user);
    ItemStack stack = new ItemStack(358, 1, mapId);
    for (int i = 0; i < updates; i++) {
      Item.map.onUpdate(stack, w, player, 0, true);
    }
    for (int i = 0; i < packets; i++) {
      Item.map.getUpdatePacket(stack, w, player);
    }
    if (!keepHeld) {
      player.inventory.mainInventory[0] = null;
      Item.map.onUpdate(stack, w, player, 0, false);
    }
  }

  static void triggerChunkQueueOverlap(WorldServer w, int startCx, int count, int cz) {
    try {
      IChunkLoader loader = (IChunkLoader) SavesSeeds.readObject(w.chunkProviderServer,
          ChunkProviderServer.class, "chunkLoader");
      for (int i = 0; i < count; i++) {
        Chunk c = w.chunkProviderServer.loadChunk(startCx + i, cz);
        c.setChunkModified();
        loader.saveChunk(w, c);
      }
      int lastCx = startCx + count - 1;
      Chunk target = w.chunkProviderServer.loadChunk(lastCx, cz);
      target.setChunkModified();
      loader.saveChunk(w, target);
      w.chunkProviderServer.dropChunk(lastCx, cz);
      w.chunkProviderServer.unload100OldestChunks();
      w.chunkProviderServer.loadChunk(lastCx, cz);
    } catch (Exception error) {
      throw new IllegalStateException("triggerChunkQueueOverlap failed", error);
    }
  }

  static void drainIo() {
    try {
      ThreadedFileIOBase.threadedIOInstance.waitForFinish();
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted waiting for File IO Thread", error);
    }
  }

  static void convertMcRegionEdge(File runDir) {
    AnvilSaveConverter conv = new AnvilSaveConverter(runDir);
    if (conv.isOldMapFormat("nonexistent") || !conv.isOldMapFormat("world")) {
      throw new IllegalStateException("unexpected isOldMapFormat pre-state");
    }
    IProgressUpdate progress = new IProgressUpdate() {
      @Override public void displaySavingString(String s) { }
      @Override public void displayLoadingString(String s) { }
      @Override public void setLoadingProgress(int p) { }
    };
    if (!conv.convertMapFormat("world", progress) || conv.isOldMapFormat("world")) {
      throw new IllegalStateException("AnvilSaveConverter edge upgrade failed");
    }
  }

  static String probeSaveEdgeFailures(WorldServer w, File tmpDir) {
    try {
      SavesEdgeCases.setupSwapFailureFixture(tmpDir);
      AnvilSaveHandler fail = new AnvilSaveHandler(tmpDir, "fail", true);
      fail.saveWorldInfoAndPlayer(w.getWorldInfo(), w.playerEntities);
      fail.saveWorldInfo(w.getWorldInfo());
      boolean newCleaned = !new File(new File(tmpDir, "fail"), "level.dat_new").exists();
      if (!w.playerEntities.isEmpty()) {
        fail.writePlayerData((EntityPlayer) w.playerEntities.get(0));
      }
      fail.func_22093_e();
      String[] listed = fail.func_52007_g();

      boolean lockErr = false;
      try {
        new AnvilSaveHandler(tmpDir, "lockfail", false);
      } catch (RuntimeException expected) {
        lockErr = true;
      }

      File edgeInfoDir = new File(tmpDir, "edgeinfo");
      SavesMcRegionSeed.mkdirs(edgeInfoDir);
      Saves125EdgeSeed.write125LevelDat(new File(edgeInfoDir, "level.dat"), 7L, 19133, 55L,
          "unknown_gen", -1, false, true);
      WorldInfo loaded = new AnvilSaveHandler(tmpDir, "edgeinfo", false).loadWorldInfo();
      WorldInfo copy = new WorldInfo(loaded);
      copy.setRaining(!copy.isRaining());
      copy.setThundering(!copy.isThundering());
      int dim = copy.getDimension();
      int sy = copy.getSpawnY();

      File badMapDir = new File(tmpDir, "badmap");
      File mixMapDir = new File(tmpDir, "mixmap");
      SavesEdgeCases.setupMapStorageFixtures(badMapDir, mixMapDir);
      new MapStorage(new AnvilSaveHandler(tmpDir, "badmap", false));
      ISaveHandler mixSh = new AnvilSaveHandler(tmpDir, "mixmap", false);
      boolean nullDataErr = false;
      try {
        new MapStorage(mixSh).setData("bad", null);
      } catch (RuntimeException expected) {
        nullDataErr = true;
      }

      File unaligned = SavesEdgeCases.setupUnalignedRegionFile(tmpDir);
      new RegionFile(unaligned).close();
      int unalignedHdr = SavesRegionScan.regionHeaderEntry(unaligned, 0, 0);

      File wrongDir = new File(tmpDir, "wrongloc");
      Saves125EdgeSeed.setupWrongLocMca(wrongDir);
      Chunk relocated = new AnvilChunkLoader(wrongDir).loadChunk(w, 0, 0);
      RegionFileCache.clearRegionFileReferences();

      boolean oldNull = new SaveFormatOld(tmpDir).getWorldInfo("missing") == null;
      Saves125EdgeSeed.setupCorruptMcrUpgrade(new File(tmpDir, "flatconv"), SavesRandom.WORLD_SEED);
      IProgressUpdate noopProg = new IProgressUpdate() {
        @Override public void displaySavingString(String s) { }
        @Override public void displayLoadingString(String s) { }
        @Override public void setLoadingProgress(int p) { }
      };
      boolean badConvOk = new AnvilSaveConverter(tmpDir).convertMapFormat("flatconv", noopProg);
      return "new_cleaned=" + newCleaned + ":lock_err=" + lockErr + ":dim=" + dim + ":sy=" + sy
          + ":listed=" + (listed != null ? listed.length : -1) + ":null_map=" + nullDataErr
          + ":old_null=" + oldNull + ":bad_conv=" + badConvOk
          + ":unaligned_len=" + unaligned.length() + ":hdr0=" + unalignedHdr
          + ":wrong_loc_x=" + (relocated != null ? relocated.xPosition : -1);
    } catch (Exception error) {
      throw new IllegalStateException("1.2.5 probeSaveEdgeFailures failed", error);
    }
  }
}
