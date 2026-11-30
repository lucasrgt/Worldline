import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Collects value-free NBT schemas (key paths + exact NBT tag types only) across level.dat,
 * player.dat, chunk NBT (Level.*), every TileEntity id, and every Entity id observed.
 */
final class SchemaCollector {
  private final Map<String, TargetSchema> targets = new TreeMap<>();

  void observeLevel(NbtModel.NamedTag root) {
    observeCompound("level.dat", (NbtModel.CompoundTag) root.value(), false);
  }

  void observePlayer(NbtModel.NamedTag root) {
    observeCompound("player.dat", (NbtModel.CompoundTag) root.value(), false);
  }

  void observeChunk(NbtModel.NamedTag root) {
    NbtModel.CompoundTag outer = (NbtModel.CompoundTag) root.value();
    observeCompound("chunk", outer, true);
    if (!(outer.get("Level") instanceof NbtModel.CompoundTag level)) {
      return;
    }
    if (level.get("TileEntities") instanceof NbtModel.ListTag tileList) {
      for (NbtModel.Tag item : tileList.elements()) {
        if (item instanceof NbtModel.CompoundTag tile) {
          String id = tile.stringValue("id");
          if (id != null && !id.isEmpty()) {
            observeCompound("tile-" + id, tile, false);
          }
        }
      }
    }
    if (level.get("Entities") instanceof NbtModel.ListTag entityList) {
      for (NbtModel.Tag item : entityList.elements()) {
        if (item instanceof NbtModel.CompoundTag entity) {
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
      TargetSchema dest = targets.computeIfAbsent(entry.getKey(), ignored -> new TargetSchema());
      dest.mergeFrom(entry.getValue());
    }
  }

  Map<String, String> renderAll() {
    Map<String, String> files = new TreeMap<>();
    for (Map.Entry<String, TargetSchema> entry : targets.entrySet()) {
      files.put(entry.getKey() + ".schema", entry.getValue().render(entry.getKey()));
    }
    return files;
  }

  private void observeCompound(String targetName, NbtModel.CompoundTag root, boolean chunkRoot) {
    TargetSchema target = targets.computeIfAbsent(targetName, ignored -> new TargetSchema());
    target.instances++;
    Set<String> seenInInstance = new TreeSet<>();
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
      if (tag instanceof NbtModel.ListTag list) {
        recordList(path, list, chunkRoot, target, seen);
      } else {
        target.recordType(path, NbtModel.tagTypeName(tag.type()));
        seen.add(path);
        if (tag instanceof NbtModel.CompoundTag nested) {
          walkCompound(nested, path, chunkRoot, target, seen);
        }
      }
    }
  }

  private static void recordList(String path, NbtModel.ListTag list, boolean chunkRoot,
      TargetSchema target, Set<String> seen) {
    FieldInfo info = target.fields.computeIfAbsent(path, ignored -> new FieldInfo());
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
        if (elem instanceof NbtModel.CompoundTag nested) {
          walkCompound(nested, path + "[]", false, target, seen);
        }
      }
    }
  }

  private static final class FieldInfo {
    final Set<String> types = new TreeSet<>();
    final Set<String> emptyListElemTypes = new TreeSet<>();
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
    final Map<String, FieldInfo> fields = new TreeMap<>();

    void recordType(String path, String type) {
      fields.computeIfAbsent(path, ignored -> new FieldInfo()).types.add(type);
    }

    void mergeFrom(TargetSchema other) {
      instances += other.instances;
      for (Map.Entry<String, FieldInfo> entry : other.fields.entrySet()) {
        fields.computeIfAbsent(entry.getKey(), ignored -> new FieldInfo())
            .mergeFrom(entry.getValue());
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
