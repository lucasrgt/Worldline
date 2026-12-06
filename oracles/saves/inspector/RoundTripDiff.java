import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Computes a deterministic field-level round-trip stability report comparing Case 2
 * (scripted-world) against Case 3 (roundtrip-reload) across files, regions, chunks, and NBT tags.
 */
final class RoundTripDiff {
  private RoundTripDiff() {
  }

  static String compare(WorldDigest.WorldSnapshot before, WorldDigest.WorldSnapshot after)
      throws IOException {
    List<String> lines = new ArrayList<String>();
    lines.add("saves-roundtrip-diff 1");
    lines.add("before " + before.caseName() + " save-path=" + before.savePath());
    lines.add("after " + after.caseName() + " save-path=" + after.savePath());

    Set<String> allPaths = new TreeSet<String>();
    allPaths.addAll(before.files().keySet());
    allPaths.addAll(after.files().keySet());

    int unchangedFiles = 0;
    int changedFiles = 0;
    for (String rel : allPaths) {
      WorldDigest.FileRecord a = before.files().get(rel);
      WorldDigest.FileRecord b = after.files().get(rel);
      if (a == null) {
        lines.add("file-added " + rel);
        changedFiles++;
        continue;
      }
      if (b == null) {
        lines.add("file-removed " + rel);
        changedFiles++;
        continue;
      }
      boolean sameRaw = a.rawSha256().equals(b.rawSha256());
      boolean sameNbt = a.nbtSha256().equals(b.nbtSha256());
      if (sameRaw && sameNbt && a.sizeBytes() == b.sizeBytes()) {
        unchangedFiles++;
        lines.add("file-identical " + rel + " category=" + a.category());
        continue;
      }
      changedFiles++;
      if (a.region() != null && b.region() != null) {
        boolean allChunksSameNbt = allRegionChunksSameNbt(a.region(), b.region());
        lines.add("file-diff " + rel + " category=" + a.category()
            + " size=" + a.sizeBytes() + "->" + b.sizeBytes()
            + " raw_same=" + sameRaw + " chunks_nbt_same=" + allChunksSameNbt);
        diffRegions(a.region(), b.region(), lines);
      } else {
        lines.add("file-diff " + rel + " category=" + a.category()
            + " size=" + a.sizeBytes() + "->" + b.sizeBytes()
            + " raw_same=" + sameRaw + " nbt_same=" + sameNbt);
        if (a.nbt() != null && b.nbt() != null) {
          diffTags("", a.nbt().value(), b.nbt().value(), lines);
        }
      }
    }
    lines.add("summary unchanged_files=" + unchangedFiles + " changed_files=" + changedFiles);
    return String.join("\n", lines) + "\n";
  }

  private static boolean allRegionChunksSameNbt(RegionInspector.RegionReport before,
      RegionInspector.RegionReport after) {
    if (before.chunks().size() != after.chunks().size()) {
      return false;
    }
    for (int index = 0; index < before.chunks().size(); index++) {
      RegionInspector.ChunkRecord a = before.chunks().get(index);
      RegionInspector.ChunkRecord b = after.chunks().get(index);
      if (a.cx() != b.cx() || a.cz() != b.cz() || !a.nbtSha256().equals(b.nbtSha256())) {
        return false;
      }
    }
    return true;
  }

  private static void diffRegions(RegionInspector.RegionReport before,
      RegionInspector.RegionReport after, List<String> lines) {
    Map<String, RegionInspector.ChunkRecord> mapA =
        new TreeMap<String, RegionInspector.ChunkRecord>();
    Map<String, RegionInspector.ChunkRecord> mapB =
        new TreeMap<String, RegionInspector.ChunkRecord>();
    for (RegionInspector.ChunkRecord c : before.chunks()) {
      mapA.put(c.cx() + "," + c.cz(), c);
    }
    for (RegionInspector.ChunkRecord c : after.chunks()) {
      mapB.put(c.cx() + "," + c.cz(), c);
    }
    Set<String> keys = new TreeSet<String>();
    keys.addAll(mapA.keySet());
    keys.addAll(mapB.keySet());
    for (String key : keys) {
      RegionInspector.ChunkRecord a = mapA.get(key);
      RegionInspector.ChunkRecord b = mapB.get(key);
      if (a == null || b == null) {
        lines.add("  chunk-presence " + key + " before=" + (a != null) + " after=" + (b != null));
        continue;
      }
      boolean sameSector = a.sectorOffset() == b.sectorOffset()
          && a.sectorCount() == b.sectorCount();
      boolean sameComp = a.compSha256().equals(b.compSha256());
      boolean sameNbt = a.nbtSha256().equals(b.nbtSha256());
      if (sameSector && sameComp && sameNbt) {
        continue;
      }
      lines.add("  chunk-diff " + a.cx() + " " + a.cz()
          + " sector=" + a.sectorOffset() + "+" + a.sectorCount()
          + "->" + b.sectorOffset() + "+" + b.sectorCount()
          + " comp_len=" + a.compLength() + "->" + b.compLength()
          + " comp_same=" + sameComp + " nbt_same=" + sameNbt);
      if (!sameNbt) {
        diffTags("  ", a.nbt().value(), b.nbt().value(), lines);
      }
    }
  }

