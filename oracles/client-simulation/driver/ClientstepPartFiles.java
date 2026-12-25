package net.minecraft.src;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.ref.Reference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * {@code @ TICK fault part NAME} for the game's own file code: each part builds one odd state of the
 * disk in {@code parts/NAME}, calls the vanilla class that meets it, and prints what came back. The
 * states are those a player's folder can hold after a crash, a copy by hand or a newer version.
 */
final class ClientstepPartFiles {
  private ClientstepPartFiles() {
  }

  static String apply(net.minecraft.client.Minecraft mc, File runDir, String name) throws IOException {
    File dir = new File(new File(runDir, "parts"), name);
    ClientstepFaults.clearTree(dir);
    Files.createDirectories(dir.toPath());
    switch (name) {
      case "stats-names":
        return statsNames(dir);
      case "stats-busy":
        return statsBusy(dir);
      case "level-refused":
        return levelRefused(dir);
      case "pack-folder":
        return packFolder(mc, dir);
      case "regions-freed":
        return regionsFreed(dir);
      case "alpha-loader":
        return alphaLoader(mc, dir);
      case "alpha-again":
        return alphaAgain(dir);
      case "worlds-odd":
        return worldsOdd(dir);
      case "map-numbers":
        return mapNumbers(dir);
      default:
        return null;
    }
  }

  /** Statistics of a player whose name has capitals: every old name moves unless its place is taken. */
  private static String statsNames(File dir) throws IOException {
    File stats = new File(dir, "stats");
    Files.createDirectories(stats.toPath());
    byte[] three = counted("Mixed", 3);
    Files.write(new File(stats, "stats_Mixed_unsent.dat").toPath(), three); // moves
    Files.write(new File(stats, "stats_Mixed.dat").toPath(), three); // its place is taken
    Files.write(new File(stats, "stats_mixed.dat").toPath(), counted("Mixed", 4));
    Files.createDirectories(new File(stats, "stats_Mixed.old").toPath()); // a folder stays
    Files.write(new File(dir, "stats_notes.txt").toPath(), three); // not a statistics file
    Files.write(new File(dir, "readme.dat").toPath(), three);
    Files.write(new File(dir, "stats_other.dat").toPath(), three); // moves into the folder
    Files.write(new File(dir, "stats_mixed.dat").toPath(), three); // the folder has one
    StatFileWriter writer = new StatFileWriter(new Session("Mixed", "-"), dir);
    settle();
    writer.func_27178_d();
    return "stat=" + writer.writeStat(StatList.startGameStat) + " top=" + names(dir) + " stats=" + names(stats);
  }

  /** A save while the exchange with the service still holds the files, and the two waiting states. */
  private static String statsBusy(File dir) throws IOException {
    StatFileWriter writer = new StatFileWriter(new Session("worldline", "-"), dir);
    settle();
    StatsSyncher syncher = (StatsSyncher) ClientstepReflect.get(writer, StatFileWriter.class,
        "@f:net/minecraft/src/StatFileWriter:statsSyncher");
    Class<?> type = StatsSyncher.class;
    ClientstepReflect.set(syncher, type, "@f:net/minecraft/src/StatsSyncher:field_27427_l", Integer.valueOf(0));
    StringBuilder ready = new StringBuilder();
    ready.append(syncher.func_27420_b() ? 1 : 0);
    StatsSyncher.func_27416_a(syncher, true);
    ready.append(syncher.func_27420_b() ? 1 : 0);
    Map<StatBase, Integer> one = Collections.singletonMap(StatList.startGameStat, Integer.valueOf(1));
    syncher.syncStatsFileWithMap(one); // gives up waiting after 30 looks and writes anyway
    ClientstepReflect.set(syncher, type, "@f:net/minecraft/src/StatsSyncher:field_27436_c", one);
    ready.append(syncher.func_27420_b() ? 1 : 0);
    syncher.syncStatsFileWithMap(one);
    return "ready=" + ready + " stats=" + names(new File(dir, "stats"));
  }

