package net.minecraft.src;

import java.io.IOException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Tracks Minecraft 1.2.5 Anvil chunks ({@code ExtendedBlockStorage[16]} + {@code blockBiomeArray})
 * across full 256-block height: emits {@code c+}/{@code c-}, {@code b}, {@code w}, and periodic
 * {@code d} block/meta/light/biome digests.
 */
final class ClientstepChunks {
  private static final byte[] EMPTY_4096 = new byte[4096];
  private static final byte[] EMPTY_2048 = new byte[2048];
  private final net.minecraft.client.Minecraft mc;
  private final Map<Long, Snapshot> snapshots = new TreeMap<Long, Snapshot>();
  private World seen;

  ClientstepChunks(net.minecraft.client.Minecraft mc) {
    this.mc = mc;
  }

  void blocks(World world, ClientstepObserver out) throws IOException {
    if (world != seen) {
      if (seen != null) {
        out.line("w " + mc.thePlayer.dimension);
      }
      snapshots.clear();
      seen = world;
    }
    Map<Long, Chunk> loaded = loaded(world);
    List<int[]> changes = new ArrayList<int[]>();
    for (Long key : new ArrayList<Long>(snapshots.keySet())) {
      if (!loaded.containsKey(key)) {
        snapshots.remove(key);
        long raw = key.longValue();
        out.line("c- " + (int) (raw >> 32) + " " + (int) raw);
      }
    }
    for (Map.Entry<Long, Chunk> entry : loaded.entrySet()) {
      Chunk chunk = entry.getValue();
      Snapshot after = Snapshot.capture(chunk);
      Snapshot before = snapshots.get(entry.getKey());
      if (before == null) {
        out.line("c+ " + chunk.xPosition + " " + chunk.zPosition + " " + after.hash());
      } else if (!before.same(after)) {
        if (out.connect != null && out.connect.mapped(entry.getKey().longValue())) {
          out.line("c= " + chunk.xPosition + " " + chunk.zPosition + " " + after.hash());
        } else {
          diff(chunk.xPosition, chunk.zPosition, before, after, changes);
        }
      } else {
        continue;
      }
      snapshots.put(entry.getKey(), after);
    }
    Collections.sort(changes, new Comparator<int[]>() {
      public int compare(int[] a, int[] b) {
        int c = Integer.compare(a[0], b[0]);
        if (c != 0) {
          return c;
        }
        c = Integer.compare(a[2], b[2]);
        return c != 0 ? c : Integer.compare(a[1], b[1]);
      }
    });
    for (int[] c : changes) {
      out.line("b " + c[0] + " " + c[1] + " " + c[2] + " " + c[3] + " " + c[4]);
    }
  }

  private static void diff(int cx, int cz, Snapshot before, Snapshot after, List<int[]> out) {
    for (int sy = 0; sy < 16; sy++) {
      byte[] blA = after.lsb[sy];
      byte[] blB = before.lsb[sy];
      byte[] msA = after.msb[sy];
      byte[] msB = before.msb[sy];
      byte[] mtA = after.meta[sy];
      byte[] mtB = before.meta[sy];
      if (Arrays.equals(blA, blB) && Arrays.equals(msA, msB) && Arrays.equals(mtA, mtB)) {
        continue;
      }
      int baseX = cx * 16;
      int baseY = sy * 16;
      int baseZ = cz * 16;
      for (int idx = 0; idx < 4096; idx++) {
        int idA = blockId(blA, msA, idx);
        int idB = blockId(blB, msB, idx);
        int mA = nibble(mtA, idx);
        int mB = nibble(mtB, idx);
        if (idA != idB || mA != mB) {
          int x = baseX + (idx & 15);
          int z = baseZ + ((idx >> 4) & 15);
          int y = baseY + ((idx >> 8) & 15);
          out.add(new int[] {x, y, z, idA, mA});
        }
      }
    }
  }

  private static int blockId(byte[] lsb, byte[] msb, int idx) {
    int low = lsb == null ? 0 : (lsb[idx] & 255);
    int high = msb == null ? 0 : nibble(msb, idx);
    return (high << 8) | low;
  }

  private static int nibble(byte[] arr, int idx) {
    if (arr == null) {
      return 0;
    }
    int b = arr[idx >> 1] & 255;
    return (idx & 1) == 0 ? (b & 15) : ((b >> 4) & 15);
  }

