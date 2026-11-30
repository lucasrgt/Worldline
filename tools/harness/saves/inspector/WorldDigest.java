import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Walks a saved Beta 1.7.3 world tree in sorted normalized relative path order and renders the
 * deterministic {@code saves-digest 1} report plus extracted NBT schemas.
 */
final class WorldDigest {
  private WorldDigest() {
  }

  record FileRecord(String relPath, String category, long sizeBytes, String rawMode,
      String rawSha256, String nbtSha256, NbtModel.NamedTag nbt,
      RegionInspector.RegionReport region) {
    String digestLine() {
      return "file " + relPath
          + " category=" + category
          + " size=" + sizeBytes
          + " raw_mode=" + rawMode
          + " raw_sha256=" + rawSha256
          + " nbt_sha256=" + nbtSha256;
    }
  }

  record WorldSnapshot(String caseName, String savePath, List<String> dirs,
      Map<String, FileRecord> files, SchemaCollector schemas, String digestText) {
  }

  static WorldSnapshot inspect(String caseName, String savePath, Path worldDir)
      throws IOException {
    List<String> dirs = new ArrayList<>();
    List<Path> filePaths = new ArrayList<>();
    collectTree(worldDir, worldDir, dirs, filePaths);
    dirs.sort(String::compareTo);
    filePaths.sort((a, b) -> normalizeRel(worldDir, a).compareTo(normalizeRel(worldDir, b)));

    SchemaCollector schemas = new SchemaCollector();
    Map<String, FileRecord> records = new TreeMap<>();
    int totalChunks = 0;
    for (Path file : filePaths) {
      String rel = normalizeRel(worldDir, file);
      FileRecord record = inspectFile(rel, file, schemas);
      records.put(rel, record);
      if (record.region() != null) {
        totalChunks += record.region().chunks().size();
      }
    }

    List<String> lines = new ArrayList<>();
    lines.add("saves-digest 1");
    lines.add("case " + caseName);
    lines.add("save-path=" + savePath);
    lines.add("dirs " + dirs.size());
    lines.add("files " + records.size());
    lines.add("chunks " + totalChunks);
    for (String dir : dirs) {
      lines.add("dir " + dir);
    }
    for (FileRecord record : records.values()) {
      lines.add(record.digestLine());
      if (record.region() != null) {
        for (RegionInspector.ChunkRecord chunk : record.region().chunks()) {
          lines.add(chunk.digestLine());
        }
      }
    }
    lines.add("end " + (lines.size() + 1));
    String text = String.join("\n", lines) + "\n";
    return new WorldSnapshot(caseName, savePath, dirs, records, schemas, text);
  }

  private static FileRecord inspectFile(String rel, Path file, SchemaCollector schemas)
      throws IOException {
    if (rel.equals("session.lock")) {
      return inspectSessionLock(rel, file);
    }
    if (rel.equals("level.dat") || rel.equals("level.dat_old")) {
      return inspectLevelDat(rel, file, schemas);
    }
    if (rel.startsWith("players/") && rel.endsWith(".dat")) {
      return inspectPlayerDat(rel, file, schemas);
    }
    if (rel.endsWith(".mcr") && (rel.startsWith("region/") || rel.startsWith("DIM-1/region/"))) {
      RegionInspector.RegionReport report = RegionInspector.inspect(file, schemas);
      return new FileRecord(rel, "region", report.sizeBytes(), "normalized(region-timestamps)",
          report.normalizedRawSha256(), "-", null, report);
    }
    if (rel.startsWith("data/") && rel.endsWith(".dat")) {
      return inspectDataDat(rel, file);
    }
    throw new IOException("unexpected file in saved world tree: " + rel);
  }

  private static FileRecord inspectSessionLock(String rel, Path file) throws IOException {
    byte[] raw = Files.readAllBytes(file);
    if (raw.length != 8) {
      throw new IOException("session.lock must be 8 bytes, got " + raw.length);
    }
    long timestamp = ByteBuffer.wrap(raw).getLong();
    if (timestamp <= 0L) {
      throw new IOException("session.lock must contain a positive timestamp, got " + timestamp);
    }
    String normSha = NbtModel.sha256Hex(new byte[8]);
    return new FileRecord(rel, "session.lock", 8L, "normalized(session.lock)", normSha, "-",
        null, null);
  }

  private static FileRecord inspectLevelDat(String rel, Path file, SchemaCollector schemas)
      throws IOException {
    byte[] raw = Files.readAllBytes(file);
    byte[] uncompressed = NbtModel.gunzip(raw);
    NbtModel.NamedTag parsed = NbtModel.parseAndVerify(uncompressed);
    NbtModel.NamedTag normalized = NbtModel.normalizeLevelDat(parsed);
    byte[] normalizedGzip = NbtModel.gzip(normalized.encode(false));
    String rawNormSha = NbtModel.sha256Hex(normalizedGzip);
    String nbtSha = NbtModel.sha256Hex(normalized.encode(true));
    schemas.observeLevel(normalized);
    return new FileRecord(rel, "level.dat", normalizedGzip.length,
        "normalized(Data.LastPlayed)", rawNormSha, nbtSha, normalized, null);
  }

  private static FileRecord inspectPlayerDat(String rel, Path file, SchemaCollector schemas)
      throws IOException {
    byte[] raw = Files.readAllBytes(file);
    byte[] uncompressed = NbtModel.gunzip(raw);
    NbtModel.NamedTag parsed = NbtModel.parseAndVerify(uncompressed);
    String rawSha = NbtModel.sha256Hex(raw);
    String nbtSha = NbtModel.sha256Hex(parsed.encode(true));
    schemas.observePlayer(parsed);
    return new FileRecord(rel, "player.dat", raw.length, "exact", rawSha, nbtSha, parsed, null);
  }

  private static FileRecord inspectDataDat(String rel, Path file) throws IOException {
    byte[] raw = Files.readAllBytes(file);
    byte[] uncompressed = NbtModel.isGzip(raw) ? NbtModel.gunzip(raw) : raw;
    NbtModel.NamedTag parsed = NbtModel.parseAndVerify(uncompressed);
    String rawSha = NbtModel.sha256Hex(raw);
    String nbtSha = NbtModel.sha256Hex(parsed.encode(true));
    return new FileRecord(rel, "data", raw.length, "exact", rawSha, nbtSha, parsed, null);
  }

  private static void collectTree(Path root, Path current, List<String> dirs, List<Path> files)
      throws IOException {
    List<Path> children;
    try (Stream<Path> stream = Files.list(current)) {
      children = stream.sorted().toList();
    }
    for (Path child : children) {
      if (Files.isDirectory(child)) {
        dirs.add(normalizeRel(root, child));
        collectTree(root, child, dirs, files);
      } else if (Files.isRegularFile(child)) {
        files.add(child);
      }
    }
  }

  private static String normalizeRel(Path root, Path path) {
    return root.relativize(path).toString().replace('\\', '/');
  }
}
