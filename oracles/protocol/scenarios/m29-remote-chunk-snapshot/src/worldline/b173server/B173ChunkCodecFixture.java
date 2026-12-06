package worldline.b173server;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.zip.Deflater;
import worldline.api.BlockState;
import worldline.api.RemoteChunkSnapshot;

/**
 * Encodes a synthetic Packet51 body with the Protocol 14 plane layout (block IDs, then metadata,
 * block light and sky light as nibbles at index (x * 16 + z) * 128 + y, the low nibble first) and
 * checks that the adapter decodes every cell back, and rejects a truncated payload.
 */
public final class B173ChunkCodecFixture {
  private static final int WIDTH = 16, HEIGHT = 128, DEPTH = 16;

  private B173ChunkCodecFixture() {
  }

  public static void verifyLayout() throws Exception {
    int volume = WIDTH * HEIGHT * DEPTH;
    byte[] ids = new byte[volume];
    byte[] metadata = new byte[volume / 2], blockLight = new byte[volume / 2],
        skyLight = new byte[volume / 2];
    for (int x = 0; x < WIDTH; x++)
      for (int z = 0; z < DEPTH; z++) {
        for (int y = 0; y < HEIGHT; y++) {
          int index = (x * DEPTH + z) * HEIGHT + y;
          ids[index] = (byte) ((x * 17 + y * 3 + z * 5) & 255);
          set(metadata, index, (x + y + z) & 15);
          set(blockLight, index, (x + y) & 15);
          set(skyLight, index, (15 - z + y) & 15);
        }
      }
    byte[] raw = planes(ids, metadata, blockLight, skyLight);
    byte[] encoded = packet(raw);
    RemoteChunkSnapshot snapshot =
        B173ChunkCodec.read(new DataInputStream(new ByteArrayInputStream(encoded)));
    for (int x = 0; x < WIDTH; x++)
      for (int z = 0; z < DEPTH; z++) {
        for (int y = 0; y < HEIGHT; y++) {
          int index = (x * DEPTH + z) * HEIGHT + y;
          require(snapshot.blockAt(x, y, z).equals(
                      new BlockState(ids[index] & 255, get(metadata, index))),
              "block layout drift");
          require(snapshot.blockLightAt(x, y, z) == get(blockLight, index),
              "block-light layout drift");
          require(snapshot.skyLightAt(x, y, z) == get(skyLight, index),
              "sky-light layout drift");
        }
      }
    byte[] truncated = java.util.Arrays.copyOf(encoded, encoded.length - 1);
    try {
      B173ChunkCodec.read(new DataInputStream(new ByteArrayInputStream(truncated)));
      throw new AssertionError("truncated chunk was accepted");
    } catch (IOException expected) {
    }
  }

  private static void set(byte[] plane, int index, int value) {
    int shift = (index & 1) * 4;
    plane[index >> 1] = (byte) (plane[index >> 1] & ~(15 << shift) | value << shift);
  }

  private static int get(byte[] plane, int index) {
    return plane[index >> 1] >> (index & 1) * 4 & 15;
  }

  private static byte[] planes(byte[]... values) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    for (byte[] value : values)
      bytes.write(value);
    return bytes.toByteArray();
  }

  private static byte[] packet(byte[] raw) throws IOException {
    Deflater deflater = new Deflater(-1);
    deflater.setInput(raw);
    deflater.finish();
    byte[] compressed = new byte[raw.length];
    int size = deflater.deflate(compressed);
    deflater.end();
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    DataOutputStream output = new DataOutputStream(bytes);
    output.writeInt(32);
    output.writeShort(0);
    output.writeInt(-16);
    output.writeByte(WIDTH - 1);
    output.writeByte(HEIGHT - 1);
    output.writeByte(DEPTH - 1);
    output.writeInt(size);
    output.write(compressed, 0, size);
    output.close();
    return bytes.toByteArray();
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new AssertionError(message);
  }
}
