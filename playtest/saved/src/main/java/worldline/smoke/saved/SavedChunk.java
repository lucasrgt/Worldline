package worldline.smoke.saved;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.InflaterInputStream;
import worldline.api.BlockPosition;
import worldline.api.BlockState;

/**
 * The blocks of one chunk in the region file. The official server draws random block ticks only around a
 * player, and such a tick takes the mark 8 from a leaf near a log. The file, written after the last player
 * left, holds the state from before any draw.
 */
public final class SavedChunk {
  private final Map<String, byte[]> arrays = new HashMap<>();

  private SavedChunk() {
  }

  public static SavedChunk read(Path server, int cx, int cz) throws IOException {
    Path region = server.resolve("world/region/r." + (cx >> 5) + "." + (cz >> 5) + ".mcr");
    byte[] packed;
    try (RandomAccessFile file = new RandomAccessFile(region.toFile(), "r")) {
      file.seek(((cx & 31) + (cz & 31) * 32) * 4L);
      int place = file.readInt() >>> 8;
      if (place == 0)
        throw new IllegalStateException("the chunk was not saved");
      file.seek(place * 4096L);
      packed = new byte[file.readInt() - 1];
      if (file.readUnsignedByte() != 2)
        throw new IllegalStateException("the chunk is not a zlib stream");
      file.readFully(packed);
    }
    SavedChunk chunk = new SavedChunk();
    try (DataInputStream in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(packed)))) {
      chunk.tag(in, in.readUnsignedByte(), in.readUTF());
    }
    return chunk;
  }

  public BlockState at(BlockPosition p) {
    int index = (p.x() & 15) << 11 | (p.z() & 15) << 7 | p.y();
    int pair = arrays.get("Data")[index >> 1];
    return new BlockState(arrays.get("Blocks")[index] & 255, (index & 1) == 0 ? pair & 15 : pair >> 4 & 15);
  }

  private void tag(DataInputStream in, int type, String name) throws IOException {
    int[] sizes = {0, 1, 2, 4, 8, 4, 8};
    if (type < sizes.length) {
      in.readFully(new byte[sizes[type]]);
    } else if (type == 7) {
      byte[] bytes = new byte[in.readInt()];
      in.readFully(bytes);
      arrays.putIfAbsent(name, bytes);
    } else if (type == 8) {
      in.readUTF();
    } else if (type == 9) {
      int each = in.readUnsignedByte();
      for (int left = in.readInt(); left > 0; left--)
        tag(in, each, "");
    } else if (type == 10) {
      for (int next = in.readUnsignedByte(); next != 0; next = in.readUnsignedByte())
        tag(in, next, in.readUTF());
    } else {
      throw new IOException("unknown tag " + type);
    }
  }
}
