import java.io.File;
import net.minecraft.server.MinecraftServer;

/** Gap-closing Minecraft 1.2.5 operations for the official obfuscated server JAR twin. */
final class OfficialSaves125GapOps {
  private OfficialSaves125GapOps() {
  }

  static void configureNoteBlockEx(gp w, int x, int y, int z, byte note, boolean prevRed) {
    uu music = (uu) w.b(x, y, z); // TileEntityNote
    music.a = note;
    music.b = prevRed; // previousRedstoneState
    music.G_(); // onInventoryChanged
  }

  static void createAndLoginPlayerEx(MinecraftServer server, gp targetWorld, int dim,
      String username, double x, double y, double z, float yaw, float pitch, int health, int fire,
      int air, float fallDistance, boolean sleeping, int sleepTimer, int[] bedSpawn,
      int[][] mainSlots, int[][] armorSlots) {
    gi player = new gi(server, targetWorld, username, new wd(targetWorld)); // EntityPlayerMP
    player.a = OfficialSaves125Net.create();
    player.w = dim; // dimension
    player.c(x, y, z, yaw, pitch);
    player.h(health); // setEntityHealth
    SavesSeeds.writeInt(player, tv.class, "c", fire); // Entity.fire
    ((tv) player).k(air); // Entity.setAir
    player.bx = true; // onGround
    SavesSeeds.writeFloat(player, tv.class, "bK", fallDistance);
    SavesSeeds.writeBoolean(player, ih.class, "E", sleeping); // sleeping
    SavesSeeds.writeInt(player, ih.class, "a", sleepTimer); // sleepTimer
    if (bedSpawn != null) {
      player.a(new cf(bedSpawn[0], bedSpawn[1], bedSpawn[2]));
    }
    for (int[] s : mainSlots) {
      player.k.a[s[0]] = new kp(s[1], s[2], s[3]);
    }
    for (int[] s : armorSlots) {
      player.k.b[s[0]] = new kp(s[1], s[2], s[3]);
    }
    server.h.c(player); // playerLoggedIn
  }

  static void reloadAndLoginPlayerEx(MinecraftServer server, gp overworld, String username) {
    gi player = new gi(server, overworld, username, new wd(overworld));
    player.a = OfficialSaves125Net.create();
    server.h.b(player); // readPlayerDataFromFile
    player.a(server.a(player.w)); // setWorld(getWorldManager(dimension))
    server.h.c(player); // playerLoggedIn
  }

  static void updatePlayerHealthAndFire(MinecraftServer server, String username, int health,
      int fire) {
    gi player = server.h.i(username);
    if (player == null) {
      throw new IllegalStateException("player not logged in: " + username);
    }
    player.h(health);
    SavesSeeds.writeInt(player, tv.class, "c", fire);
  }

  static long probeSaveFormatWorldTime(File runDir, String worldName) {
    fj info = new iz(runDir).b(worldName); // AnvilSaveConverter.getWorldInfo
    return info == null ? -1L : info.f(); // getWorldTime
  }

