import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Turns one LockstepGame state into trace lines: the per-tick summary, every block/metadata cell
 * that differs from the previous tick (sorted by x, z, y), chunk load/unload events, every loaded
 * entity in World.loadedEntityList order, periodic SHA-256 digests of all loaded chunks, and
 * per-chunk terrain hashes of the setup state.
 */
final class LockstepObserver {
  private final LockstepGame game;
  private final LockstepTrace trace;
  private final boolean version3, observeTiles;
  private final LockstepTiles tiles;
  private final LockstepAnvil anvil;
  private Map<Long, byte[][]> previous = new TreeMap<>();

  LockstepObserver(LockstepGame game, LockstepTrace trace, boolean version3) {
    this(game, trace, version3, version3);
  }

  LockstepObserver(LockstepGame game, LockstepTrace trace, boolean version3, boolean observeTiles) {
    this.game = game;
    this.trace = trace;
    this.version3 = version3;
    this.observeTiles = observeTiles;
    tiles = new LockstepTiles(game, trace);
    anvil = game.anvil() ? new LockstepAnvil() : null;
  }

  /** Version 3: a mod entity's extra field gains {@code nbt=<hash>} of its writeToNBT compound. */
  private String modExtra(String extra, Object entity) {
    if (!version3 || LockstepLoaderHooks.owner(entity.getClass()).equals("minecraft"))
      return extra;
    String hash = "nbt=" + LockstepNbt.hash(game.entityNbt(entity), game.nbt());
    return extra.equals("-") ? hash : extra + "," + hash;
  }

  String summary() {
    int[] weather = game.weather();
    int chunkCount;
    if (anvil != null) {
      chunkCount = anvil.count(game);
    } else {
      int[] chunks = new int[1];
      game.chunks((x, z, blocks, meta, sky, light) -> chunks[0]++);
      chunkCount = chunks[0];
    }
    int[] entities = new int[1];
    game.entities((id, name, p, yaw, pitch, ground, dead, fall, fire, extra, rand, entity) -> entities[0]++);
    return "time=" + game.time() + " rng=" + hex(LockstepSeeds.state(game.rand())) + " math="
        + hex(mathState()) + " dist=" + game.distHash() + " cave=" + game.ambient() + " rain="
        + weather[0] + ":" + weather[1] + " thunder=" + weather[2] + ":" + weather[3] + " pending="
        + pending() + " chunks=" + chunkCount + " entities=" + entities[0] + " next-id="
        + game.nextEntityId();
  }

  void observe() throws Exception {
    if (anvil != null) {
      anvil.observe(game, trace);
    } else {
      Map<Long, byte[][]> current = new TreeMap<>();
      List<long[]> changes = new ArrayList<>();
      List<String> events = new ArrayList<>();
      game.chunks((x, z, blocks, meta, sky, light) -> {
        long key = key(x, z);
        byte[][] before = previous.remove(key);
        if (before == null) {
          current.put(key, new byte[][] {blocks.clone(), meta.clone()});
          events.add("c+ " + x + " " + z);
        } else if (Arrays.equals(before[0], blocks) && Arrays.equals(before[1], meta)) {
          current.put(key, before);
        } else {
          diff(x, z, before, blocks, meta, changes);
          current.put(key, new byte[][] {blocks.clone(), meta.clone()});
        }
      });
      for (long key : previous.keySet())
        events.add("c- " + (int) (key >> 32) + " " + (int) ((key & 0xffffffffL) - 0x80000000L));
      previous = current;
      events.forEach(trace::line);
      changes.sort((left, right) -> {
        for (int index = 0; index < 3; index++)
          if (left[index] != right[index])
            return Long.compare(left[index], right[index]);
        return 0;
      });
      for (long[] change : changes)
        trace.line("b " + change[0] + " " + change[2] + " " + change[1] + " " + change[3] + " " + change[4]);
    }
    game.entities((id, name, p, yaw, pitch, ground, dead, fall, fire, extra, rand, entity) -> trace.line(
        "e " + id + " " + name + " " + bits(p[0]) + " " + bits(p[1]) + " " + bits(p[2]) + " "
            + bits(p[3]) + " " + bits(p[4]) + " " + bits(p[5]) + " " + bits(yaw) + " "
            + bits(pitch) + " " + (ground ? 1 : 0) + " " + (dead ? 1 : 0) + " " + bits(fall) + " "
            + fire + " " + modExtra(extra, entity) + " rng=" + hex(LockstepSeeds.state(rand))));
    if (observeTiles)
      tiles.observe();
  }

