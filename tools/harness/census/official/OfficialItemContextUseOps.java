/** Official-JAR twin of MappedItemContextUseOps. */
final class OfficialItemContextUseOps {
  private final OfficialCensusWorld env;

  OfficialItemContextUseOps(OfficialCensusWorld env) {
    this.env = env;
  }

  CensusModels.UseRow probeReedUse(int id, String name, ej item) {
    env.resetArena(na.w.bn); // Block.dirt
    env.world.a(1, 64, 2, na.C.bn, 0);
    dl player = env.freshPlayer("builder", 0.5D, 65.0D, 0.5D, "none");
    fy stack = new fy(item, 1, 0);
    boolean used = stack.a(player, env.world, 0, 64, 2, 1);
    int placed = env.world.a(0, 65, 2);
    int placedMeta = placed > 0 ? env.world.c(0, 65, 2) : -1;
    return new CensusModels.UseRow(id, name, "dirt_near_water", used, 1 - stack.a, stack.h(),
        stack.a > 0 ? stack.c : -1, placed, placedMeta, 0, 0, "none", "none");
  }

  CensusModels.UseRow probeWallUse(int id, String name, ej item, int meta) {
    env.resetArena(na.u.bn);
    for (int wx = -2; wx <= 2; wx++) {
      for (int wy = 65; wy <= 68; wy++) {
        env.world.a(wx, wy, 3, na.u.bn, 0);
      }
    }
    dl player = env.freshPlayer("builder", 0.5D, 65.0D, 0.5D, "none");
    fy stack = new fy(item, 1, meta);
    int beforeEnts = env.world.b.size();
    boolean used = stack.a(player, env.world, 0, 66, 3, 2);
    int placed = env.world.a(0, 66, 2);
    int placedMeta = placed > 0 ? env.world.c(0, 66, 2) : -1;
    return new CensusModels.UseRow(id, name, "stone_wall_side", used, 1 - stack.a,
        stack.h() - meta, stack.a > 0 ? stack.c : -1, placed, placedMeta, 0, 0,
        firstSpawnedEntity(beforeEnts), "none");
  }

  CensusModels.UseRow probeRailUse(int id, String name, ej item) {
    env.resetArena(na.u.bn);
    env.world.a(0, 65, 2, na.aH.bn, 0);
    dl player = env.freshPlayer("builder", 0.5D, 65.0D, 0.5D, "none");
    fy stack = new fy(item, 1, 0);
    int beforeEnts = env.world.b.size();
    boolean used = stack.a(player, env.world, 0, 65, 2, 1);
    return new CensusModels.UseRow(id, name, "rail_top", used, 1 - stack.a, stack.h(),
        stack.a > 0 ? stack.c : -1, 0, -1, 0, 0, firstSpawnedEntity(beforeEnts), "none");
  }

  CensusModels.UseRow probeJukeboxUse(int id, String name, ej item) {
    env.resetArena(na.u.bn);
    env.world.a(0, 65, 2, na.aZ.bn, 0);
    dl player = env.freshPlayer("builder", 0.5D, 65.0D, 0.5D, "none");
    fy stack = new fy(item, 1, 0);
    boolean used = stack.a(player, env.world, 0, 65, 2, 1);
    int meta = env.world.c(0, 65, 2);
    return new CensusModels.UseRow(id, name, "jukebox_top", used, 1 - stack.a, stack.h(),
        stack.a > 0 ? stack.c : -1, 0, -1, 0, 0, "none", "jukebox_meta_" + meta);
  }

  CensusModels.UseRow probeOnPig(int id, String name, ej item) {
    env.resetArena(na.u.bn);
    oc pig = new oc(env.world);
    pig.c(0.5D, 65.0D, 2.5D, 0.0F, 0.0F);
    dl player = env.freshPlayer("user", 0.5D, 65.0D, 0.5D, "none");
    fy stack = new fy(item, 1, 0);
    player.i.a[0] = stack;
    player.c(pig); // useCurrentItemOnEntity
    boolean ok = pig.x(); // getSaddled
    return new CensusModels.UseRow(id, name, "entity_pig", ok, 1 - stack.a, stack.h(),
        stack.a > 0 ? stack.c : -1, 0, -1, 0, 0, "none", ok ? "pig_saddled" : "none");
  }

  CensusModels.UseRow probeOnSheep(int id, String name, ej item, int meta) {
    env.resetArena(na.u.bn);
    ce sheep = new ce(env.world);
    sheep.c(0.5D, 65.0D, 2.5D, 0.0F, 0.0F);
    sheep.b_(0); // setFleeceColor
    dl player = env.freshPlayer("user", 0.5D, 65.0D, 0.5D, "none");
    fy stack = new fy(item, 1, meta);
    player.i.a[0] = stack;
    int beforeEnts = env.world.b.size();
    player.c(sheep);
    boolean sheared = sheep.s(); // func_21069_f_
    boolean dyed = sheep.r() != 0; // getFleeceColor
    String extra = sheared ? "sheep_sheared" : (dyed ? "sheep_dyed_" + sheep.r() : "none");
    return new CensusModels.UseRow(id, name, "entity_sheep", sheared || dyed, 1 - stack.a,
        stack.h() - meta, stack.a > 0 ? stack.c : -1, 0, -1, 0, 0,
        firstSpawnedEntity(beforeEnts), extra);
  }

  CensusModels.UseRow probeBonemeal(int id, ej item) {
    env.resetArena(na.aB.bn);
    env.world.a(0, 65, 2, na.aA.bn, 0);
    dl player = env.freshPlayer("farmer", 0.5D, 65.0D, 0.5D, "none");
    fy stack = new fy(item, 1, 15);
    boolean used = stack.a(player, env.world, 0, 65, 2, 1);
    int afterMeta = env.world.c(0, 65, 2);
    return new CensusModels.UseRow(id, item.a(), "bonemeal_crops_meta15", used, 1 - stack.a,
        stack.h() - 15, stack.a > 0 ? stack.c : -1, 0, -1, 0, 0, "none",
        "crops_meta_" + afterMeta);
  }

  String firstSpawnedEntity(int beforeSize) {
    if (env.world.b.size() <= beforeSize) {
      return "none";
    }
    return OfficialItemCatalog.entityName((lq) env.world.b.get(beforeSize));
  }
}
