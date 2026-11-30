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
      sink.chunk(chunk.j, chunk.k, chunk.b, chunk.e.a, chunk.f.a, chunk.g.a);
    }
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

  Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<>();
    roles.put("dj", "world"); // World
    roles.put("lq", "entity"); // Entity
    roles.put("e", "block"); // BlockChest
    roles.put("lz", "block"); // BlockFurnace
    roles.put("pa", "block"); // BlockDispenser
    roles.put("ej", "item"); // Item
    roles.put("ak", "tile"); // TileEntityDispenser
    roles.put("kh", "explosion"); // Explosion
    return roles;
  }

  int entityId(Object entity) {
    return ((lq) entity).aG;
  }

  int blockId(Object block) {
    return ((na) block).bn; // Block.blockID
  }
}
