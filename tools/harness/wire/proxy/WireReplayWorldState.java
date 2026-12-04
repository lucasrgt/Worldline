import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Computes a deterministic canonical summary and SHA-256 digest of a stopped Beta 1.7.3 wire
 * server's saved world ({@code level.dat}, {@code players/*.dat}, Overworld and Nether McRegion
 * chunks) using the saves oracle's {@link NbtModel} and {@link RegionInspector}. Strips only
 * wall-clock {@code LastPlayed} and {@code SizeOnDisk} from {@code level.dat}.
 */
final class WireReplayWorldState {
  private WireReplayWorldState() {
  }

  static String snapshot(Path worldDir) throws Exception {
    StringBuilder sb = new StringBuilder();
    sb.append("wire-replay-world-state 1\n");
    appendLevel(sb, worldDir.resolve("level.dat"));
    appendPlayers(sb, worldDir.resolve("players"));
    appendDimension(sb, "overworld", worldDir.resolve("region"));
    appendDimension(sb, "nether", worldDir.resolve("DIM-1/region"));
    return sb.toString();
  }

  private static void appendLevel(StringBuilder sb, Path levelDat) throws Exception {
    NbtModel.NamedTag root = NbtModel.parseAndVerify(NbtModel.gunzip(Files.readAllBytes(levelDat)));
    NbtModel.CompoundTag top = (NbtModel.CompoundTag) root.value();
    NbtModel.CompoundTag data = (NbtModel.CompoundTag) top.get("Data");
    LinkedHashMap<String, NbtModel.Tag> clean = new LinkedHashMap<>();
    for (Map.Entry<String, NbtModel.Tag> entry : data.entries().entrySet()) {
      String k = entry.getKey();
      if ("LastPlayed".equals(k) || "SizeOnDisk".equals(k)) continue;
      clean.put(k, entry.getValue());
    }
    LinkedHashMap<String, NbtModel.Tag> cleanRoot = new LinkedHashMap<>();
    cleanRoot.put("Data", new NbtModel.CompoundTag(clean));
    byte[] canonical = new NbtModel.NamedTag(root.name(), new NbtModel.CompoundTag(cleanRoot))
        .encode(true);
    sb.append("level seed=").append(longTag(data, "RandomSeed"))
        .append(" time=").append(longTag(data, "Time"))
        .append(" spawn=").append(intTag(data, "SpawnX")).append(',')
        .append(intTag(data, "SpawnY")).append(',').append(intTag(data, "SpawnZ"))
        .append(" raining=").append(byteTag(data, "raining"))
        .append(" rainTime=").append(intTag(data, "rainTime"))
        .append(" thundering=").append(byteTag(data, "thundering"))
        .append(" thunderTime=").append(intTag(data, "thunderTime"))
        .append(" nbt_sha256=").append(HexDigest.sha256Hex(canonical)).append('\n');
  }

  private static void appendPlayers(StringBuilder sb, Path playersDir) throws Exception {
    List<Path> files = new ArrayList<>();
    if (Files.isDirectory(playersDir)) {
      try (Stream<Path> s = Files.list(playersDir)) {
        s.filter(p -> p.getFileName().toString().endsWith(".dat"))
            .sorted(Comparator.comparing(p -> p.getFileName().toString()))
            .forEach(files::add);
      }
    }
    sb.append("players ").append(files.size()).append('\n');
    for (Path file : files) {
      NbtModel.NamedTag root = NbtModel.parseAndVerify(NbtModel.gunzip(Files.readAllBytes(file)));
      NbtModel.CompoundTag player = (NbtModel.CompoundTag) root.value();
      byte[] canonical = root.encode(true);
      NbtModel.ListTag pos = (NbtModel.ListTag) player.get("Pos");
      NbtModel.ListTag inv = (NbtModel.ListTag) player.get("Inventory");
      String name = file.getFileName().toString();
      name = name.substring(0, name.length() - 4);
      sb.append("player ").append(name)
          .append(" dim=").append(intTag(player, "Dimension"))
          .append(" health=").append(shortTag(player, "Health"))
          .append(" pos=").append(doubleList(pos))
          .append(" inv=").append(inv == null ? 0 : inv.elements().size())
          .append(" nbt_sha256=").append(HexDigest.sha256Hex(canonical)).append('\n');
    }
  }

