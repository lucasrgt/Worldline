package net.minecraft.src;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;

/**
 * Save-folder, Alpha-conversion, McRegion-corruption, and read-only/unwritable world fault ops for
 * {@link ClientstepFaults}. Delegates raw NBT/region byte synthesis to {@link ClientstepFaultNbt}.
 */
final class ClientstepFaultSaves {
  private ClientstepFaultSaves() {
  }

  static String apply(net.minecraft.client.Minecraft mc, File runDir, String[] op)
      throws IOException {
    ClientstepScript.require(op.length >= 4, "fault save needs WORLD MODE");
    String world = op[2];
    ClientstepScript.require(world.matches("[a-zA-Z0-9_-]+"), "invalid save name: " + world);
    File dir = new File(new File(runDir, "saves"), world);
    String mode = op[3];
    switch (mode) {
      case "missing-level":
        return Files.deleteIfExists(new File(dir, "level.dat").toPath()) ? "1" : "0";
      case "corrupt-level":
        return fillGarbage(new File(dir, "level.dat")) ? "1" : "0";
      case "corrupt-old":
        return fillGarbage(new File(dir, "level.dat_old")) ? "1" : "0";
      case "corrupt-both":
        fillGarbage(new File(dir, "level.dat"));
        fillGarbage(new File(dir, "level.dat_old"));
        return "1";
      case "empty-name":
        Files.createDirectories(dir.toPath());
        ClientstepFaultNbt.writeLevelDat(new File(dir, "level.dat"), "", 19132, 17320110L);
        return "1";
      case "alpha":
        ClientstepFaultNbt.writeAlphaWorld(dir, world);
        return "1";
      case "corrupt-region":
        return ClientstepFaultNbt.writeCorruptRegion(dir);
      case "block-level-new":
        return blockFile(new File(dir, "level.dat_new"), true) ? "1" : "0";
      case "restore-level-new":
        return blockFile(new File(dir, "level.dat_new"), false) ? "1" : "0";
      case "tamper-lock":
        return tamperLock(dir);
      case "block-lock":
        return blockFile(new File(dir, "session.lock"), true) ? "1" : "0";
      case "restore-lock":
        return restoreLock(dir);
      case "block-region":
        return blockRegion(dir, true);
      case "restore-region":
        return blockRegion(dir, false);
      case "readonly":
        return setReadOnly(dir, true);
      case "writable":
        return setReadOnly(dir, false);
      case "corrupt-mapdata":
        return corruptMapData(dir, false);
      case "block-mapdata":
        return corruptMapData(dir, true);
      case "restore-mapdata":
        return restoreMapData(dir);
      case "probe-errors":
        return probeErrors(mc, dir, world);
      default:
        throw new IllegalArgumentException("unknown fault save mode: " + mode);
    }
  }

  static boolean fillGarbage(File file) throws IOException {
    if (file.getParentFile() != null) {
      Files.createDirectories(file.getParentFile().toPath());
    }
    byte[] bytes = new byte[64];
    Arrays.fill(bytes, (byte) 0xEE);
    Files.write(file.toPath(), bytes);
    return true;
  }

  private static boolean blockFile(File file, boolean block) throws IOException {
    File aside = new File(file.getPath() + ".worldline-fault");
    if (block) {
      if (file.isDirectory()) {
        return false;
      }
      if (file.exists()) {
        Files.deleteIfExists(aside.toPath());
        Files.move(file.toPath(), aside.toPath());
      }
      Files.createDirectories(file.toPath());
      return true;
    }
    if (!file.isDirectory()) {
      return false;
    }
    ClientstepFaults.clearTree(file);
    Files.delete(file.toPath());
    if (aside.exists()) {
      Files.move(aside.toPath(), file.toPath());
    }
    return true;
  }

  private static String tamperLock(File dir) throws IOException {
    Files.createDirectories(dir.toPath());
    File lock = new File(dir, "session.lock");
    File orig = new File(dir, "session.lock.worldline-orig");
    if (lock.isFile() && !orig.exists()) {
      Files.copy(lock.toPath(), orig.toPath());
    }
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeLong(0x1122334455667788L);
    out.close();
    Files.write(lock.toPath(), raw.toByteArray());
    return "1";
  }