  void digest(int tick) {
    if (anvil != null) {
      anvil.digest(game, trace, tick);
      return;
    }
    MessageDigest blocks = HexDigest.sha256(), meta = HexDigest.sha256(),
        light = HexDigest.sha256();
    Map<Long, byte[][]> sorted = new TreeMap<>();
    game.chunks((x, z, b, m, sky, l) -> sorted.put(key(x, z), new byte[][] {b, m, sky, l}));
    for (Map.Entry<Long, byte[][]> chunk : sorted.entrySet()) {
      byte[] head = ByteBuffer.allocate(8).putInt((int) (chunk.getKey() >> 32))
          .putInt((int) ((chunk.getKey() & 0xffffffffL) - 0x80000000L)).array();
      blocks.update(head);
      blocks.update(chunk.getValue()[0]);
      meta.update(head);
      meta.update(chunk.getValue()[1]);
      light.update(head);
      light.update(chunk.getValue()[2]);
      light.update(chunk.getValue()[3]);
    }
    trace.line("d " + tick + " blocks=" + HexDigest.hex(blocks.digest()) + " meta="
        + HexDigest.hex(meta.digest()) + " light=" + HexDigest.hex(light.digest()));
  }

  /** Setup-only {@code h cx cz hash}: first 16 hex of SHA-256(blocks || meta) per loaded chunk. */
  void chunkHashes() {
    if (anvil != null) {
      anvil.chunkHashes(game, trace);
      return;
    }
    Map<Long, String> sorted = new TreeMap<>();
    String dump = System.getenv("WORLDLINE_LOCKSTEP_DUMP");
    game.chunks((x, z, blocks, meta, sky, light) -> {
      if (dump != null)
        dumpChunk(java.nio.file.Paths.get(dump), x, z, blocks, meta);
      MessageDigest digest = HexDigest.sha256();
      digest.update(blocks);
      digest.update(meta);
      sorted.put(key(x, z), x + " " + z + " " + HexDigest.hex(digest.digest()).substring(0, 16));
    });
    sorted.values().forEach(value -> trace.line("h " + value));
  }

  /** Debug aid: raw setup blocks and metadata of one chunk, never part of the trace. */
  private static void dumpChunk(Path directory, int x, int z, byte[] blocks, byte[] meta) {
    try {
      Files.createDirectories(directory);
      byte[] data = Arrays.copyOf(blocks, blocks.length + meta.length);
      System.arraycopy(meta, 0, data, blocks.length, meta.length);
      Files.write(directory.resolve(x + "." + z + ".bin"), data);
    } catch (java.io.IOException error) {
      throw new IllegalStateException("cannot dump chunk " + x + " " + z, error);
    }
  }

  private String pending() {
    StringBuilder text = new StringBuilder();
    int[] count = new int[1];
    game.pending((x, y, z, id, time) -> {
      count[0]++;
      text.append(x).append(',').append(y).append(',').append(z).append(',').append(id)
          .append(',').append(time).append(';');
    });
    byte[] digest = HexDigest.sha256().digest(text.toString().getBytes(StandardCharsets.UTF_8));
    return count[0] + "/" + HexDigest.hex(digest).substring(0, 16);
  }

  private static void diff(int cx, int cz, byte[][] before, byte[] blocks, byte[] meta,
      List<long[]> changes) {
    if (Arrays.equals(before[0], blocks) && Arrays.equals(before[1], meta))
      return;
    for (int index = 0; index < 32768; index++) {
      int metaValue = nibble(meta, index), id = id(blocks, index);
      if (id(before[0], index) == id && nibble(before[1], index) == metaValue)
        continue;
      changes.add(new long[] {cx * 16 + (index >> 11), cz * 16 + (index >> 7 & 15), index & 127, id, metaValue});
    }
  }

  /**
   * A cell's block id. The id array has 32768 bytes; a chunk holding an id above 255 (a loader's
   * extended ids) has 65536: the low bytes, then the high bytes.
   */
  static int id(byte[] blocks, int index) {
    return blocks[index] & 255 | (blocks.length > 32768 ? (blocks[32768 + index] & 255) << 8 : 0);
  }

  static int nibble(byte[] data, int index) {
    int value = data[index >> 1];
    return (index & 1) == 0 ? value & 15 : value >> 4 & 15;
  }

  private static long mathState() {
    try {
      return LockstepSeeds.state(LockstepSeeds.math());
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("Math.random generator is unreadable", error);
    }
  }

  static long key(int x, int z) {
    return ((long) x << 32) + (z + 0x80000000L);
  }

  static String hex(long value) {
    return Long.toHexString(value);
  }

  static String bits(double value) {
    return Long.toHexString(Double.doubleToRawLongBits(value));
  }

  static String bits(float value) {
    return Integer.toHexString(Float.floatToRawIntBits(value));
  }
}
