package net.minecraft.src;

import java.io.IOException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Tracks the client's loaded chunks for the trace: {@code c+}/{@code c-} when a chunk loads or
 * unloads, {@code b} lines for every changed block, {@code w} on a dimension change, and the
 * periodic {@code d} block, metadata and light digests.
 */
final class ClientstepChunks {
  private final net.minecraft.client.Minecraft mc;
  private final Map<Long, byte[][]> chunks = new TreeMap<Long, byte[][]>();
  private final Map<Chunk, FlattenedCache> flattened =
      new java.util.IdentityHashMap<Chunk, FlattenedCache>();
  private World seen;

  ClientstepChunks(net.minecraft.client.Minecraft mc) {
    this.mc = mc;
  }

  void blocks(World world, ClientstepObserver out) throws IOException {
    if (world != seen) {
      if (seen != null)
        out.line("w " + mc.thePlayer.dimension);
      chunks.clear();
      flattened.clear();
      seen = world;
    }
    Map<Long, Chunk> loaded = loaded(world);
    List<String> changes = new ArrayList<>();
    for (Long key : new ArrayList<>(chunks.keySet()))
      if (!loaded.containsKey(key)) {
        chunks.remove(key);
        out.line("c- " + (int) (key >> 32) + " " + (int) (long) key);
      }
    for (Map.Entry<Long, Chunk> entry : loaded.entrySet()) {
      Chunk chunk = entry.getValue();
      byte[][] current = snapshotBlocks(chunk);
      byte[][] before = chunks.get(entry.getKey());
      if (before == null) {
        out.line("c+ " + chunk.xPosition + " " + chunk.zPosition + " "
            + ClientstepObserver.sha(current[0], current[1]).substring(0, 16));
      } else if (Arrays.equals(before[0], current[0]) && Arrays.equals(before[1], current[1])) {
        continue;
      } else if (out.connect != null && out.connect.mapped(entry.getKey())) { // written whole by a MapChunk
        out.line("c= " + chunk.xPosition + " " + chunk.zPosition + " "
            + ClientstepObserver.sha(current[0], current[1]).substring(0, 16));
      } else {
        for (int index = 0; index < 32768; index++) {
          int meta = (current[1][index >> 1] >> ((index & 1) << 2)) & 15;
          int old = (before[1][index >> 1] >> ((index & 1) << 2)) & 15;
          int id = blockId(current[0], index);
          int oldId = blockId(before[0], index);
          if (oldId != id || meta != old) {
            int x = chunk.xPosition * 16 + (index >> 11);
            int z = chunk.zPosition * 16 + (index >> 7 & 15);
            changes.add(x + " " + z + " " + (index & 127) + " " + id + " " + meta);
          }
        }
      }
      chunks.put(entry.getKey(), new byte[][] {current[0].clone(), current[1].clone()});
    }
    changes.sort(ClientstepChunks::byPosition);
    for (String change : changes) {
      String[] part = change.split(" ");
      out.line("b " + part[0] + " " + part[2] + " " + part[1] + " " + part[3] + " " + part[4]);
    }
  }

  private static int byPosition(String left, String right) {
    String[] a = left.split(" "), b = right.split(" ");
    for (int index = 0; index < 3; index++) {
      int order = Integer.compare(Integer.parseInt(a[index]), Integer.parseInt(b[index]));
      if (order != 0)
        return order;
    }
    return 0;
  }