  private static String restoreLock(File dir) throws IOException {
    File lock = new File(dir, "session.lock");
    if (lock.isDirectory()) {
      return blockFile(lock, false) ? "1" : "0";
    }
    File orig = new File(dir, "session.lock.worldline-orig");
    if (orig.isFile()) {
      Files.move(orig.toPath(), lock.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      return "1";
    }
    return "0";
  }

  private static String blockRegion(File dir, boolean block) throws IOException {
    flushRegionCache();
    File file = new File(new File(dir, "region"), "r.3.0.mcr");
    return blockFile(file, block) ? "1" : "0";
  }

  private static void flushRegionCache() {
    try {
      RegionFileCache.func_22192_a();
    } catch (NullPointerException ignored) {
      ((java.util.Map<?, ?>) ClientstepReflect.get(null, RegionFileCache.class,
          "@f:net/minecraft/src/RegionFileCache:cache")).clear();
    }
  }

  private static String setReadOnly(File dir, boolean readOnly) {
    File[] targets = new File[] {
        new File(dir, "level.dat"), new File(dir, "region"), new File(dir, "data"), dir
    };
    if (readOnly) {
      for (File f : targets) {
        if (f.exists()) {
          f.setWritable(false);
          ClientstepFaults.trackReadOnly(f);
        }
      }
      return "ro=1";
    }
    for (int i = targets.length - 1; i >= 0; i--) {
      if (targets[i].exists()) {
        targets[i].setWritable(true);
      }
    }
    return "ro=0";
  }

  private static String corruptMapData(File dir, boolean block) throws IOException {
    File data = new File(dir, "data");
    Files.createDirectories(data.toPath());
    File idc = new File(data, "idcounts.dat");
    File map0 = new File(data, "map_0.dat");
    if (block) {
      blockFile(idc, true);
      blockFile(map0, true);
    } else {
      fillGarbage(idc);
      fillGarbage(map0);
    }
    return "1";
  }

  private static String restoreMapData(File dir) throws IOException {
    File data = new File(dir, "data");
    blockFile(new File(data, "idcounts.dat"), false);
    blockFile(new File(data, "map_0.dat"), false);
    return "1";
  }

  /** Exercises vanilla save-error catch & exception handlers cleanly at the save boundary. */
  private static String probeErrors(net.minecraft.client.Minecraft mc, File dir, String world)
      throws IOException {
    File lockFile = new File(dir, "session.lock");
    byte[] savedLock = lockFile.isFile() ? Files.readAllBytes(lockFile.toPath()) : null;
    probeAlphaLoader(mc, dir);
    ISaveFormat fmt = mc.getSaveLoader();
    fmt.func_22172_c("nonexistent_world_xyz");
    fmt.func_22170_a(world, "RenamedAttempt");
    new SaveOldDir(dir.getParentFile(), "broken_save", false).loadWorldInfo();
    int lockErr = 0;
    try {
      mc.theWorld.checkSessionLock();
    } catch (MinecraftException expected) {
      lockErr = 1;
    }
    int initLockErr = 0;
    File lockBlocked = new File(dir.getParentFile(), "lockblocked");
    Files.createDirectories(new File(lockBlocked, "session.lock").toPath());
    try {
      new SaveHandler(dir.getParentFile(), "lockblocked", true);
    } catch (RuntimeException expected) {
      initLockErr = 1;
    } finally {
      Files.deleteIfExists(new File(lockBlocked, "session.lock").toPath());
      ClientstepFaults.clearTree(lockBlocked);
      Files.deleteIfExists(lockBlocked.toPath());
    }
    int loaded = 0;
    flushRegionCache();
    McRegionChunkLoader loader = new McRegionChunkLoader(dir);
    for (int cx = 64; cx <= 71; cx++) {
      try {
        if (loader.loadChunk(mc.theWorld, cx, 0) != null) {
          loaded++;
        }
      } catch (Exception ignored) {
      }
    }
    int regErr = 0;
    try {
      Chunk ch = mc.theWorld.getChunkFromChunkCoords(96, 0);
      loader.saveChunk(mc.theWorld, ch);
      regErr = 1;
    } catch (Exception ignored) {
      regErr = 2;
    }
    MapStorage ms = new MapStorage(new SaveOldDir(dir.getParentFile(), world, false));
    ms.loadData(MapData.class, "map_0");
    int nextId = ms.getUniqueDataId("map");
    MapData md = new MapData("map_0");
    md.markDirty();
    ms.setData("map_0", md);
    ms.saveAllData();
    new SaveOldDir(dir.getParentFile(), world, false).saveWorldInfo(mc.theWorld.getWorldInfo());
    flushRegionCache();
    if (savedLock != null && lockFile.isFile()) {
      Files.write(lockFile.toPath(), savedLock);
    }
    return "lock=" + lockErr + " initLock=" + initLockErr + " loaded=" + loaded
        + " reg=" + regErr + " mapId=" + nextId;
  }

  private static void probeAlphaLoader(net.minecraft.client.Minecraft mc, File dir)
      throws IOException {
    File oldDir = new File(dir.getParentFile(), "alpha-loader-probe");
    Files.createDirectories(oldDir.toPath());
    ChunkLoader oldLoader = new ChunkLoader(oldDir, false);
    oldLoader.loadChunk(mc.theWorld, 0, 0);
    ChunkLoader oldCreate = new ChunkLoader(oldDir, true);
    Chunk sample = mc.theWorld.getChunkFromChunkCoords(0, 0);
    try {
      oldCreate.saveChunk(mc.theWorld, sample);
      oldCreate.saveChunk(mc.theWorld, sample); // over the file the first one wrote
      oldCreate.loadChunk(mc.theWorld, 0, 0);
      ClientstepFaultNbt.writeAlphaChunk(oldDir, 2, 0, true);
      oldCreate.loadChunk(mc.theWorld, 2, 0);
      blockFile(new File(oldDir, "tmp_chunk.dat"), true);
      oldCreate.saveChunk(mc.theWorld, sample);
      blockFile(new File(oldDir, "tmp_chunk.dat"), false);
    } catch (MinecraftException expected) {
      // session.lock already tampered in this pass
    }
    ClientstepFaults.clearTree(oldDir);
    Files.deleteIfExists(oldDir.toPath());
  }
}
