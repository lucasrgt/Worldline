import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;

/** Official-name 1.2.5 observation sinks: pending ticks, Anvil chunks, entities and Random roles. */
final class OfficialLockstepSinks {
  private final OfficialLockstepWorlds worlds;
  private final OfficialLockstepRegistry registry;

  OfficialLockstepSinks(OfficialLockstepWorlds worlds, OfficialLockstepRegistry registry) {
    this.worlds = worlds;
    this.registry = registry;
  }

  void pending(LockstepGame.PendingSink sink) {
    for (Object value : (TreeSet<?>) LockstepSeeds.read(worlds.world, ge.class, "H")) {
      sc entry = (sc) value;
      sink.tick(entry.a, entry.b, entry.c, entry.d, entry.e);
    }
  }

  void anvilChunks(LockstepGame.AnvilChunkSink sink) {
    boolean hasNoSky = worlds.world.t.e;
    for (Object value : (List<?>) LockstepSeeds.read(worlds.world.G, mp.class, "g")) {
      my chunk = (my) value;
      ix[] sections = chunk.h();
      byte[][] blocks = new byte[16][], meta = new byte[16][], sky = new byte[16][], light = new byte[16][];
      for (int sy = 0; sy < 16; sy++) {
        ix section = sections[sy];
        if (section == null)
          continue;
        blocks[sy] = section.g();
        meta[sy] = section.i().a;
        sky[sy] = section.k().a;
        light[sy] = section.j().a;
      }
      sink.chunk(chunk.g, chunk.h, blocks, meta, sky, light, chunk.l(), hasNoSky);
    }
  }

  void entities(LockstepGame.EntitySink sink) {
    for (Object value : worlds.world.b) {
      tv entity = (tv) value;
      double[] position = {entity.bm, entity.bn, entity.bo, entity.bp, entity.bq, entity.br};
      sink.entity(entity.bd, name(entity), position, entity.bs, entity.bt, entity.bx, entity.bE,
          ((Float) LockstepSeeds.read(entity, tv.class, "bK")).floatValue(),
          LockstepSeeds.readInt(entity, tv.class, "c"), extra(entity),
          (Random) LockstepSeeds.read(entity, tv.class, "bS"), entity);
    }
  }

  static String name(tv entity) {
    String name = kr.b(entity);
    return name != null ? name : entity instanceof ih ? "Player" : "?";
  }

  private String extra(tv entity) {
    if (entity instanceof ja) {
      ja item = (ja) entity;
      String nbt = item.a.d == null ? "" : "#" + LockstepNbt.hash(item.a.d, registry);
      return "item=" + item.a.c + ":" + item.a.a + ":" + item.a.h() + nbt + ",age=" + item.b
          + ",pickup=" + item.c;
    }
    if (entity instanceof de) {
      de orb = (de) entity;
      return "xp=" + LockstepSeeds.readInt(orb, de.class, "e") + ",age=" + orb.b;
    }
    if (entity instanceof cd)
      return "potion=" + ((cd) entity).f();
    if (entity instanceof li)
      return "block=" + ((li) entity).a + ",fall=" + ((li) entity).b;
    if (entity instanceof sa)
      return "fuse=" + ((sa) entity).a;
    if (entity instanceof ne) {
      ne living = (ne) entity;
      String fx = potions(living);
      return "hp=" + LockstepSeeds.readInt(living, ne.class, "ap")
          + (fx.equals("-") ? "" : ",fx=" + fx);
    }
    return "-";
  }

  static String potions(ne living) {
    Map<?, ?> map = (Map<?, ?>) LockstepSeeds.read(living, ne.class, "aK");
    if (map == null || map.isEmpty())
      return "-";
    TreeMap<Integer, zv> sorted = new TreeMap<>();
    for (Object value : map.values()) {
      zv effect = (zv) value;
      sorted.put(LockstepSeeds.readInt(effect, zv.class, "a"), effect);
    }
    StringBuilder text = new StringBuilder();
    for (zv effect : sorted.values()) {
      if (text.length() > 0)
        text.append(',');
      text.append(LockstepSeeds.readInt(effect, zv.class, "a")).append(':')
          .append(LockstepSeeds.readInt(effect, zv.class, "c")).append(':')
          .append(LockstepSeeds.readInt(effect, zv.class, "b"));
    }
    return text.toString();
  }

  Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<>();
    roles.put("ge", "world");
    roles.put("tv", "entity");
    roles.put("f", "block");
    roles.put("uf", "block");
    roles.put("zz", "block");
    roles.put("gd", "block");
    roles.put("id", "item");
    roles.put("bm", "tile");
    roles.put("sb", "explosion");
    roles.put("ke", "enchant-table");
    roles.put("vo", "enchant-helper");
    roles.put("mm", "keepalive");
    return roles;
  }

  int entityId(Object entity) {
    return ((tv) entity).bd;
  }

  int blockId(Object block) {
    return ((vz) block).bO;
  }
}
