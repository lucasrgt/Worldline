import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

/**
 * Inspects Beta 1.7.3 McRegion (*.mcr) files: validates sector alignment and timestamp table
 * invariants, computes normalized raw SHA-256 (Sector 1 zeroed), and extracts per-chunk headers,
 * compressed payload hashes, and canonical NBT digests.
 */
final class RegionInspector {
  private static final int SECTOR_BYTES = 4096;

  private RegionInspector() {
  }

  record ChunkRecord(int cx, int cz, int sectorOffset, int sectorCount, boolean hadTimestamp,
      int compressionType, int compLength, String compSha256, String nbtSha256,
      NbtModel.NamedTag nbt) {
    String digestLine() {
      return "chunk " + cx + " " + cz
          + " sector=" + sectorOffset
          + " count=" + sectorCount
          + " ts=" + (hadTimestamp ? "normalized" : "zero")
          + " comp=" + compressionType
          + " comp_len=" + compLength
          + " comp_sha256=" + compSha256
          + " nbt_sha256=" + nbtSha256;
    }
  }

  record RegionReport(long sizeBytes, String normalizedRawSha256, List<ChunkRecord> chunks) {
  }

  static RegionReport inspect(Path file, SchemaCollector schemas) throws IOException {
    String fileName = file.getFileName().toString();
    String[] parts = fileName.split("\\.");
    if (parts.length != 4 || !parts[0].equals("r") || !parts[3].equals("mcr")) {
      throw new IOException("unexpected region filename: " + fileName);
    }
    int rx = Integer.parseInt(parts[1]);
    int rz = Integer.parseInt(parts[2]);
    byte[] bytes = Files.readAllBytes(file);
    if (bytes.length < SECTOR_BYTES * 2 || (bytes.length % SECTOR_BYTES) != 0) {
      throw new IOException("invalid region file length: " + bytes.length + " in " + file);
    }
    ByteBuffer buf = ByteBuffer.wrap(bytes);
    int[] offsets = new int[1024];
    int[] timestamps = new int[1024];
    for (int index = 0; index < 1024; index++) {
      offsets[index] = buf.getInt(index * 4);
      timestamps[index] = buf.getInt(SECTOR_BYTES + index * 4);
    }

    byte[] normalized = Arrays.copyOf(bytes, bytes.length);
    Arrays.fill(normalized, SECTOR_BYTES, SECTOR_BYTES * 2, (byte) 0);
    String normalizedRawSha = NbtModel.sha256Hex(normalized);

    List<ChunkRecord> chunks = new ArrayList<>();
    for (int index = 0; index < 1024; index++) {
      int entry = offsets[index];
      int ts = timestamps[index];
      if (entry == 0) {
        if (ts != 0) {
          throw new IOException("absent chunk slot " + index + " has non-zero timestamp " + ts);
        }
        continue;
      }
      if (ts <= 0) {
        throw new IOException("present chunk slot " + index + " has non-positive timestamp " + ts);
      }
      int sectorOffset = entry >>> 8;
      int sectorCount = entry & 0xFF;
      if (sectorOffset < 2 || sectorCount < 1
          || (long) (sectorOffset + sectorCount) * SECTOR_BYTES > bytes.length) {
        throw new IOException("invalid chunk sector " + sectorOffset + "+" + sectorCount);
      }
      int lx = index & 31;
      int lz = index >> 5;
      int cx = (rx << 5) + lx;
      int cz = (rz << 5) + lz;

      int base = sectorOffset * SECTOR_BYTES;
      int streamLen = buf.getInt(base);
      if (streamLen < 1 || 4 + streamLen > sectorCount * SECTOR_BYTES) {
        throw new IOException("invalid chunk stream length " + streamLen + " at " + cx + "," + cz);
      }
      int compType = bytes[base + 4] & 0xFF;
      int compLen = streamLen - 1;
      byte[] payload = Arrays.copyOfRange(bytes, base + 5, base + 5 + compLen);
      String compSha = NbtModel.sha256Hex(payload);
      byte[] uncompressed = decompress(compType, payload);
      NbtModel.NamedTag parsed = NbtModel.parseAndVerify(uncompressed);
      validateChunkCoords(parsed, cx, cz);
      String nbtSha = NbtModel.sha256Hex(parsed.encode(true));
      schemas.observeChunk(parsed);
      chunks.add(new ChunkRecord(cx, cz, sectorOffset, sectorCount, true, compType, compLen,
          compSha, nbtSha, parsed));
    }
    chunks.sort(Comparator.comparingInt(ChunkRecord::cx).thenComparingInt(ChunkRecord::cz));
    return new RegionReport(bytes.length, normalizedRawSha, chunks);
  }

  private static byte[] decompress(int compType, byte[] payload) throws IOException {
    if (compType == 1) {
      try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(payload))) {
        return in.readAllBytes();
      }
    }
    if (compType == 2) {
      try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(payload))) {
        return in.readAllBytes();
      }
    }
    throw new IOException("unsupported McRegion compression type: " + compType);
  }

  private static void validateChunkCoords(NbtModel.NamedTag root, int expectedCx, int expectedCz)
      throws IOException {
    NbtModel.CompoundTag outer = (NbtModel.CompoundTag) root.value();
    if (!(outer.get("Level") instanceof NbtModel.CompoundTag level)) {
      throw new IOException("chunk missing Level compound");
    }
    if (!(level.get("xPos") instanceof NbtModel.IntTag xPos)
        || !(level.get("zPos") instanceof NbtModel.IntTag zPos)
        || xPos.value() != expectedCx || zPos.value() != expectedCz) {
      throw new IOException("chunk NBT coords do not match region slot "
          + expectedCx + "," + expectedCz);
    }
  }
}