  private static void appendDimension(StringBuilder sb, String dimName, Path regionDir)
      throws Exception {
    Map<String, RegionInspector.ChunkRecord> chunks = new TreeMap<>();
    if (Files.isDirectory(regionDir)) {
      List<Path> regions;
      try (Stream<Path> s = Files.list(regionDir)) {
        regions = s.filter(p -> p.getFileName().toString().endsWith(".mcr"))
            .sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
      }
      for (Path region : regions) {
        RegionInspector.RegionReport rep = RegionInspector.inspect(region, new SchemaCollector());
        for (RegionInspector.ChunkRecord c : rep.chunks()) {
          String key = String.format("%06d,%06d", c.cx() + 500000, c.cz() + 500000);
          chunks.put(key, c);
        }
      }
    }
    StringBuilder allLines = new StringBuilder();
    StringBuilder activeLines = new StringBuilder();
    int entities = 0;
    int tiles = 0;
    for (RegionInspector.ChunkRecord c : chunks.values()) {
      NbtModel.CompoundTag root = (NbtModel.CompoundTag) c.nbt().value();
      NbtModel.CompoundTag level = (NbtModel.CompoundTag) root.get("Level");
      NbtModel.ListTag entList = (NbtModel.ListTag) level.get("Entities");
      NbtModel.ListTag tileList = (NbtModel.ListTag) level.get("TileEntities");
      int ec = entList == null ? 0 : entList.elements().size();
      int tc = tileList == null ? 0 : tileList.elements().size();
      entities += ec;
      tiles += tc;
      String row = "chunk " + dimName + ' ' + c.cx() + ' ' + c.cz() + " entities=" + ec
          + " tiles=" + tc + " nbt_sha256=" + c.nbtSha256() + '\n';
      allLines.append(row);
      if (ec > 0 || tc > 0 || (Math.abs(c.cx()) <= 3 && Math.abs(c.cz()) <= 3)) {
        activeLines.append(row);
      }
    }
    String dimSha = HexDigest.sha256Hex(allLines.toString().getBytes(StandardCharsets.UTF_8));
    sb.append("dimension ").append(dimName).append(" chunks=").append(chunks.size())
        .append(" entities=").append(entities).append(" tiles=").append(tiles)
        .append(" chunks_sha256=").append(dimSha).append('\n');
    sb.append(activeLines);
  }

  private static String doubleList(NbtModel.ListTag list) {
    if (list == null || list.elements().size() != 3) return "none";
    double x = Double.longBitsToDouble(((NbtModel.DoubleTag) list.elements().get(0)).rawBits());
    double y = Double.longBitsToDouble(((NbtModel.DoubleTag) list.elements().get(1)).rawBits());
    double z = Double.longBitsToDouble(((NbtModel.DoubleTag) list.elements().get(2)).rawBits());
    return x + "," + y + "," + z;
  }

  private static long longTag(NbtModel.CompoundTag c, String k) {
    return ((NbtModel.LongTag) c.get(k)).value();
  }

  private static int intTag(NbtModel.CompoundTag c, String k) {
    return ((NbtModel.IntTag) c.get(k)).value();
  }

  private static short shortTag(NbtModel.CompoundTag c, String k) {
    return ((NbtModel.ShortTag) c.get(k)).value();
  }

  private static byte byteTag(NbtModel.CompoundTag c, String k) {
    return ((NbtModel.ByteTag) c.get(k)).value();
  }
}
