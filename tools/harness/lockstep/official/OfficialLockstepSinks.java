import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;

/**
 * Official twin of MappedLockstepSinks: feeds the observer the selected world's scheduled ticks,
 * loaded chunks and entities, and names the seeded Random sites and the ids it reports.
 */
final class OfficialLockstepSinks {
  private final OfficialLockstepWorlds worlds;
  /** Rebuilt arrays of flattened chunks, valid until the next tick starts. */
  private final Map<hi, byte[][]> flattened = new java.util.IdentityHashMap<>();
  private int generation = -1;

  OfficialLockstepSinks(OfficialLockstepWorlds worlds) {
    this.worlds = worlds;
  }

  void pending(LockstepGame.PendingSink sink) {
    for (Object value : (TreeSet<?>) LockstepSeeds.read(worlds.world, dj.class, "E")) {
      ki entry = (ki) value; // NextTickListEntry
      sink.tick(entry.a, entry.b, entry.c, entry.d, entry.e);
    }
  }

  void chunks(LockstepGame.ChunkSink sink) {
    for (Object value : (List<?>) LockstepSeeds.read(worlds.world.C, he.class, "g")) {
      hi chunk = (hi) value; // blocks b, data e, skylightMap f, blocklightMap g
      if (chunk.e != null)
        sink.chunk(chunk.j, chunk.k, chunk.b, chunk.e.a, chunk.f.a, chunk.g.a);
      else {
        if (generation != worlds.generation) {
          flattened.clear();
          generation = worlds.generation;
        }
        byte[][] arrays = flattened.computeIfAbsent(chunk, OfficialLockstepSinks::flattened);
        sink.chunk(chunk.j, chunk.k, arrays[0], arrays[1], arrays[2], arrays[3]);
      }
    }
  }

  /**
   * A chunk whose loader keeps its blocks elsewhere (StationAPI's flattened chunks leave the vanilla
   * arrays null): the same arrays, read cell by cell through the chunk's own getters once per tick.
 * A chunk with an id above 255 gets the 65536-byte id array (low bytes, then high bytes).
   */
  private static byte[][] flattened(hi chunk) {
    byte[] blocks = new byte[65536], meta = new byte[16384], sky = new byte[16384], light = new byte[16384];
    boolean extended = false;
    for (int x = 0; x < 16; x++)
      for (int z = 0; z < 16; z++)
        for (int y = 0; y < 128; y++) {
          int index = x << 11 | z << 7 | y, shift = (index & 1) * 4, id = chunk.a(x, y, z); // getBlockID
          LockstepScript.require(id >= 0 && id < 65536, "block id " + id + " does not fit the trace's id array");
          blocks[index] = (byte) id;
          blocks[32768 + index] = (byte) (id >> 8);
          extended |= id > 255;
          meta[index >> 1] |= (byte) ((chunk.b(x, y, z) & 15) << shift); // getBlockMetadata
          sky[index >> 1] |= (byte) ((chunk.a(co.a, x, y, z) & 15) << shift); // getSavedLightValue(Sky)
          light[index >> 1] |= (byte) ((chunk.a(co.b, x, y, z) & 15) << shift); // (Block)
        }
    return new byte[][] {extended ? blocks : Arrays.copyOf(blocks, 32768), meta, sky, light};
  }

  void entities(LockstepGame.EntitySink sink) {
    for (Object value : worlds.world.b) { // loadedEntityList
      lq e = (lq) value;
      double[] position = {e.aP, e.aQ, e.aR, e.aS, e.aT, e.aU};
      sink.entity(e.aG, name(e), position, e.aV, e.aW, e.ba, e.bh,
          ((Float) LockstepSeeds.read(e, lq.class, "bn")).floatValue(), e.by, extra(e),
          (Random) LockstepSeeds.read(e, lq.class, "bv"), e);
    }
  }

  static String name(lq entity) {
    String name = ga.b(entity); // EntityList.getEntityString
    return name != null ? name : entity instanceof em ? "Player" : "?";
  }

  private static String extra(lq entity) {
    if (entity instanceof ez) {
      ez item = (ez) entity; // item a, age b, delayBeforeCanPickup c; ItemStack c/a/h()
      return "item=" + item.a.c + ":" + item.a.a + ":" + item.a.h() + ",age=" + item.b + ",pickup="
          + item.c;
    }
    if (entity instanceof gl) // EntityFallingSand blockID a, fallTime b
      return "block=" + ((gl) entity).a + ",fall=" + ((gl) entity).b;
    if (entity instanceof kg) // EntityTNTPrimed fuse a
      return "fuse=" + ((kg) entity).a;
    if (entity instanceof hl) // EntityLiving health ab
      return "hp=" + ((hl) entity).ab;
    return "-";
  }

  /** Roles by internal class name; class literals, so the intermediary twin gets its own names. */
  Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<>();
    roles.put(internal(dj.class), "world"); // World
    roles.put(internal(lq.class), "entity"); // Entity
    roles.put(internal(e.class), "block"); // BlockChest
    roles.put(internal(lz.class), "block"); // BlockFurnace
    roles.put(internal(pa.class), "block"); // BlockDispenser
    roles.put(internal(ej.class), "item"); // Item
    roles.put(internal(ak.class), "tile"); // TileEntityDispenser
    roles.put(internal(kh.class), "explosion"); // Explosion
    return roles;
  }

  private static String internal(Class<?> type) {
    return type.getName().replace('.', '/');
  }

  int entityId(Object entity) {
    return ((lq) entity).aG;
  }

  int blockId(Object block) {
    return ((na) block).bn; // Block.blockID
  }
}
