import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

/**
 * Inspects McRegion (*.mcr) and Anvil (*.mca) region files: validates sector alignment and
 * timestamp table invariants, computes normalized raw SHA-256 (Sector 1 zeroed), and extracts
 * per-chunk headers, compressed payload hashes, and canonical NBT digests.
 */
final class RegionInspector {
  private static final int SECTOR_BYTES = 4096;

  private RegionInspector() {
  }

  static final class ChunkRecord {
    private final int cx;
    private final int cz;
    private final int sectorOffset;
    private final int sectorCount;
    private final boolean hadTimestamp;
    private final int compressionType;
    private final int compLength;
    private final String compSha256;
    private final String nbtSha256;
    private final NbtModel.NamedTag nbt;

    ChunkRecord(int cx, int cz, int sectorOffset, int sectorCount, boolean hadTimestamp,
        int compressionType, int compLength, String compSha256, String nbtSha256,
        NbtModel.NamedTag nbt) {
      this.cx = cx;
      this.cz = cz;
      this.sectorOffset = sectorOffset;
      this.sectorCount = sectorCount;
      this.hadTimestamp = hadTimestamp;
      this.compressionType = compressionType;
      this.compLength = compLength;
      this.compSha256 = compSha256;
      this.nbtSha256 = nbtSha256;
      this.nbt = nbt;
    }

    int cx() { return cx; }
    int cz() { return cz; }
    int sectorOffset() { return sectorOffset; }
    int sectorCount() { return sectorCount; }
    int compLength() { return compLength; }
    String compSha256() { return compSha256; }
    String nbtSha256() { return nbtSha256; }
    NbtModel.NamedTag nbt() { return nbt; }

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

  static final class RegionReport {
    private final long sizeBytes;
    private final String normalizedRawSha256;
    private final List<ChunkRecord> chunks;

    RegionReport(long sizeBytes, String normalizedRawSha256, List<ChunkRecord> chunks) {
      this.sizeBytes = sizeBytes;
      this.normalizedRawSha256 = normalizedRawSha256;
      this.chunks = chunks;
    }

    long sizeBytes() { return sizeBytes; }
    String normalizedRawSha256() { return normalizedRawSha256; }
    List<ChunkRecord> chunks() { return chunks; }
  }

  static RegionReport inspect(Path file, SchemaCollector schemas) throws IOException {
    String fileName = file.getFileName().toString();
    String[] parts = fileName.split("\\.");
    boolean isMca = parts.length == 4 && "r".equals(parts[0]) && "mca".equals(parts[3]);
    boolean isMcr = parts.length == 4 && "r".equals(parts[0]) && "mcr".equals(parts[3]);
    if (!isMca && !isMcr) {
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

    List<ChunkRecord> chunks = new ArrayList<ChunkRecord>();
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
      validateChunk(parsed, cx, cz, isMca);
      String nbtSha = NbtModel.sha256Hex(parsed.encode(true));
      schemas.observeChunk(parsed, isMca);
      chunks.add(new ChunkRecord(cx, cz, sectorOffset, sectorCount, true, compType, compLen,
          compSha, nbtSha, parsed));
    }
    Collections.sort(chunks, new Comparator<ChunkRecord>() {
      @Override
      public int compare(ChunkRecord a, ChunkRecord b) {
        return a.cx != b.cx ? Integer.compare(a.cx, b.cx) : Integer.compare(a.cz, b.cz);
      }
    });
    return new RegionReport(bytes.length, normalizedRawSha, chunks);
  }

  private static byte[] decompress(int compType, byte[] payload) throws IOException {
    if (compType == 1) {
      try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(payload))) {
        return NbtCodec.readAll(in);
      }
    }
    if (compType == 2) {
      try (InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(payload))) {
        return NbtCodec.readAll(in);
      }
    }
    throw new IOException("unsupported region compression type: " + compType);
  }

  private static void validateChunk(NbtModel.NamedTag root, int expectedCx, int expectedCz,
      boolean anvil) throws IOException {
    NbtModel.CompoundTag outer = (NbtModel.CompoundTag) root.value();
    NbtModel.Tag levelTag = outer.get("Level");
    if (!(levelTag instanceof NbtModel.CompoundTag)) {
      throw new IOException("chunk missing Level compound");
    }
    NbtModel.CompoundTag level = (NbtModel.CompoundTag) levelTag;
    NbtModel.Tag xTag = level.get("xPos");
    NbtModel.Tag zTag = level.get("zPos");
    if (!(xTag instanceof NbtModel.IntTag) || !(zTag instanceof NbtModel.IntTag)
        || ((NbtModel.IntTag) xTag).value() != expectedCx
        || ((NbtModel.IntTag) zTag).value() != expectedCz) {
      throw new IOException("chunk NBT coords do not match region slot "
          + expectedCx + "," + expectedCz);
    }
    if (anvil && !(level.get("Sections") instanceof NbtModel.ListTag)) {
      throw new IOException("Anvil chunk missing Level.Sections list at "
          + expectedCx + "," + expectedCz);
    }
  }
}