  static String checkSessionLockGuard(OfficialSaves125Game game, gp w, boolean viaSaveAll,
      boolean viaUnload, int dim, int cx, int cz) {
    try {
      if (viaSaveAll && !viaUnload) {
        Throwable logged = SavesSeeds.captureSaveAllError(game);
        if (logged != null) {
          Throwable root = SavesSeeds.unwrap(logged);
          if (root instanceof vx) { // MinecraftException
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
        w.m(); // checkSessionLock
      }
      return "OK";
    } catch (Throwable error) {
      Throwable root = SavesSeeds.unwrap(error);
      if (root instanceof vx) {
        return "MinecraftException:" + root.getMessage();
      }
      throw new IllegalStateException("unexpected lock exception: " + root, error);
    }
  }

  static void createAndUseMap(MinecraftServer server, gp w, int mapId, int xCenter, int zCenter,
      byte mapDim, byte scale, byte[] colors, String holderUsername) {
    String name = "map_" + mapId;
    km data = new km(name); // MapData
    data.b = xCenter;
    data.c = zCenter;
    data.d = mapDim;
    data.e = scale;
    System.arraycopy(colors, 0, data.f, 0, Math.min(colors.length, data.f.length));
    data.a(); // markDirty
    w.a(name, data); // setItemData
    if (holderUsername != null) {
      gi player = server.h.i(holderUsername);
      if (player != null) {
        kp stack = new kp(358, 1, mapId);
        id.bc.a(stack, w, player, 0, true); // Item.map.onUpdate
        id.bc.c(stack, w, player); // Item.map.getUpdatePacket
        id.bc.c(stack, w, player);
      }
    }
  }

  static void markMapDirty(gp w, String mapName) {
    km data = (km) w.a(km.class, mapName);
    if (data == null) {
      throw new IllegalStateException("missing map: " + mapName);
    }
    data.a();
  }

  static void useMapAndUpdate(MinecraftServer server, gp w, int mapId, String user, int updates,
      int packets, boolean keepHeld) {
    gi player = server.h.i(user);
    kp stack = new kp(358, 1, mapId);
    for (int i = 0; i < updates; i++) {
      id.bc.a(stack, w, player, 0, true);
    }
    for (int i = 0; i < packets; i++) {
      id.bc.c(stack, w, player);
    }
    if (!keepHeld) {
      player.k.a[0] = null;
      id.bc.a(stack, w, player, 0, false);
    }
  }

  static void triggerChunkQueueOverlap(gp w, int startCx, int count, int cz) {
    bq loader = (bq) SavesSeeds.readObject(w.G, mp.class, "e"); // ChunkProviderServer.chunkLoader
    for (int i = 0; i < count; i++) {
      my c = w.G.c(startCx + i, cz); // loadChunk
      c.e(); // setChunkModified
      loader.a(w, c); // IChunkLoader.saveChunk
    }
    int lastCx = startCx + count - 1;
    my target = w.G.c(lastCx, cz);
    target.e();
    loader.a(w, target);
    w.G.d(lastCx, cz); // dropChunk
    w.G.a(); // unload100OldestChunks
    w.G.c(lastCx, cz);
  }

  static void convertMcRegionEdge(File runDir) {
    iz conv = new iz(runDir); // AnvilSaveConverter
    if (conv.a("nonexistent") || !conv.a("world")) { // isOldMapFormat
      throw new IllegalStateException("unexpected isOldMapFormat pre-state");
    }
    aam progress = new aam() {
      @Override public void a(String s) { }
      @Override public void b(String s) { }
      @Override public void a(int p) { }
    };
    if (!conv.a("world", progress) || conv.a("world")) { // convertMapFormat
      throw new IllegalStateException("AnvilSaveConverter edge upgrade failed");
    }
  }

  static String probeSaveEdgeFailures(gp w, File tmpDir) {
    try {
      SavesEdgeCases.setupSwapFailureFixture(tmpDir);
      ux fail = new ux(tmpDir, "fail", true); // AnvilSaveHandler
      fail.a(w.s(), w.d); // saveWorldInfoAndPlayer
      fail.a(w.s()); // saveWorldInfo
      boolean newCleaned = !new File(new File(tmpDir, "fail"), "level.dat_new").exists();
      if (!w.d.isEmpty()) {
        fail.a((ih) w.d.get(0)); // writePlayerData
      }
      fail.e(); // func_22093_e
      String[] listed = fail.g(); // func_52007_g

      boolean lockErr = false;
      try {
        new ux(tmpDir, "lockfail", false);
      } catch (RuntimeException expected) {
        lockErr = true;
      }

      File edgeInfoDir = new File(tmpDir, "edgeinfo");
      SavesMcRegionSeed.mkdirs(edgeInfoDir);
      Saves125EdgeSeed.write125LevelDat(new File(edgeInfoDir, "level.dat"), 7L, 19133, 55L,
          "unknown_gen", -1, false, true);
      fj loaded = new ux(tmpDir, "edgeinfo", false).c(); // loadWorldInfo
      fj copy = new fj(loaded); // new WorldInfo(WorldInfo)
      copy.b(!copy.k()); // setRaining(!isRaining())
      copy.a(!copy.i()); // setThundering(!isThundering())
      int dim = copy.g(); // getDimension
      int sy = copy.d(); // getSpawnY

      File badMapDir = new File(tmpDir, "badmap");
      File mixMapDir = new File(tmpDir, "mixmap");
      SavesEdgeCases.setupMapStorageFixtures(badMapDir, mixMapDir);
      new io(new ux(tmpDir, "badmap", false)); // MapStorage
      zb mixSh = new ux(tmpDir, "mixmap", false); // ISaveHandler
      boolean nullDataErr = false;
      try {
        new io(mixSh).a("bad", null); // setData
      } catch (RuntimeException expected) {
        nullDataErr = true;
      }

      File unaligned = SavesEdgeCases.setupUnalignedRegionFile(tmpDir);
      new rm(unaligned).a(); // RegionFile.close
      int unalignedHdr = SavesRegionScan.regionHeaderEntry(unaligned, 0, 0);

      File wrongDir = new File(tmpDir, "wrongloc");
      Saves125EdgeSeed.setupWrongLocMca(wrongDir);
      my relocated = new vr(wrongDir).a(w, 0, 0); // AnvilChunkLoader.loadChunk
      sn.a(); // RegionFileCache.clearRegionFileReferences

      boolean oldNull = new uy(tmpDir).b("missing") == null; // SaveFormatOld.getWorldInfo
      Saves125EdgeSeed.setupCorruptMcrUpgrade(new File(tmpDir, "flatconv"), SavesRandom.WORLD_SEED);
      aam noopProg = new aam() {
        @Override public void a(String s) { }
        @Override public void b(String s) { }
        @Override public void a(int p) { }
      };
      boolean badConvOk = new iz(tmpDir).a("flatconv", noopProg);
      return "new_cleaned=" + newCleaned + ":lock_err=" + lockErr + ":dim=" + dim + ":sy=" + sy
          + ":listed=" + (listed != null ? listed.length : -1) + ":null_map=" + nullDataErr
          + ":old_null=" + oldNull + ":bad_conv=" + badConvOk
          + ":unaligned_len=" + unaligned.length() + ":hdr0=" + unalignedHdr
          + ":wrong_loc_x=" + (relocated != null ? relocated.g : -1);
    } catch (Exception error) {
      throw new IllegalStateException("1.2.5 probeSaveEdgeFailures failed", error);
    }
  }
}