  /** The disk keeps level.dat and level.dat_old where they are: both are folders with something in them. */
  private static String levelRefused(File dir) throws IOException {
    StringBuilder out = new StringBuilder();
    WorldInfo info = new WorldInfo(5L, "Refused");
    for (int kept = 0; kept < 4; kept++) {
      File world = new File(dir, "w" + kept);
      SaveHandler handler = new SaveHandler(dir, "w" + kept, false);
      handler.saveWorldInfo(info);
      keep(new File(world, "level.dat_old"));
      if (kept > 1) {
        keep(new File(world, "level.dat"));
      }
      if (kept % 2 == 0) {
        handler.saveWorldInfo(info);
      } else {
        handler.saveWorldInfoAndPlayer(info, new ArrayList<Object>());
      }
      out.append(kept == 0 ? "" : " ").append(names(world));
    }
    return out.toString();
  }

  private static void keep(File file) throws IOException {
    Files.deleteIfExists(file.toPath());
    Files.createDirectories(new File(file, "inside").toPath());
  }

  /** The texture pack folder disappears, or a file has its name, between two looks at the list. */
  private static String packFolder(net.minecraft.client.Minecraft mc, File dir) throws IOException {
    TexturePackList list = new TexturePackList(mc, dir);
    File packs = new File(dir, "texturepacks");
    Files.delete(packs.toPath());
    list.updateAvaliableTexturePacks();
    String out = "gone=" + list.availableTexturePacks().size();
    Files.write(packs.toPath(), new byte[1]);
    list.updateAvaliableTexturePacks();
    return out + " file=" + list.availableTexturePacks().size();
  }

  /** The collector has freed the cached region file: the next look opens the file again. */
  private static String regionsFreed(File dir) throws IOException {
    RegionFileCache.func_22192_a();
    RegionFile first = RegionFileCache.func_22193_a(dir, 0, 0);
    free();
    RegionFile second = RegionFileCache.func_22193_a(dir, 0, 0);
    boolean same = second == RegionFileCache.func_22193_a(dir, 31, 31);
    first.func_22196_b();
    free();
    RegionFileCache.func_22192_a();
    second.func_22196_b();
    return "again=" + (first == second ? 0 : 1) + " same=" + (same ? 1 : 0);
  }

  private static void free() {
    Map<?, ?> cache = (Map<?, ?>) ClientstepReflect.get(null, RegionFileCache.class,
        "@f:net/minecraft/src/RegionFileCache:cache");
    for (Object reference : cache.values()) {
      ((Reference<?>) reference).clear();
    }
  }

  /** Alpha chunk files: absent at each depth, without level, without blocks, in another chunk's place. */
  private static String alphaLoader(net.minecraft.client.Minecraft mc, File dir) throws IOException {
    ChunkLoader reader = new ChunkLoader(dir, false);
    StringBuilder out = new StringBuilder();
    out.append(loaded(reader, mc, 1, 1));
    Files.createDirectories(new File(dir, "1").toPath());
    out.append(' ').append(loaded(reader, mc, 1, 1));
    Files.createDirectories(new File(dir, "1/1").toPath());
    out.append(' ').append(loaded(reader, mc, 1, 1));
    NBTTagCompound root = new NBTTagCompound();
    write(root, new File(dir, "1/1/c.1.1.dat"));
    out.append(' ').append(loaded(reader, mc, 1, 1));
    NBTTagCompound level = new NBTTagCompound();
    root.setTag("Level", level);
    write(root, new File(dir, "1/1/c.1.1.dat"));
    out.append(' ').append(loaded(reader, mc, 1, 1));
    ClientstepFaultNbt.writeAlphaChunk(dir, 1, 1, false);
    out.append(' ').append(loaded(reader, mc, 1, 1));
    Files.createDirectories(new File(dir, "2/1").toPath());
    Files.copy(new File(dir, "1/1/c.1.1.dat").toPath(), new File(dir, "2/1/c.2.1.dat").toPath());
    out.append(' ').append(loaded(reader, mc, 2, 1));
    return out.toString();
  }

  private static String loaded(ChunkLoader loader, net.minecraft.client.Minecraft mc, int x, int z)
      throws IOException {
    Chunk chunk = loader.loadChunk(mc.theWorld, x, z);
    return chunk == null ? "-" : chunk.xPosition + "," + chunk.zPosition;
  }