  private static void diffTags(String indent, NbtModel.Tag a, NbtModel.Tag b, List<String> lines) {
    diffTagsAt(indent, "", a, b, lines);
  }

  private static void diffTagsAt(String indent, String path, NbtModel.Tag a, NbtModel.Tag b,
      List<String> lines) {
    if (a.type() != b.type()) {
      lines.add(indent + "  tag-type-diff " + path + " "
          + NbtModel.tagTypeName(a.type()) + "->" + NbtModel.tagTypeName(b.type()));
      return;
    }
    if (a instanceof NbtModel.CompoundTag && b instanceof NbtModel.CompoundTag) {
      NbtModel.CompoundTag ca = (NbtModel.CompoundTag) a;
      NbtModel.CompoundTag cb = (NbtModel.CompoundTag) b;
      Set<String> keys = new TreeSet<String>();
      keys.addAll(ca.entries().keySet());
      keys.addAll(cb.entries().keySet());
      for (String key : keys) {
        String child = path.isEmpty() ? key : path + "." + key;
        NbtModel.Tag va = ca.get(key);
        NbtModel.Tag vb = cb.get(key);
        if (va == null) {
          lines.add(indent + "  tag-added " + child + " " + NbtModel.tagTypeName(vb.type()));
        } else if (vb == null) {
          lines.add(indent + "  tag-removed " + child + " " + NbtModel.tagTypeName(va.type()));
        } else {
          diffTagsAt(indent, child, va, vb, lines);
        }
      }
      return;
    }
    if (a instanceof NbtModel.ListTag && b instanceof NbtModel.ListTag) {
      NbtModel.ListTag la = (NbtModel.ListTag) a;
      NbtModel.ListTag lb = (NbtModel.ListTag) b;
      if (la.elementType() != lb.elementType() || la.elements().size() != lb.elements().size()) {
        lines.add(indent + "  list-diff " + path
            + " elem=" + NbtModel.tagTypeName(la.elementType())
            + "->" + NbtModel.tagTypeName(lb.elementType())
            + " len=" + la.elements().size() + "->" + lb.elements().size());
        return;
      }
      for (int index = 0; index < la.elements().size(); index++) {
        diffTagsAt(indent, path + "[" + index + "]", la.elements().get(index),
            lb.elements().get(index), lines);
      }
      return;
    }
    if (!a.equals(b)) {
      lines.add(indent + "  tag-value-diff " + path + " " + NbtModel.tagTypeName(a.type())
          + " " + summarize(a) + " -> " + summarize(b));
    }
  }

  private static String summarize(NbtModel.Tag tag) {
    if (tag instanceof NbtModel.ByteArrayTag) {
      byte[] v = ((NbtModel.ByteArrayTag) tag).value();
      return "bytes(" + v.length + "," + NbtModel.sha256Hex(v).substring(0, 12) + ")";
    }
    if (tag instanceof NbtModel.IntArrayTag) {
      int[] v = ((NbtModel.IntArrayTag) tag).value();
      ByteBuffer buf = ByteBuffer.allocate(v.length * 4);
      for (int x : v) {
        buf.putInt(x);
      }
      return "ints(" + v.length + "," + NbtModel.sha256Hex(buf.array()).substring(0, 12) + ")";
    }
    if (tag instanceof NbtModel.StringTag) {
      return "\"" + ((NbtModel.StringTag) tag).value() + "\"";
    }
    if (tag instanceof NbtModel.FloatTag) {
      int bits = ((NbtModel.FloatTag) tag).rawBits();
      return Float.intBitsToFloat(bits) + "(0x" + Integer.toHexString(bits) + ")";
    }
    if (tag instanceof NbtModel.DoubleTag) {
      long bits = ((NbtModel.DoubleTag) tag).rawBits();
      return Double.longBitsToDouble(bits) + "(0x" + Long.toHexString(bits) + ")";
    }
    if (tag instanceof NbtModel.ByteTag) {
      return Byte.toString(((NbtModel.ByteTag) tag).value());
    }
    if (tag instanceof NbtModel.ShortTag) {
      return Short.toString(((NbtModel.ShortTag) tag).value());
    }
    if (tag instanceof NbtModel.IntTag) {
      return Integer.toString(((NbtModel.IntTag) tag).value());
    }
    if (tag instanceof NbtModel.LongTag) {
      return Long.toString(((NbtModel.LongTag) tag).value());
    }
    return tag.toString();
  }
}
