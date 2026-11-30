import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Collects value-free NBT schemas (key paths + exact NBT tag types only) across level.dat,
 * player.dat, chunk NBT (Level.*), data/*.dat (1.2.5), every TileEntity id, and every Entity id.
 */
final class SchemaCollector {
  private final boolean anvilMode;
  private final Map<String, TargetSchema> targets = new TreeMap<String, TargetSchema>();

  SchemaCollector() {
    this(false);
  }

  SchemaCollector(boolean anvilMode) {
    this.anvilMode = anvilMode;
  }

  void observeLevel(NbtModel.NamedTag root) {
    observeCompound("level.dat", (NbtModel.CompoundTag) root.value(), false);
  }

  void observePlayer(NbtModel.NamedTag root) {
    observeCompound("player.dat", (NbtModel.CompoundTag) root.value(), false);
  }

  void observeData(String relPath, NbtModel.NamedTag root) {
    if (!anvilMode) {
      return;
    }
    String name = relPath.substring("data/".length(), relPath.length() - ".dat".length());
    String target = name.startsWith("map_") ? "data-map" : "data-" + name;
    observeCompound(target, (NbtModel.CompoundTag) root.value(), false);
  }

  void observeChunk(NbtModel.NamedTag root, boolean isMca) {
    if (anvilMode && !isMca) {
      return;
    }
    NbtModel.CompoundTag outer = (NbtModel.CompoundTag) root.value();
    observeCompound("chunk", outer, true);
    NbtModel.Tag levelTag = outer.get("Level");
    if (!(levelTag instanceof NbtModel.CompoundTag)) {
      return;
    }
    NbtModel.CompoundTag level = (NbtModel.CompoundTag) levelTag;
    NbtModel.Tag tileTag = level.get("TileEntities");
    if (tileTag instanceof NbtModel.ListTag) {
      for (NbtModel.Tag item : ((NbtModel.ListTag) tileTag).elements()) {
        if (item instanceof NbtModel.CompoundTag) {
          NbtModel.CompoundTag tile = (NbtModel.CompoundTag) item;
          String id = tile.stringValue("id");
          if (id != null && !id.isEmpty()) {
            observeCompound("tile-" + id, tile, false);
          }
        }
      }
    }
    NbtModel.Tag entTag = level.get("Entities");
    if (entTag instanceof NbtModel.ListTag) {
      for (NbtModel.Tag item : ((NbtModel.ListTag) entTag).elements()) {
        if (item instanceof NbtModel.CompoundTag) {
          NbtModel.CompoundTag entity = (NbtModel.CompoundTag) item;
          String id = entity.stringValue("id");
          if (id != null && !id.isEmpty()) {
            observeCompound("entity-" + id, entity, false);
          }
        }
      }
    }
  }

  void mergeFrom(SchemaCollector other) {
    for (Map.Entry<String, TargetSchema> entry : other.targets.entrySet()) {
      TargetSchema dest = targets.get(entry.getKey());
      if (dest == null) {
        dest = new TargetSchema();
        targets.put(entry.getKey(), dest);
      }
      dest.mergeFrom(entry.getValue());
    }
  }

  Map<String, String> renderAll() {
    Map<String, String> files = new TreeMap<String, String>();
    for (Map.Entry<String, TargetSchema> entry : targets.entrySet()) {
      files.put(entry.getKey() + ".schema", entry.getValue().render(entry.getKey()));
    }
    return files;
  }

  private void observeCompound(String targetName, NbtModel.CompoundTag root, boolean chunkRoot) {
    TargetSchema target = targets.get(targetName);
    if (target == null) {
      target = new TargetSchema();
      targets.put(targetName, target);
    }
    target.instances++;
    Set<String> seenInInstance = new TreeSet<String>();
    walkCompound(root, "", chunkRoot, target, seenInInstance);
    for (String path : seenInInstance) {
      target.fields.get(path).seenCount++;
    }
  }

  private static void walkCompound(NbtModel.CompoundTag compound, String prefix,
      boolean chunkRoot, TargetSchema target, Set<String> seen) {
    for (Map.Entry<String, NbtModel.Tag> entry : compound.entries().entrySet()) {
      String path = prefix.isEmpty() ? entry.getKey() : prefix + "." + entry.getKey();
      NbtModel.Tag tag = entry.getValue();
      if (tag instanceof NbtModel.ListTag) {
        recordList(path, (NbtModel.ListTag) tag, chunkRoot, target, seen);
      } else {
        target.recordType(path, NbtModel.tagTypeName(tag.type()));
        seen.add(path);
        if (tag instanceof NbtModel.CompoundTag) {
          walkCompound((NbtModel.CompoundTag) tag, path, chunkRoot, target, seen);
        }
      }
    }
  }

  private static void recordList(String path, NbtModel.ListTag list, boolean chunkRoot,
      TargetSchema target, Set<String> seen) {
    FieldInfo info = target.field(path);
    seen.add(path);
    if (list.elements().isEmpty()) {
      info.emptyListElemTypes.add(NbtModel.tagTypeName(list.elementType()));
      return;
    }
    info.types.add("TAG_List<" + NbtModel.tagTypeName(list.elementType()) + ">");
    if (chunkRoot && (path.equals("Level.Entities") || path.equals("Level.TileEntities"))) {
      return;
    }
    if (list.elementType() == NbtModel.TAG_COMPOUND) {
      for (NbtModel.Tag elem : list.elements()) {
        if (elem instanceof NbtModel.CompoundTag) {
          walkCompound((NbtModel.CompoundTag) elem, path + "[]", false, target, seen);
        }
      }
    }
  }

  private static final class FieldInfo {
    final Set<String> types = new TreeSet<String>();
    final Set<String> emptyListElemTypes = new TreeSet<String>();
    int seenCount;

    void mergeFrom(FieldInfo other) {
      types.addAll(other.types);
      emptyListElemTypes.addAll(other.emptyListElemTypes);
      seenCount += other.seenCount;
    }

    String format(int instances) {
      StringBuilder out = new StringBuilder();
      if (types.isEmpty()) {
        out.append("TAG_List<empty:").append(String.join("|", emptyListElemTypes)).append('>');
      } else {
        out.append(String.join("|", types));
        if (!emptyListElemTypes.isEmpty()) {
          out.append(" (empty:").append(String.join("|", emptyListElemTypes)).append(')');
        }
      }
      if (seenCount < instances) {
        out.append(" (optional)");
      }
      return out.toString();
    }
  }

  private static final class TargetSchema {
    int instances;
    final Map<String, FieldInfo> fields = new TreeMap<String, FieldInfo>();

    FieldInfo field(String path) {
      FieldInfo info = fields.get(path);
      if (info == null) {
        info = new FieldInfo();
        fields.put(path, info);
      }
      return info;
    }

    void recordType(String path, String type) {
      field(path).types.add(type);
    }

    void mergeFrom(TargetSchema other) {
      instances += other.instances;
      for (Map.Entry<String, FieldInfo> entry : other.fields.entrySet()) {
        field(entry.getKey()).mergeFrom(entry.getValue());
      }
    }

    String render(String targetName) {
      StringBuilder out = new StringBuilder();
      out.append("# saves-schema 1\n");
      out.append("# target: ").append(targetName).append('\n');
      for (Map.Entry<String, FieldInfo> entry : fields.entrySet()) {
        out.append(entry.getKey()).append(' ')
            .append(entry.getValue().format(instances)).append('\n');
      }
      return out.toString();
    }
  }
}
