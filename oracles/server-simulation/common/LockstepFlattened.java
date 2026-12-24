import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The vanilla arrays of a chunk whose loader keeps its blocks elsewhere (StationAPI's flattened chunks
 * leave the vanilla arrays null). Every value comes from the chunk's own getters; a 16-block section is
 * read again only when the raw storage behind it changed since the last read, compared in full.
 * A chunk with an id above 255 gets the 65536-byte id array (low bytes, then high bytes).
 */
final class LockstepFlattened {
  /** One getter of the chunk: block id, metadata, saved sky light or saved block light. */
  interface Cell {
    int get(int x, int y, int z);
  }

  private static final int IDS = 0, META = 1, SKY = 2, LIGHT = 3, SECTIONS = 8, KEPT = 64;
  private static final Object NONE = new Object();
  private final Map<Object, Cache> caches = new IdentityHashMap<>();
  private int swept;
  private static Field sections, containerData, containerPalette, containerStorage;
  private static Field[] nibbles;
  private static Method container, storageLongs, paletteSize, paletteGet;

  private static final class Cache {
    final byte[] blocks = new byte[65536];
    final byte[][] arrays = {null, new byte[16384], new byte[16384], new byte[16384]};
    final Object[][] raw = new Object[SECTIONS][];
    int generation;
  }

  /** The chunk's {ids, metadata, sky light, block light}, valid until the next generation is read. */
  byte[][] read(Object chunk, int generation, Cell id, Cell meta, Cell sky, Cell light) {
    Cache cache = caches.get(chunk);
    if (cache != null && cache.generation == generation)
      return cache.arrays;
    if (cache == null)
      caches.put(chunk, cache = new Cache());
    cache.generation = generation;
    try {
      Object[] parts = (Object[]) sectionsOf(chunk);
      boolean ids = false;
      for (int part = 0; part < SECTIONS; part++) {
        Object[] raw = raw(part < parts.length ? parts[part] : null), before = cache.raw[part];
        if (changed(before, raw, 0, 4)) {
          ids(cache.blocks, id, part << 4);
          ids = true;
        }
        if (changed(before, raw, 4, 5))
          nibbles(cache.arrays[META], meta, part << 4);
        if (changed(before, raw, 5, 6))
          nibbles(cache.arrays[SKY], sky, part << 4);
        if (changed(before, raw, 6, 7))
          nibbles(cache.arrays[LIGHT], light, part << 4);
        cache.raw[part] = raw;
      }
      if (ids)
        cache.arrays[IDS] = exposed(cache.blocks);
      return cache.arrays;
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("flattened chunk storage is unreachable", error);
    }
  }

  /** Forgets, now and then, the chunks not read for a while: unloaded ones, not another dimension's. */
  void sweep(int generation) {
    if (generation - swept < KEPT)
      return;
    swept = generation;
    caches.values().removeIf(cache -> generation - cache.generation > KEPT);
  }

  private static byte[] exposed(byte[] blocks) {
    for (int index = 32768; index < 65536; index++)
      if (blocks[index] != 0)
        return blocks;
    return Arrays.copyOf(blocks, 32768);
  }

  private static void ids(byte[] blocks, Cell cell, int from) {
    for (int x = 0; x < 16; x++)
      for (int z = 0; z < 16; z++)
        for (int y = from; y < from + 16; y++) {
          int index = x << 11 | z << 7 | y, id = cell.get(x, y, z);
          LockstepScript.require(id >= 0 && id < 65536, "block id " + id + " does not fit the trace's id array");
          blocks[index] = (byte) id;
          blocks[32768 + index] = (byte) (id >> 8);
        }
  }

  private static void nibbles(byte[] target, Cell cell, int from) {
    for (int x = 0; x < 16; x++)
      for (int z = 0; z < 16; z++)
        for (int y = from; y < from + 16; y += 2)
          target[(x << 11 | z << 7 | y) >> 1] =
              (byte) (cell.get(x, y, z) & 15 | (cell.get(x, y + 1, z) & 15) << 4);
  }

  private static boolean changed(Object[] before, Object[] now, int from, int to) {
    if (before == null)
      return true;
    for (int index = from; index < to; index++)
      if (before[index] != now[index] && !(before[index] instanceof long[] && now[index] instanceof long[]
          && Arrays.equals((long[]) before[index], (long[]) now[index]))
          && !(before[index] instanceof byte[] && now[index] instanceof byte[]
          && Arrays.equals((byte[]) before[index], (byte[]) now[index]))
          && !(before[index] instanceof Integer && before[index].equals(now[index])))
        return true;
    return false;
  }

  /** {storage object, palette size, only palette entry, packed ids, metadata, sky light, block light}. */
  private static Object[] raw(Object section) throws ReflectiveOperationException {
    if (section == null)
      return new Object[] {NONE, NONE, NONE, NONE, NONE, NONE, NONE};
    if (nibbles == null)
      bind(section);
    Object states = container.invoke(section), palette = containerPalette.get(states);
    Integer size = (Integer) paletteSize.invoke(palette);
    Object[] raw = {containerData.get(states), size, size == 1 ? paletteGet.invoke(palette, 0) : NONE,
        ((long[]) storageLongs.invoke(containerStorage.get(states))).clone(), null, null, null};
    for (int index = 0; index < 3; index++) {
      Object array = nibbles[index].get(section);
      raw[4 + index] = ((byte[]) nibbles[3].get(array)).clone();
    }
    return raw;
  }

  private static Object sectionsOf(Object chunk) throws ReflectiveOperationException {
    if (sections == null)
      sections = chunk.getClass().getField("sections");
    return sections.get(chunk);
  }

  private static void bind(Object section) throws ReflectiveOperationException {
    Class<?> type = section.getClass();
    ClassLoader loader = type.getClassLoader();
    container = type.getMethod("getBlockStateContainer");
    Class<?> states = container.getReturnType();
    containerData = field(states, "data");
    containerPalette = field(states, "dataPalette");
    containerStorage = field(states, "dataStorage");
    storageLongs = Class.forName("net.modificationstation.stationapi.api.util.collection.PaletteStorage", false,
        loader).getMethod("getData");
    Class<?> palette = Class.forName("net.modificationstation.stationapi.impl.world.chunk.Palette", false, loader);
    paletteSize = palette.getMethod("getSize");
    paletteGet = palette.getMethod("get", int.class);
    Field meta = field(type, "metadataArray");
    nibbles = new Field[] {meta, field(type, "skyLightArray"), field(type, "blockLightArray"),
        field(meta.getType(), "data")};
  }

  private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
    Field field = type.getDeclaredField(name);
    field.setAccessible(true);
    return field;
  }
}
