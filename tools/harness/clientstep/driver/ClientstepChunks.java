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
  private final Map<Long, byte[][]> chunks = new TreeMap<>();
  private World seen;

  ClientstepChunks(net.minecraft.client.Minecraft mc) {
    this.mc = mc;
  }

  void blocks(World world, ClientstepObserver out) throws IOException {
    if (world != seen) {
      if (seen != null)
        out.line("w " + mc.thePlayer.dimension);
      chunks.clear();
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
      byte[][] before = chunks.get(entry.getKey());
      if (before == null) {
        out.line("c+ " + chunk.xPosition + " " + chunk.zPosition + " "
            + ClientstepObserver.sha(chunk.blocks, chunk.data.data).substring(0, 16));
      } else if (Arrays.mismatch(before[0], chunk.blocks) < 0
          && Arrays.mismatch(before[1], chunk.data.data) < 0) {
        continue;
      } else if (out.connect != null && out.connect.mapped(entry.getKey())) { // written whole by a MapChunk
        out.line("c= " + chunk.xPosition + " " + chunk.zPosition + " "
            + ClientstepObserver.sha(chunk.blocks, chunk.data.data).substring(0, 16));
      } else {
        for (int index = 0; index < 32768; index++) {
          int meta = (chunk.data.data[index >> 1] >> ((index & 1) << 2)) & 15;
          int old = (before[1][index >> 1] >> ((index & 1) << 2)) & 15;
          if (before[0][index] != chunk.blocks[index] || meta != old) {
            int x = chunk.xPosition * 16 + (index >> 11), z = chunk.zPosition * 16 + (index >> 7 & 15);
            changes.add(x + " " + z + " " + (index & 127) + " " + (chunk.blocks[index] & 255) + " " + meta);
          }
        }
      }
      chunks.put(entry.getKey(), new byte[][] {chunk.blocks.clone(), chunk.data.data.clone()});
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
      byte[] header = {(byte) (chunk.xPosition >> 24), (byte) (chunk.xPosition >> 16),
          (byte) (chunk.xPosition >> 8), (byte) chunk.xPosition, (byte) (chunk.zPosition >> 24),
          (byte) (chunk.zPosition >> 16), (byte) (chunk.zPosition >> 8), (byte) chunk.zPosition};
      blocks.update(header);
      blocks.update(chunk.blocks);
      meta.update(header);
      meta.update(chunk.data.data);
      light.update(header);
      light.update(chunk.skylightMap.data);
      light.update(chunk.blocklightMap.data);
    }
    out.line("d " + tick + " blocks=" + ClientstepObserver.hex(blocks.digest()) + " meta="
        + ClientstepObserver.hex(meta.digest()) + " light=" + ClientstepObserver.hex(light.digest()));
  }
}
