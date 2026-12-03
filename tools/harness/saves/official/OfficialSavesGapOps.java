import java.io.File;
import net.minecraft.server.MinecraftServer;

/** Gap-closing Beta 1.7.3 operations for the untouched official obfuscated server JAR twin. */
final class OfficialSavesGapOps {
  private OfficialSavesGapOps() {
  }

  static void configureNoteBlockEx(dp w, int x, int y, int z, byte note, boolean prevRed) {
    mf music = (mf) w.b(x, y, z); // TileEntityNote
    music.a = note;
    music.b = prevRed; // previousRedstoneState
    music.i(); // onInventoryChanged
  }

  static void placeMovingPiston(dp w, int x, int y, int z, int blockId, int meta, int facing,
      boolean extending, boolean renderHead, float progress) {
    w.b(x, y, z, 36, facing); // setBlockAndMetadataWithNotify
    mu te = new mu(blockId, meta, facing, extending, renderHead); // TileEntityPiston
    SavesSeeds.writeFloat(te, mu.class, "k", progress); // progress
    SavesSeeds.writeFloat(te, mu.class, "l", progress); // lastProgress
    w.a(x, y, z, te); // setBlockTileEntity
    te.i();
  }

  static void createAndLoginPlayerEx(MinecraftServer server, dp targetWorld, int dim,
      String username, double x, double y, double z, float yaw, float pitch, int health, int fire,
      int air, float fallDistance, boolean sleeping, int sleepTimer, int[] bedSpawn,
      int[][] mainSlots, int[][] armorSlots) {
    dl player = new dl(server, targetWorld, username, new pu(targetWorld)); // EntityPlayerMP
    player.a = OfficialSavesNet.create();
    player.s = dim; // dimension
    player.c(x, y, z, yaw, pitch); // setLocationAndAngles
    player.ab = health; // health
    player.by = fire; // fire
    player.bC = air; // air
    player.ba = true; // onGround
    SavesSeeds.writeFloat(player, lq.class, "bn", fallDistance); // fallDistance
    SavesSeeds.writeBoolean(player, em.class, "z", sleeping); // sleeping
    SavesSeeds.writeInt(player, em.class, "a", sleepTimer); // sleepTimer
    if (bedSpawn != null) {
      player.a(new ay(bedSpawn[0], bedSpawn[1], bedSpawn[2])); // setSpawnChunk
    }
    for (int[] s : mainSlots) {
      player.i.a[s[0]] = new fy(s[1], s[2], s[3]);
    }
    for (int[] s : armorSlots) {
      player.i.b[s[0]] = new fy(s[1], s[2], s[3]);
    }
    server.f.c(player); // playerLoggedIn
  }

  static void reloadAndLoginPlayerEx(MinecraftServer server, dp overworld, String username) {
    dl player = new dl(server, overworld, username, new pu(overworld));
    player.a = OfficialSavesNet.create();
    server.f.b(player); // readPlayerDataFromFile
    player.a(server.a(player.s)); // setWorldHandler(getWorldManager(dimension))
    server.f.c(player); // playerLoggedIn
  }

  static void updatePlayerHealthAndFire(MinecraftServer server, String username, int health,
      int fire) {
    dl player = server.f.i(username); // getPlayerEntity
    if (player == null) {
      throw new IllegalStateException("player not logged in: " + username);
    }
    player.ab = health;
    player.by = fire;
  }

  static long probeSaveFormatWorldTime(File runDir, String worldName) {
    ct info = new ex(runDir).b(worldName); // SaveConverterMcRegion.getWorldInfo
    return info == null ? -1L : info.f(); // getWorldTime
  }

  static void convertAlphaToMcRegion(File runDir) {
    gg.a(); // StatList.func_27092_a: MinecraftServer.main offset 0
    MinecraftServer tempServer = new MinecraftServer();
    ex converter = new ex(runDir); // SaveConverterMcRegion
    if (converter.a("nonexistent")) { // isOldSaveType on missing world
      throw new IllegalStateException("nonexistent world reported as old save type");
    }
    if (!converter.a("world")) { // isOldSaveType
      throw new IllegalStateException("Alpha world was not recognized as old save type");
    }
    if (!converter.a("world", new br(tempServer))) { // converMapToMCRegion(ConvertProgressUpdater)
      throw new IllegalStateException("SaveConverterMcRegion.converMapToMCRegion returned false");
    }
    if (converter.a("world")) {
      throw new IllegalStateException("Converted world still reported as old save type");
    }
  }

