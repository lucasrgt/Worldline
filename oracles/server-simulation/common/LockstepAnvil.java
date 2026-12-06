import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Version-4 Anvil chunk observation (256 height across 16 ExtendedBlockStorage sections plus
 * 256-byte biome arrays): chunk load/unload events, per-tick {@code b} diffs over y=0..255,
 * setup {@code h} hashes and periodic {@code d} digests including {@code biomes}.
 */
final class LockstepAnvil {
  private static final byte[] ZERO_4096 = new byte[4096];
  private static final byte[] ZERO_2048 = new byte[2048];
  private static final byte[] FULL_2048 = filled(2048, (byte) 0xff);
  private Map<Long, Snapshot> previous = new TreeMap<>();

  private static final class Snapshot {
    final byte[][] blocks = new byte[16][];
    final byte[][] meta = new byte[16][];

    Snapshot(byte[][] b, byte[][] m) {
      for (int sy = 0; sy < 16; sy++) {
        blocks[sy] = b[sy] == null ? null : b[sy].clone();
        meta[sy] = m[sy] == null ? null : m[sy].clone();
      }
    }
  }

  int count(LockstepGame game) {
    int[] chunks = new int[1];
    game.anvilChunks((x, z, b, m, sky, l, biomes, noSky) -> chunks[0]++);
    return chunks[0];
  }

  void observe(LockstepGame game, LockstepTrace trace) {
    Map<Long, Snapshot> current = new TreeMap<>();
    List<long[]> changes = new ArrayList<>();
    List<String> events = new ArrayList<>();
    game.anvilChunks((x, z, blocks, meta, sky, light, biomes, noSky) -> {
      long key = LockstepObserver.key(x, z);
      Snapshot before = previous.remove(key);
      current.put(key, new Snapshot(blocks, meta));
      if (before == null)
        events.add("c+ " + x + " " + z);
      else
        diff(x, z, before, blocks, meta, changes);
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

  void digest(LockstepGame game, LockstepTrace trace, int tick) {
    MessageDigest blocks = HexDigest.sha256(), meta = HexDigest.sha256(),
        light = HexDigest.sha256(), biomes = HexDigest.sha256();
    Map<Long, ChunkData> sorted = new TreeMap<>();
    game.anvilChunks((x, z, b, m, sky, l, bio, noSky) ->
        sorted.put(LockstepObserver.key(x, z), new ChunkData(b, m, sky, l, bio, noSky)));
    for (Map.Entry<Long, ChunkData> entry : sorted.entrySet()) {
      byte[] head = ByteBuffer.allocate(8).putInt((int) (entry.getKey() >> 32))
          .putInt((int) ((entry.getKey() & 0xffffffffL) - 0x80000000L)).array();
      ChunkData chunk = entry.getValue();
      blocks.update(head);
      meta.update(head);
      light.update(head);
      biomes.update(head);
      biomes.update(chunk.biomes);
      byte[] emptySky = chunk.hasNoSky ? ZERO_2048 : FULL_2048;
      for (int sy = 0; sy < 16; sy++) {
        blocks.update(chunk.blocks[sy] == null ? ZERO_4096 : chunk.blocks[sy]);
        meta.update(chunk.meta[sy] == null ? ZERO_2048 : chunk.meta[sy]);
        light.update(chunk.sky[sy] == null ? emptySky : chunk.sky[sy]);
        light.update(chunk.light[sy] == null ? ZERO_2048 : chunk.light[sy]);
      }
    }
    trace.line("d " + tick + " blocks=" + HexDigest.hex(blocks.digest()) + " meta="
        + HexDigest.hex(meta.digest()) + " light=" + HexDigest.hex(light.digest()) + " biomes="
        + HexDigest.hex(biomes.digest()));
  }

  void chunkHashes(LockstepGame game, LockstepTrace trace) {
    Map<Long, String> sorted = new TreeMap<>();
    game.anvilChunks((x, z, blocks, meta, sky, light, biomes, noSky) -> {
      MessageDigest digest = HexDigest.sha256();
      for (int sy = 0; sy < 16; sy++) {
        digest.update(blocks[sy] == null ? ZERO_4096 : blocks[sy]);
        digest.update(meta[sy] == null ? ZERO_2048 : meta[sy]);
      }
      digest.update(biomes);
      sorted.put(LockstepObserver.key(x, z),
          x + " " + z + " " + HexDigest.hex(digest.digest()).substring(0, 16));
    });
    sorted.values().forEach(value -> trace.line("h " + value));
  }

  private static void diff(int cx, int cz, Snapshot before, byte[][] blocks, byte[][] meta,
      List<long[]> changes) {
    for (int sy = 0; sy < 16; sy++) {
      byte[] oldB = before.blocks[sy], newB = blocks[sy];
      byte[] oldM = before.meta[sy], newM = meta[sy];
      if (oldB == null && newB == null)
        continue;
      byte[] b0 = oldB == null ? ZERO_4096 : oldB, b1 = newB == null ? ZERO_4096 : newB;
      byte[] m0 = oldM == null ? ZERO_2048 : oldM, m1 = newM == null ? ZERO_2048 : newM;
      if (Arrays.equals(b0, b1) && Arrays.equals(m0, m1))
        continue;
      int baseY = sy << 4;
      for (int index = 0; index < 4096; index++) {
        int mv = LockstepObserver.nibble(m1, index);
        if (b0[index] == b1[index] && LockstepObserver.nibble(m0, index) == mv)
          continue;
        int lx = index & 15, lz = index >> 4 & 15, ly = index >> 8;
        changes.add(new long[] {cx * 16 + lx, cz * 16 + lz, baseY | ly, b1[index] & 255, mv});
      }
    }
  }

  private static byte[] filled(int size, byte value) {
    byte[] data = new byte[size];
    Arrays.fill(data, value);
    return data;
  }

  private static final class ChunkData {
    final byte[][] blocks, meta, sky, light;
    final byte[] biomes;
    final boolean hasNoSky;

    ChunkData(byte[][] blocks, byte[][] meta, byte[][] sky, byte[][] light, byte[] biomes, boolean hasNoSky) {
      this.blocks = blocks;
      this.meta = meta;
      this.sky = sky;
      this.light = light;
      this.biomes = biomes;
      this.hasNoSky = hasNoSky;
    }
  }
}
