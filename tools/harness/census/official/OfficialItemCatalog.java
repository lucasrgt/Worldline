/** Official-JAR twin of MappedItemCatalog using untouched Beta 1.7.3 obfuscated types. */
final class OfficialItemCatalog {
  private OfficialItemCatalog() {
  }

  static String classifyItem(ej item) {
    if (item instanceof bk) return "block";
    if (item instanceof ah) return "tool_pickaxe";
    if (item instanceof ny) return "tool_spade";
    if (item instanceof ly) return "tool_axe";
    if (item instanceof gz) return "tool_hoe";
    if (item instanceof jw) return "weapon_sword";
    if (item instanceof as) return "tool_shears";
    if (item instanceof nx) return "armor";
    if (item instanceof bf) return "food_soup";
    if (item instanceof px) return "food";
    if (item instanceof kj) return "weapon_bow";
    if (item instanceof al) return "bucket";
    if (item instanceof pl) return "flint_and_steel";
    if (item instanceof kr) return "seeds";
    if (item instanceof hn) return "placeable_reed";
    if (item instanceof fk) return "redstone_dust";
    if (item instanceof fg) return "door";
    if (item instanceof hk) return "bed";
    if (item instanceof ng) return "sign";
    if (item instanceof ps) return "painting";
    if (item instanceof ks) return "minecart";
    if (item instanceof ni) return "boat";
    if (item instanceof cf) return "projectile_snowball";
    if (item instanceof hx) return "projectile_egg";
    if (item instanceof bv) return "fishing_rod";
    if (item instanceof gu) return "dye";
    if (item instanceof lg) return "saddle";
    if (item instanceof ol) return "map";
    if (item instanceof mj) return "record";
    return "generic";
  }

  static String materialName(hj m) {
    if (m == hj.a) return "air";
    if (m == hj.b) return "grass";
    if (m == hj.c) return "ground";
    if (m == hj.d) return "wood";
    if (m == hj.e) return "rock";
    if (m == hj.f) return "iron";
    if (m == hj.g) return "water";
    if (m == hj.h) return "lava";
    if (m == hj.i) return "leaves";
    if (m == hj.j) return "plants";
    if (m == hj.k) return "sponge";
    if (m == hj.l) return "cloth";
    if (m == hj.m) return "fire";
    if (m == hj.n) return "sand";
    if (m == hj.o) return "circuits";
    if (m == hj.p) return "glass";
    if (m == hj.q) return "tnt";
    if (m == hj.r) return "wug";
    if (m == hj.s) return "ice";
    if (m == hj.t) return "snow";
    if (m == hj.u) return "builtSnow";
    if (m == hj.v) return "cactus";
    if (m == hj.w) return "clay";
    if (m == hj.x) return "pumpkin";
    if (m == hj.y) return "portal";
    if (m == hj.z) return "cakeMaterial";
    if (m == hj.A) return "web";
    if (m == hj.B) return "piston";
    return "unknown";
  }

  static String entityName(lq entity) {
    String name = ga.b(entity);
    if (name != null) {
      return name;
    }
    if (entity instanceof nu) return "Egg";
    if (entity instanceof hq) return "Fish";
    if (entity instanceof bj) return "Fireball";
    if (entity instanceof em) return "Player";
    return "Unknown";
  }
}