  private Map<Long, Chunk> loaded(World world) {
    Map<Long, Chunk> result = new TreeMap<Long, Chunk>();
    IChunkProvider provider = world.getChunkProvider();
    if (provider instanceof ChunkProviderClient) {
      Chunk empty = (Chunk) ClientstepReflect.get(
          provider, ChunkProviderClient.class, "@f:net/minecraft/src/ChunkProviderClient:blankChunk");
      Object table = ClientstepReflect.get(
          provider, ChunkProviderClient.class, "@f:net/minecraft/src/ChunkProviderClient:chunkMapping");
      Object[] buckets = (Object[]) ClientstepReflect.get(
          table, LongHashMap.class, "@f:net/minecraft/src/LongHashMap:hashArray");
      for (Object bucket : buckets) {
        for (Object entry = bucket; entry != null; entry = ClientstepReflect.get(
            entry, LongHashMapEntry.class, "@f:net/minecraft/src/LongHashMapEntry:nextEntry")) {
          Chunk chunk = (Chunk) ClientstepReflect.get(
              entry, LongHashMapEntry.class, "@f:net/minecraft/src/LongHashMapEntry:value");
          if (chunk != null && chunk != empty) {
            long key = (((long) chunk.xPosition) << 32) | (chunk.zPosition & 0xffffffffL);
            result.put(Long.valueOf(key), chunk);
          }
        }
      }
      return result;
    }
    if (!(provider instanceof ChunkProvider)) {
      throw new IllegalStateException("1.2.5 client world has no ChunkProvider");
    }
    Class<?> type = ChunkProvider.class;
    Chunk empty = (Chunk) ClientstepReflect.get(
        provider, type, "@f:net/minecraft/src/ChunkProvider:emptyChunk");
    List<?> list = (List<?>) ClientstepReflect.get(
        provider, type, "@f:net/minecraft/src/ChunkProvider:chunkList");
    for (Object value : list) {
      Chunk chunk = (Chunk) value;
      if (chunk != empty) {
        long key = (((long) chunk.xPosition) << 32) | (chunk.zPosition & 0xffffffffL);
        result.put(Long.valueOf(key), chunk);
      }
    }
    return result;
  }

  void digest(int tick, ClientstepObserver out) throws IOException {
    MessageDigest blocks = ClientstepReflect.sha256();
    MessageDigest meta = ClientstepReflect.sha256();
    MessageDigest light = ClientstepReflect.sha256();
    MessageDigest biomes = ClientstepReflect.sha256();
    for (Chunk chunk : loaded(mc.theWorld).values()) {
      byte[] header = {
          (byte) (chunk.xPosition >> 24), (byte) (chunk.xPosition >> 16),
          (byte) (chunk.xPosition >> 8), (byte) chunk.xPosition,
          (byte) (chunk.zPosition >> 24), (byte) (chunk.zPosition >> 16),
          (byte) (chunk.zPosition >> 8), (byte) chunk.zPosition};
      blocks.update(header);
      meta.update(header);
      light.update(header);
      biomes.update(header);
      biomes.update(chunk.getBiomeArray());
      ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
      for (int sy = 0; sy < 16; sy++) {
        ExtendedBlockStorage sec = sections[sy];
        if (sec == null) {
          blocks.update(EMPTY_4096);
          meta.update(EMPTY_2048);
          light.update(EMPTY_2048);
          light.update(EMPTY_2048);
        } else {
          blocks.update(sec.func_48692_g());
          NibbleArray msb = sec.getBlockMSBArray();
          if (msb != null) {
            blocks.update(msb.data);
          }
          meta.update(sec.func_48697_j().data);
          light.update(sec.getSkylightArray().data);
          light.update(sec.getBlocklightArray().data);
        }
      }
    }
    out.line("d " + tick + " blocks=" + ClientstepNbt.hex(blocks.digest())
        + " meta=" + ClientstepNbt.hex(meta.digest())
        + " light=" + ClientstepNbt.hex(light.digest())
        + " biomes=" + ClientstepNbt.hex(biomes.digest()));
  }

  private static final class Snapshot {
    final byte[][] lsb = new byte[16][];
    final byte[][] msb = new byte[16][];
    final byte[][] meta = new byte[16][];

    static Snapshot capture(Chunk chunk) {
      Snapshot snap = new Snapshot();
      ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
      for (int sy = 0; sy < 16; sy++) {
        ExtendedBlockStorage sec = sections[sy];
        if (sec != null) {
          snap.lsb[sy] = sec.func_48692_g().clone();
          NibbleArray ms = sec.getBlockMSBArray();
          snap.msb[sy] = ms == null ? null : ms.data.clone();
          snap.meta[sy] = sec.func_48697_j().data.clone();
        }
      }
      return snap;
    }

    boolean same(Snapshot other) {
      for (int sy = 0; sy < 16; sy++) {
        if (!Arrays.equals(lsb[sy], other.lsb[sy])
            || !Arrays.equals(msb[sy], other.msb[sy])
            || !Arrays.equals(meta[sy], other.meta[sy])) {
          return false;
        }
      }
      return true;
    }

    String hash() {
      MessageDigest md = ClientstepReflect.sha256();
      for (int sy = 0; sy < 16; sy++) {
        md.update(lsb[sy] == null ? EMPTY_4096 : lsb[sy]);
        if (msb[sy] != null) {
          md.update(msb[sy]);
        }
        md.update(meta[sy] == null ? EMPTY_2048 : meta[sy]);
      }
      return ClientstepNbt.hex(md.digest()).substring(0, 16);
    }
  }
}
