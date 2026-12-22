import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Fault inputs of a Beta 1.7.3 script (version 2 or 3): they change the save files in the run
 * directory, the files the game itself opens, and never the game's state. {@code nbt} edits a
 * saved compound (level.dat, a player file or a chunk in its region file), {@code fault-file}
 * puts a directory where the game opens a save or list file (its next open throws
 * FileNotFoundException) or fills the file with bytes that are not gzip, and {@code fault-chunk}
 * damages one chunk's entry in its region file. Both twins meet the same bytes. Tick-0
 * {@code nbt} and {@code fault-file} inputs run after the twin has written the script's level.dat
 * (when it has one) and before any World constructor reads the save.
 */
final class LockstepFaults {
  static final List<String> OPS = java.util.Collections.unmodifiableList(Arrays.asList("nbt",
      "fault-file", "fault-chunk"));
  private static File run, world;
  /** The server's own list files in the run directory (ServerConfigurationManager). */
  private static final List<String> LISTS = java.util.Collections.unmodifiableList(Arrays.asList("ops",
      "banned-players", "banned-ips", "white-list"));
  private static List<String[]> setup = new ArrayList<>();
  private static final List<String> setupEchoes = new ArrayList<>();
  private static boolean ran;

  private LockstepFaults() {
  }

  /** The run's world directory ({@code level-name} is {@code world}) and its tick-0 inputs. */
  static void configure(LockstepScript script, File directory) {
    run = directory;
    world = new File(directory, "world");
    setup = script.inputs(0);
    LockstepScript.require(setup.isEmpty() || script.version == 2 || script.version == 3,
        "fault inputs edit Beta 1.7.3 saves (version 2 or 3)");
    for (String[] op : setup) // the server reads its list files before it builds the worlds
      if (op[2].equals("lines"))
        apply(op, null);
  }

  /** Twin hook: the save initWorld finds is on disk and no World has read it yet. */
  static void beforeWorlds() {
    ran = true;
    for (String[] op : setup)
      setupEchoes.add(op[2].equals("lines") ? echo(op, true) : apply(op, null));
  }

  /** Echoes of the tick-0 inputs (0 for each when the twin has no such hook). */
  static List<String> setupEchoes() {
    if (!ran)
      for (String[] op : setup)
        setupEchoes.add("i " + String.join(" ", op) + " 0");
    return setupEchoes;
  }

  /** One fault input; chunk offsets {@code DX DZ} are block offsets from the overworld spawn. */
  static String apply(String[] op, int[] spawn) {
    try {
      switch (op[0]) {
        case "nbt":
          return echo(op, nbt(target(op[1], spawn), op[2], op[3], op.length > 4 ? op[4] : ""));
        case "fault-file":
          return echo(op, op[2].equals("lines") ? lines(target(op[1], spawn), op)
              : file(target(op[1], spawn), op[2]));
        case "fault-chunk":
          return echo(op, chunk(new int[] {spawn[0] + Integer.parseInt(op[1]) >> 4,
              spawn[2] + Integer.parseInt(op[2]) >> 4}, op[3]));
        default:
          throw new IllegalArgumentException("unknown fault op: " + op[0]);
      }
    } catch (IOException error) {
      throw new UncheckedIOException(error);
    }
  }

  private static String echo(String[] op, boolean result) {
    return "i " + String.join(" ", op) + " " + (result ? 1 : 0);
  }

  /**
   * A save target: {@code level}, {@code level-new}, {@code player:NAME}, {@code player-tmp},
   * one of the list files {@code ops}, {@code banned-players}, {@code banned-ips},
   * {@code white-list} (a File), or {@code chunk:DX:DZ} (an int[] chunk position).
   */
  private static Object target(String name, int[] spawn) {
    if (LISTS.contains(name))
      return new File(run, name + ".txt");
    if (name.equals("level") || name.equals("level-new"))
      return new File(world, name.equals("level") ? "level.dat" : "level.dat_new");
    if (name.equals("player-tmp")) // PlayerNBTManager.writePlayerData writes every player here first
      return new File(new File(world, "players"), "_tmp_.dat");
    if (name.startsWith("player:"))
      return new File(new File(world, "players"), name.substring(7) + ".dat");
    String[] parts = name.split(":");
    LockstepScript.require(parts.length == 3 && parts[0].equals("chunk") && spawn != null,
        "a fault target is level, level-new, player:NAME, player-tmp, a list file or chunk:DX:DZ");
    return new int[] {spawn[0] + Integer.parseInt(parts[1]) >> 4, spawn[2] + Integer.parseInt(parts[2]) >> 4};
  }

