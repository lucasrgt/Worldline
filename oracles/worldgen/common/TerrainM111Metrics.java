import java.nio.ByteBuffer;
import java.security.MessageDigest;

/**
 * Computes exact m111 (chunk 0,0) and m121 (3x3 region -1..1) terrain digests using the exact
 * formulas from FixedSeedTerrainSmoke and FixedSeedRegionSmoke for cross-checking against the
 * existing frozen smoke evidence.
 */
final class TerrainM111Metrics {
  private TerrainM111Metrics() {
  }

  static void emit(TerrainGame game) {
    emitM111(game.chunk(0, 0));
    emitM121(game);
  }

  private static void emitM111(TerrainGame.ChunkData chunk) {
    MessageDigest terrain = HexDigest.sha256();
    MessageDigest surface = HexDigest.sha256();
    ByteBuffer column = ByteBuffer.allocate(4);
    int nonair = 0, solid = 0;
    for (int x = 0; x < 16; x++)
      for (int z = 0; z < 16; z++) {
        for (int y = 0; y < 128; y++) {
          int id = blockId(chunk, x, y, z);
          if (id != 0)
            nonair++;
          boolean isSolid = solid(id);
          if (isSolid)
            solid++;
          terrain.update((byte) (isSolid ? 1 : 0));
        }
        int topY = top(chunk, x, z);
        column.clear();
        column.putShort((short) topY)
            .put((byte) blockId(chunk, x, topY, z))
            .put((byte) metadata(chunk, x, topY, z));
        surface.update(column.array());
      }
    System.out.println("M111_METRIC=nonair=" + nonair + ",solid=" + solid
        + ",terrain=" + HexDigest.hex(terrain.digest())
        + ",surface=" + HexDigest.hex(surface.digest()));
  }

  private static void emitM121(TerrainGame game) {
    MessageDigest surface = HexDigest.sha256();
    MessageDigest seams = HexDigest.sha256();
    ByteBuffer row = ByteBuffer.allocate(8);
    TerrainGame.ChunkData[][] grid = new TerrainGame.ChunkData[3][3];
    int solid = 0;
    for (int cx = -1; cx <= 1; cx++)
      for (int cz = -1; cz <= 1; cz++) {
        TerrainGame.ChunkData chunk = game.chunk(cx, cz);
        grid[cx + 1][cz + 1] = chunk;
        for (int x = 0; x < 16; x++)
          for (int z = 0; z < 16; z++) {
            for (int y = 0; y < 128; y++)
              if (solid(blockId(chunk, x, y, z)))
                solid++;
            int topY = top(chunk, x, z);
            row.clear();
            row.putInt(cx * 16 + x)
                .putShort((short) (cz * 16 + z))
                .put((byte) topY)
                .put((byte) blockId(chunk, x, topY, z));
            surface.update(row.array());
            surface.update((byte) metadata(chunk, x, topY, z));
          }
      }
    for (int cx = 0; cx < 2; cx++)
      for (int cz = 0; cz < 3; cz++)
        for (int z = 0; z < 16; z++)
          for (int y = 0; y < 128; y++) {
            seams.update((byte) (solid(blockId(grid[cx][cz], 15, y, z)) ? 1 : 0));
            seams.update((byte) (solid(blockId(grid[cx + 1][cz], 0, y, z)) ? 1 : 0));
          }
    for (int cz = 0; cz < 2; cz++)
      for (int cx = 0; cx < 3; cx++)
        for (int x = 0; x < 16; x++)
          for (int y = 0; y < 128; y++) {
            seams.update((byte) (solid(blockId(grid[cx][cz], x, y, 15)) ? 1 : 0));
            seams.update((byte) (solid(blockId(grid[cx][cz + 1], x, y, 0)) ? 1 : 0));
          }
    System.out.println("M121_METRIC=solid=" + solid
        + ",surface=" + HexDigest.hex(surface.digest())
        + ",solidSeams=" + HexDigest.hex(seams.digest()));
  }

  private static int blockId(TerrainGame.ChunkData chunk, int x, int y, int z) {
    return chunk.blocks[(x << 11) | (z << 7) | y] & 0xFF;
  }

  private static int metadata(TerrainGame.ChunkData chunk, int x, int y, int z) {
    int index = (x << 11) | (z << 7) | y;
    int value = chunk.meta[index >> 1] & 0xFF;
    return (index & 1) == 0 ? value & 0xF : (value >> 4) & 0xF;
  }

  private static int top(TerrainGame.ChunkData chunk, int x, int z) {
    for (int y = 127; y >= 0; y--)
      if (blockId(chunk, x, y, z) != 0)
        return y;
    return -1;
  }

  private static boolean solid(int id) {
    return id != 0 && id != 8 && id != 9 && id != 10 && id != 11;
  }
}