  static String checkSessionLockGuard(OfficialSavesGame game, dp w, boolean viaSaveAll,
      boolean viaUnload, int dim, int cx, int cz) {
    try {
      if (viaSaveAll && !viaUnload) {
        Throwable logged = SavesSeeds.captureSaveAllError(game);
        if (logged != null) {
          Throwable root = SavesSeeds.unwrap(logged);
          if (root instanceof my) { // MinecraftException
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
        w.k(); // checkSessionLock
      }
      return "OK";
    } catch (Throwable error) {
      Throwable root = SavesSeeds.unwrap(error);
      if (root instanceof my) { // MinecraftException
        return "MinecraftException:" + root.getMessage();
      }
      throw new IllegalStateException("unexpected lock exception: " + root, error);
    }
  }

  static void createAndUseMap(MinecraftServer server, dp w, int mapId, int xCenter, int zCenter,
      byte mapDim, byte scale, byte[] colors, String holderUsername) {
    String name = "map_" + mapId;
    fv data = new fv(name); // MapData
    data.b = xCenter;
    data.c = zCenter;
    data.d = mapDim;
    data.e = scale;
    System.arraycopy(colors, 0, data.f, 0, Math.min(colors.length, data.f.length));
    data.a(); // markDirty
    w.a(name, data); // setItemData / func_28102_a
    if (holderUsername != null) {
      dl player = server.f.i(holderUsername);
      if (player != null) {
        fy stack = new fy(358, 1, mapId);
        ej.bb.a(stack, w, player, 0, true); // ItemMap.func_28018_a
        ej.bb.b(stack, w, player); // ItemMap.func_28022_b
        ej.bb.b(stack, w, player);
      }
    }
  }

  static void markMapDirty(dp w, String mapName) {
    fv data = (fv) w.a(fv.class, mapName); // loadItemData / func_28103_a
    if (data == null) {
      throw new IllegalStateException("missing map: " + mapName);
    }
    data.a(); // markDirty
  }

  static void saveWorldInfoDirect(dp w) {
    w.p().a(w.q()); // getWorldFile().func_22094_a(getWorldInfo())
  }

  static void useMapAndUpdate(MinecraftServer server, dp w, int mapId, String user, int updates,
      int packets, boolean keepHeld) {
    dl player = server.f.i(user);
    fy stack = new fy(358, 1, mapId);
    for (int i = 0; i < updates; i++) {
      ej.bb.a(stack, w, player, 0, true); // ItemMap.func_28018_a
    }
    for (int i = 0; i < packets; i++) {
      ej.bb.b(stack, w, player); // ItemMap.func_28022_b
    }
    if (!keepHeld) {
      player.i.a[0] = null; // inventory.mainInventory[0]
      ej.bb.a(stack, w, player, 0, false);
    }
  }

  static String probeSaveEdgeFailures(MinecraftServer server, dp w, File tmpDir) {
    try {
      SavesEdgeCases.setupSwapFailureFixture(tmpDir);
      ie fail = new ie(tmpDir, "fail", true); // SaveOldDir
      fail.a(w.q(), w.d); // func_22095_a(WorldInfo, playerEntities)
      fail.a(w.q()); // func_22094_a(WorldInfo)
      boolean newCleaned = !new File(new File(tmpDir, "fail"), "level.dat_new").exists();
      if (!w.d.isEmpty()) {
        fail.a((em) w.d.get(0)); // writePlayerData(EntityPlayer)
      }
      fail.e(); // func_22093_e

      boolean lockErr = false;
      try {
        new ie(tmpDir, "lockfail", false);
      } catch (RuntimeException expected) {
        lockErr = true;
      }

      ct copy = new ct(w.q()); // new WorldInfo(WorldInfo)
      copy.b(!copy.l()); // setIsRaining(!getIsRaining())
      copy.a(!copy.j()); // setIsThundering(!getIsThundering())
      int dim = copy.h(); // getDimension()

      File badMapDir = new File(tmpDir, "badmap");
      File mixMapDir = new File(tmpDir, "mixmap");
      SavesEdgeCases.setupMapStorageFixtures(badMapDir, mixMapDir);
      new es(new ie(tmpDir, "badmap", false)); // MapStorage
      om mixSh = new ie(tmpDir, "mixmap", false); // ISaveHandler
      es mixMs = new es(mixSh);
      boolean nullDataErr = false;
      try {
        mixMs.a("bad", null); // func_28177_a
      } catch (RuntimeException expected) {
        nullDataErr = true;
      }

      SavesEdgeCases.setupAlphaReconvertFixture(tmpDir, SavesRandom.WORLD_SEED);
      ex conv = new ex(tmpDir); // SaveConverterMcRegion
      boolean convOk = conv.a("conv", new br(server)); // converMapToMCRegion(ConvertProgressUpdater)

      File unaligned = SavesEdgeCases.setupUnalignedRegionFile(tmpDir);
      new jx(unaligned).b(); // RegionFile.close
      int unalignedHdr = SavesRegionScan.regionHeaderEntry(unaligned, 0, 0);

      File wrongDir = new File(tmpDir, "wrongloc");
      SavesEdgeCases.setupWrongLocMcr(wrongDir);
      hi relocated = new hb(wrongDir).a(w, 0, 0); // McRegionChunkLoader.loadChunk
      kq.a(); // RegionFileCache.func_22122_a
      return "new_cleaned=" + newCleaned + ":lock_err=" + lockErr + ":dim=" + dim
          + ":null_map=" + nullDataErr + ":reconv=" + convOk
          + ":unaligned_len=" + unaligned.length() + ":hdr0=" + unalignedHdr
          + ":wrong_loc_x=" + (relocated != null ? relocated.j : -1);
    } catch (Exception error) {
      throw new IllegalStateException("probeSaveEdgeFailures failed", error);
    }
  }
}