  private static boolean nbt(Object target, String path, String type, String value) throws IOException {
    if (target instanceof int[])
      return chunkNbt((int[]) target, path, type, value);
    File file = (File) target;
    LockstepScript.require(!file.getName().endsWith(".txt"), "nbt edits gzip NBT files and chunks, not list files");
    if (!file.isFile())
      return false;
    LockstepNbtTree tree;
    try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(file.toPath())))) {
      tree = LockstepNbtTree.read(in);
    }
    if (!tree.edit(path, type, value))
      return false;
    try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file.toPath())))) {
      tree.write(out);
    }
    return true;
  }

  /** {@code lines A B}: a list file with these entries, as an administrator's editor leaves it. */
  private static boolean lines(Object target, String[] op) throws IOException {
    LockstepScript.require(LISTS.contains(op[1]), "fault-file lines writes a list file: " + op[1]);
    StringBuilder text = new StringBuilder();
    for (String entry : Arrays.asList(op).subList(3, op.length))
      text.append(entry).append('\n'); // the same bytes on every system
    Files.write(((File) target).toPath(), text.toString().getBytes(StandardCharsets.UTF_8));
    return true;
  }

  /**
   * {@code block} moves the file aside (when present) and puts an empty directory in its place;
   * {@code restore} undoes that; {@code garbage} overwrites every byte of the file with 0xEE.
   */
  private static boolean file(Object target, String mode) throws IOException {
    LockstepScript.require(target instanceof File, "fault-file takes a file target, not a chunk");
    File file = (File) target, aside = new File(file.getPath() + ".worldline-fault");
    switch (mode) {
      case "block":
        if (file.isDirectory())
          return false;
        if (file.exists())
          Files.move(file.toPath(), aside.toPath());
        Files.createDirectories(file.toPath());
        return true;
      case "restore":
        if (!file.isDirectory())
          return false;
        Files.delete(file.toPath());
        if (aside.exists())
          Files.move(aside.toPath(), file.toPath());
        return true;
      case "garbage": {
        if (!file.isFile())
          return false;
        byte[] bytes = new byte[(int) file.length()];
        Arrays.fill(bytes, (byte) 0xEE);
        Files.write(file.toPath(), bytes);
        return true;
      }
      default:
        throw new IllegalArgumentException("fault-file mode is block, restore, garbage or lines: " + mode);
    }
  }

  /** The region file of a chunk and its header entry, or null when the chunk was never saved. */
  private static long[] entry(RandomAccessFile region, int[] chunk) throws IOException {
    region.seek(4L * ((chunk[0] & 31) + (chunk[1] & 31) * 32));
    int offset = region.readInt();
    return offset == 0 ? null : new long[] {(offset >> 8) * 4096L, (offset & 255) * 4096L};
  }

  private static File regionFile(int[] chunk) {
    return new File(new File(world, "region"), "r." + (chunk[0] >> 5) + "." + (chunk[1] >> 5) + ".mcr");
  }

  /**
   * {@code garbage} overwrites the compressed bytes, {@code version} writes the unknown
   * compression version 3, {@code length} a length past the chunk's sectors, and {@code truncate}
   * cuts the region file where the chunk starts. RegionFile keeps the file open and its sector
   * table in memory, so every mode stays inside the chunk's sectors or the file's end.
   */
  private static boolean chunk(int[] chunk, String mode) throws IOException {
    File file = regionFile(chunk);
    if (!file.isFile())
      return false;
    try (RandomAccessFile region = new RandomAccessFile(file, "rw")) {
      long[] entry = entry(region, chunk);
      if (entry == null || entry[0] + 5 > region.length())
        return false;
      region.seek(entry[0]);
      int length = region.readInt();
      switch (mode) {
        case "garbage":
          byte[] bytes = new byte[length - 1];
          Arrays.fill(bytes, (byte) 0xEE);
          region.seek(entry[0] + 5);
          region.write(bytes);
          return true;
        case "version":
          region.seek(entry[0] + 4);
          region.writeByte(3);
          return true;
        case "length":
          region.seek(entry[0]);
          region.writeInt((int) entry[1] + 1);
          return true;
        case "truncate":
          region.setLength(entry[0]);
          return true;
        default:
          throw new IllegalArgumentException("fault-chunk mode is garbage, version, length or truncate: " + mode);
      }
    }
  }

  /** Edits a saved chunk's compound in place; false when it is not saved or no longer fits its sectors. */
  private static boolean chunkNbt(int[] chunk, String path, String type, String value) throws IOException {
    File file = regionFile(chunk);
    if (!file.isFile())
      return false;
    try (RandomAccessFile region = new RandomAccessFile(file, "rw")) {
      long[] entry = entry(region, chunk);
      if (entry == null)
        return false;
      region.seek(entry[0]);
      int length = region.readInt(), version = region.readByte();
      if (version != 1 && version != 2)
        return false;
      byte[] packed = new byte[length - 1];
      region.readFully(packed);
      InputStream raw = new ByteArrayInputStream(packed);
      LockstepNbtTree tree;
      try (DataInputStream in = new DataInputStream(version == 1 ? new GZIPInputStream(raw)
          : new InflaterInputStream(raw))) {
        tree = LockstepNbtTree.read(in);
      }
      if (!tree.edit(path, type, value))
        return false;
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      OutputStream sink = version == 1 ? new GZIPOutputStream(bytes) : new DeflaterOutputStream(bytes);
      try (DataOutputStream out = new DataOutputStream(sink)) {
        tree.write(out);
      }
      if (bytes.size() + 5 > entry[1])
        return false;
      region.seek(entry[0]);
      region.writeInt(bytes.size() + 1);
      region.writeByte(version);
      region.write(bytes.toByteArray());
      return true;
    }
  }
}