  private Map<Long, Chunk> loaded(World world) {
    Map<Long, Chunk> result = new TreeMap<>();
    IChunkProvider provider = world.getIChunkProvider();
    if (provider instanceof ChunkProviderClient) { // connect mode: the chunks the server has sent
      Map<?, ?> sent = (Map<?, ?>) ClientstepReflect.get(provider, ChunkProviderClient.class,
          "@f:net/minecraft/src/ChunkProviderClient:chunkMapping");
      for (Object value : sent.values()) {
        Chunk chunk = (Chunk) value;
        result.put(((long) chunk.xPosition << 32) | (chunk.zPosition & 0xffffffffL), chunk);
      }
      return result;
    }
    if (!(provider instanceof ChunkProvider))
      throw new IllegalStateException("client world has no ChunkProvider");
    Class<?> type = ChunkProvider.class;
    Chunk empty = (Chunk) ClientstepReflect.get(provider, type, "@f:net/minecraft/src/ChunkProvider:field_28064_b");
    List<?> list = (List<?>) ClientstepReflect.get(provider, type, "@f:net/minecraft/src/ChunkProvider:chunkList");
    for (Object value : list) {
      Chunk chunk = (Chunk) value;
      if (chunk != empty)
        result.put(((long) chunk.xPosition << 32) | (chunk.zPosition & 0xffffffffL), chunk);
    }
    return result;
  }

  void digest(int tick, ClientstepObserver out) throws IOException {
    MessageDigest blocks = ClientstepObserver.digest(), meta = ClientstepObserver.digest(),
        light = ClientstepObserver.digest();
    for (Chunk chunk : loaded(mc.theWorld).values()) {
      byte[][] arrays = snapshotBlocks(chunk);
      byte[][] lights = snapshotLight(chunk);
      byte[] header = {(byte) (chunk.xPosition >> 24), (byte) (chunk.xPosition >> 16),
          (byte) (chunk.xPosition >> 8), (byte) chunk.xPosition, (byte) (chunk.zPosition >> 24),
          (byte) (chunk.zPosition >> 16), (byte) (chunk.zPosition >> 8), (byte) chunk.zPosition};
      blocks.update(header);
      blocks.update(arrays[0]);
      meta.update(header);
      meta.update(arrays[1]);
      light.update(header);
      light.update(lights[0]);
      light.update(lights[1]);
    }
    out.line("d " + tick + " blocks=" + ClientstepObserver.hex(blocks.digest()) + " meta="
        + ClientstepObserver.hex(meta.digest()) + " light=" + ClientstepObserver.hex(light.digest()));
  }

  private byte[][] snapshotBlocks(Chunk chunk) {
    if (chunk.data != null)
      return new byte[][] {chunk.blocks, chunk.data.data};
    Object[] sections = ClientstepLoaderHooks.flattenedSections(chunk);
    FlattenedCache cache = flattened.get(chunk);
    if (cache == null) {
      cache = new FlattenedCache();
      flattened.put(chunk, cache);
    }
    if (sections == null)
      return fullScanBlocks(chunk);
    boolean anyChanged = !cache.initialized;
    for (int s = 0; s < 8; s++) {
      Object sec = s < sections.length ? sections[s] : null;
      if (sec == null) {
        if (cache.initialized && cache.secRef[s] == null)
          continue;
        clearSection(cache, s);
        cache.secRef[s] = null;
        cache.dataRef[s] = null;
        cache.longs[s] = null;
        cache.meta[s] = null;
        anyChanged = true;
        continue;
      }
      Object[] fp = ClientstepLoaderHooks.sectionFingerprint(sec);
      if (fp == null)
        return fullScanBlocks(chunk);
      Object data = fp[0];
      int size = ((Integer) fp[1]).intValue();
      Object single = fp[2];
      long[] longs = (long[]) fp[3];
      byte[] meta = (byte[]) fp[4];
      boolean same = cache.initialized && sec == cache.secRef[s] && data == cache.dataRef[s]
          && size == cache.paletteSize[s] && single == cache.single[s]
          && Arrays.equals(longs, cache.longs[s]) && Arrays.equals(meta, cache.meta[s]);
      if (same)
        continue;
      scanSection(chunk, cache, s);
      cache.secRef[s] = sec;
      cache.dataRef[s] = data;
      cache.paletteSize[s] = size;
      cache.single[s] = single;
      cache.longs[s] = longs == null ? null : longs.clone();
      cache.meta[s] = meta == null ? null : meta.clone();
      anyChanged = true;
    }
    cache.initialized = true;
    if (anyChanged) {
      boolean extended = false;
      for (int i = 32768; i < 65536; i++) {
        if (cache.blocks[i] != 0) {
          extended = true;
          break;
        }
      }
      cache.exposed = new byte[][] {
          extended ? cache.blocks : Arrays.copyOf(cache.blocks, 32768), cache.metaBytes};
    }
    return cache.exposed;
  }

