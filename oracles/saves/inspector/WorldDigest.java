import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Walks a saved world tree (Beta 1.7.3 McRegion or Minecraft 1.2.5 Anvil) in sorted normalized
 * relative path order and renders the deterministic {@code saves-digest 1} report plus extracted
 * NBT schemas.
 */
final class WorldDigest {
  private WorldDigest() {
  }

  static final class FileRecord {
    private final String relPath;
    private final String category;
    private final long sizeBytes;
    private final String rawMode;
    private final String rawSha256;
    private final String nbtSha256;
    private final NbtModel.NamedTag nbt;
    private final RegionInspector.RegionReport region;

    FileRecord(String relPath, String category, long sizeBytes, String rawMode,
        String rawSha256, String nbtSha256, NbtModel.NamedTag nbt,
        RegionInspector.RegionReport region) {
      this.relPath = relPath;
      this.category = category;
      this.sizeBytes = sizeBytes;
      this.rawMode = rawMode;
      this.rawSha256 = rawSha256;
      this.nbtSha256 = nbtSha256;
      this.nbt = nbt;
      this.region = region;
    }

    String category() { return category; }
    long sizeBytes() { return sizeBytes; }
    String rawSha256() { return rawSha256; }
    String nbtSha256() { return nbtSha256; }
    NbtModel.NamedTag nbt() { return nbt; }
    RegionInspector.RegionReport region() { return region; }

    String digestLine() {
      return "file " + relPath
          + " category=" + category
          + " size=" + sizeBytes
          + " raw_mode=" + rawMode
          + " raw_sha256=" + rawSha256
          + " nbt_sha256=" + nbtSha256;
    }
  }

  static final class WorldSnapshot {
    private final String caseName;
    private final String savePath;
    private final List<String> dirs;
    private final Map<String, FileRecord> files;
    private final SchemaCollector schemas;
    private final String digestText;

    WorldSnapshot(String caseName, String savePath, List<String> dirs,
        Map<String, FileRecord> files, SchemaCollector schemas, String digestText) {
      this.caseName = caseName;
      this.savePath = savePath;
      this.dirs = dirs;
      this.files = files;
      this.schemas = schemas;
      this.digestText = digestText;
    }

    String caseName() { return caseName; }
    String savePath() { return savePath; }
    List<String> dirs() { return dirs; }
    Map<String, FileRecord> files() { return files; }
    SchemaCollector schemas() { return schemas; }
    String digestText() { return digestText; }
  }

  static WorldSnapshot inspect(String caseName, String savePath, Path worldDir,
      boolean observeDataSchemas) throws IOException {
    List<String> dirs = new ArrayList<String>();
    List<Path> filePaths = new ArrayList<Path>();
    collectTree(worldDir, worldDir, dirs, filePaths);
    Collections.sort(dirs);
    Collections.sort(filePaths, new Comparator<Path>() {
      @Override
      public int compare(Path a, Path b) {
        return normalizeRel(worldDir, a).compareTo(normalizeRel(worldDir, b));
      }
    });

    SchemaCollector schemas = new SchemaCollector(observeDataSchemas);
    Map<String, FileRecord> records = new TreeMap<String, FileRecord>();
    int totalChunks = 0;
    for (Path file : filePaths) {
      String rel = normalizeRel(worldDir, file);
      FileRecord record = inspectFile(rel, file, schemas);
      records.put(rel, record);
      if (record.region() != null) {
        totalChunks += record.region().chunks().size();
      }
    }

    List<String> lines = new ArrayList<String>();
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
    Path guardFile = worldDir.getParent() == null
        ? null : worldDir.getParent().resolve("guard.txt");
    if (guardFile != null && Files.isRegularFile(guardFile)) {
      String rawGuard = new String(Files.readAllBytes(guardFile), StandardCharsets.UTF_8);
      for (String entry : rawGuard.split("\n")) {
        String trimmed = entry.trim();
        if (!trimmed.isEmpty()) {
          lines.add("guard " + trimmed);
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
    if (rel.equals("level.dat") || rel.equals("level.dat_old") || rel.equals("level.dat_mcr")) {
      return inspectLevelDat(rel, file, schemas);
    }
    if (rel.startsWith("players/") && rel.endsWith(".dat")) {
      return inspectPlayerDat(rel, file, schemas);
    }
    if (isRegionPath(rel)) {
      RegionInspector.RegionReport report = RegionInspector.inspect(file, schemas);
      return new FileRecord(rel, "region", report.sizeBytes(), "normalized(region-timestamps)",
          report.normalizedRawSha256(), "-", null, report);
    }
    if (rel.startsWith("data/") && rel.endsWith(".dat")) {
      return inspectDataDat(rel, file, schemas);
    }
    throw new IOException("unexpected file in saved world tree: " + rel);
  }

  private static boolean isRegionPath(String rel) {
    boolean ext = rel.endsWith(".mcr") || rel.endsWith(".mca");
    return ext && (rel.startsWith("region/")
        || rel.startsWith("DIM-1/region/")
        || rel.startsWith("DIM1/region/"));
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
    if (!rel.equals("level.dat_mcr")) {
      schemas.observeLevel(normalized);
    }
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

  private static FileRecord inspectDataDat(String rel, Path file, SchemaCollector schemas)
      throws IOException {
    byte[] raw = Files.readAllBytes(file);
    byte[] uncompressed = NbtModel.isGzip(raw) ? NbtModel.gunzip(raw) : raw;
    NbtModel.NamedTag parsed = NbtModel.parseAndVerify(uncompressed);
    String rawSha = NbtModel.sha256Hex(raw);
    String nbtSha = NbtModel.sha256Hex(parsed.encode(true));
    schemas.observeData(rel, parsed);
    return new FileRecord(rel, "data", raw.length, "exact", rawSha, nbtSha, parsed, null);
  }

  private static void collectTree(Path root, Path current, List<String> dirs, List<Path> files)
      throws IOException {
    List<Path> children;
    try (Stream<Path> stream = Files.list(current)) {
      children = stream.sorted().collect(Collectors.toList());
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