  /** A conversion that stopped half way starts again: the chunks already moved are left alone. */
  private static String alphaAgain(File dir) throws IOException {
    final List<Integer> progress = new ArrayList<Integer>();
    IProgressUpdate update = new IProgressUpdate() {
      @Override
      public void func_594_b(String text) {
      }

      @Override
      public void displayLoadingString(String text) {
      }

      @Override
      public void setLoadingProgress(int percent) {
        progress.add(Integer.valueOf(percent));
      }
    };
    File world = new File(dir, "old");
    SaveConverterMcRegion converter = new SaveConverterMcRegion(dir);
    for (int turn = 0; turn < 2; turn++) {
      ClientstepFaultNbt.writeAlphaWorld(world, "old");
      converter.convertMapFormat("old", update);
    }
    return "progress=" + progress.toString().replace(" ", "") + " left=" + names(world);
  }

  /** The list of worlds over a loose file, a folder with no level, and renames that find nothing. */
  private static String worldsOdd(File dir) throws IOException {
    Files.write(new File(dir, "note.txt").toPath(), new byte[1]);
    Files.createDirectories(new File(dir, "bare").toPath());
    ClientstepFaultNbt.writeLevelDat(new File(dirOf(dir, "named"), "level.dat"), "Named", 19132, 1L);
    ClientstepFaultNbt.writeLevelDat(new File(dirOf(dir, "blank"), "level.dat"), "", 19132, 1L);
    SaveConverterMcRegion format = new SaveConverterMcRegion(dir);
    format.func_22170_a("absent", "X");
    format.func_22170_a("bare", "X");
    format.func_22170_a("named", "Renamed");
    List<String> found = new ArrayList<String>();
    for (Object world : format.func_22176_b()) {
      SaveFormatComparator entry = (SaveFormatComparator) world;
      found.add(entry.getFileName() + "=" + entry.getDisplayName());
    }
    Collections.sort(found);
    return found.toString().replace(" ", "") + " bare=" + (format.func_22173_b("bare") == null ? 0 : 1);
  }

  private static File dirOf(File parent, String name) throws IOException {
    return Files.createDirectories(new File(parent, name).toPath()).toFile();
  }

  /** The file of map numbers holds a value that is no short, and a stored file whose root is no compound. */
  private static String mapNumbers(File dir) throws IOException {
    SaveOldDir handler = new SaveOldDir(dir, "maps", false);
    NBTTagCompound numbers = new NBTTagCompound();
    numbers.setInteger("other", 7);
    numbers.setShort("map", (short) 4);
    DataOutputStream out = new DataOutputStream(new FileOutputStream(handler.func_28113_a("idcounts")));
    CompressedStreamTools.func_1139_a(numbers, out);
    out.close();
    MapStorage storage = new MapStorage(handler);
    String ids = "map=" + storage.getUniqueDataId("map") + " other=" + storage.getUniqueDataId("other");
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    NBTTagInt number = new NBTTagInt(3);
    number.setKey("root");
    NBTBase.writeTag(number, new DataOutputStream(raw));
    try {
      CompressedStreamTools.func_1141_a(new DataInputStream(new ByteArrayInputStream(raw.toByteArray())));
      return ids + " root=read";
    } catch (IOException expected) {
      return ids + " root=" + expected.getMessage().replace(' ', '_');
    }
  }

  private static void write(NBTTagCompound tag, File file) throws IOException {
    CompressedStreamTools.writeGzippedCompoundToOutputStream(tag, new FileOutputStream(file));
  }

  private static byte[] counted(String user, int value) {
    return StatFileWriter.func_27185_a(user, "local", Collections.singletonMap(StatList.startGameStat,
        Integer.valueOf(value))).getBytes(StandardCharsets.UTF_8);
  }

  private static void settle() {
    try {
      ClientstepPaidCheck.join(ThreadStatSyncherReceive.class);
    } catch (InterruptedException error) {
      throw new IllegalStateException(error);
    }
  }

  private static String names(File dir) {
    String[] names = dir.list();
    java.util.Arrays.sort(names);
    return String.join(",", names);
  }
}