  private static void clearSection(FlattenedCache cache, int s) {
    int y0 = s << 4;
    int y1 = y0 + 16;
    for (int x = 0; x < 16; x++) {
      for (int z = 0; z < 16; z++) {
        int col = x << 11 | z << 7;
        for (int y = y0; y < y1; y++) {
          int index = col | y;
          cache.blocks[index] = 0;
          cache.blocks[32768 + index] = 0;
          if ((index & 1) == 0)
            cache.metaBytes[index >> 1] = 0;
        }
      }
    }
  }

  private static void scanSection(Chunk chunk, FlattenedCache cache, int s) {
    int y0 = s << 4;
    int y1 = y0 + 16;
    for (int x = 0; x < 16; x++) {
      for (int z = 0; z < 16; z++) {
        int col = x << 11 | z << 7;
        for (int y = y0; y < y1; y += 2) {
          int idx0 = col | y;
          int id0 = chunk.getBlockID(x, y, z);
          int id1 = chunk.getBlockID(x, y + 1, z);
          ClientstepScript.require(id0 >= 0 && id0 < 65536 && id1 >= 0 && id1 < 65536,
              "block id out of range");
          cache.blocks[idx0] = (byte) id0;
          cache.blocks[32768 + idx0] = (byte) (id0 >> 8);
          cache.blocks[idx0 + 1] = (byte) id1;
          cache.blocks[32768 + idx0 + 1] = (byte) (id1 >> 8);
          int m0 = id0 == 0 ? 0 : (chunk.getBlockMetadata(x, y, z) & 15);
          int m1 = id1 == 0 ? 0 : (chunk.getBlockMetadata(x, y + 1, z) & 15);
          cache.metaBytes[idx0 >> 1] = (byte) (m0 | (m1 << 4));
        }
      }
    }
  }

  private static byte[][] fullScanBlocks(Chunk chunk) {
    FlattenedCache tmp = new FlattenedCache();
    for (int s = 0; s < 8; s++)
      scanSection(chunk, tmp, s);
    boolean extended = false;
    for (int i = 32768; i < 65536; i++) {
      if (tmp.blocks[i] != 0) {
        extended = true;
        break;
      }
    }
    return new byte[][] {extended ? tmp.blocks : Arrays.copyOf(tmp.blocks, 32768), tmp.metaBytes};
  }

  private static final class FlattenedCache {
    boolean initialized;
    final byte[] blocks = new byte[65536];
    final byte[] metaBytes = new byte[16384];
    final Object[] secRef = new Object[8];
    final Object[] dataRef = new Object[8];
    final int[] paletteSize = new int[8];
    final Object[] single = new Object[8];
    final long[][] longs = new long[8][];
    final byte[][] meta = new byte[8][];
    byte[][] exposed;
  }

  private static byte[][] snapshotLight(Chunk chunk) {
    if (chunk.data != null)
      return new byte[][] {chunk.skylightMap.data, chunk.blocklightMap.data};
    byte[] sky = new byte[16384];
    byte[] light = new byte[16384];
    for (int x = 0; x < 16; x++) {
      for (int z = 0; z < 16; z++) {
        int col = x << 11 | z << 7;
        for (int y = 0; y < 128; y++) {
          int index = col | y;
          int shift = (index & 1) << 2;
          sky[index >> 1] |= (byte) ((chunk.getSavedLightValue(EnumSkyBlock.Sky, x, y, z) & 15)
              << shift);
          light[index >> 1] |= (byte) ((chunk.getSavedLightValue(EnumSkyBlock.Block, x, y, z) & 15)
              << shift);
        }
      }
    }
    return new byte[][] {sky, light};
  }

  private static int blockId(byte[] blocks, int index) {
    int low = blocks[index] & 255;
    return blocks.length == 65536 ? low | ((blocks[32768 + index] & 255) << 8) : low;
  }
}
