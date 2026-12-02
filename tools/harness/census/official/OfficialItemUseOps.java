import java.util.ArrayList;
import java.util.List;

/** Official-JAR twin of MappedItemUseOps. */
final class OfficialItemUseOps {
  private final OfficialCensusWorld env;
  private final OfficialItemContextUseOps ctxOps;

  OfficialItemUseOps(OfficialCensusWorld env) {
    this.env = env;
    this.ctxOps = new OfficialItemContextUseOps(env);
  }

  List<CensusModels.UseRow> observeItemUse() {
    List<CensusModels.UseRow> rows = new ArrayList<>();
    for (int id = 0; id < ej.c.length; id++) {
      ej item = ej.c[id];
      if (item == null) {
        continue;
      }
      rows.add(probeItem(id, item, 0));
      if (id == ej.aU.bf) { // Item.dyePowder
        rows.add(ctxOps.probeBonemeal(id, item));
      }
    }
    return rows;
  }

  private CensusModels.UseRow probeItem(int id, ej item, int meta) {
    String name = item.a() != null ? item.a() : "unnamed." + id;
    if (item instanceof px) { // ItemFood
      return probeRightClick(id, name, item, meta, "air_food", ((px) item).k(), false, false);
    }
    if (item instanceof kj) { // ItemBow
      return probeRightClick(id, name, item, meta, "air_bow", 0, true, false);
    }
    if (item instanceof cf || item instanceof hx || item instanceof bv) {
      return probeRightClick(id, name, item, meta, "air_right_click", 0, false, false);
    }
    if (item instanceof ni) { // ItemBoat
      return probeRightClick(id, name, item, meta, "water_raycast", 0, false, true);
    }
    if (item instanceof al) { // ItemBucket
      boolean empty = id == ej.au.bf;
      return probeRightClick(id, name, item, meta, empty ? "water_pickup" : "stone_raycast",
          0, false, empty);
    }
    if (item instanceof lg) { // ItemSaddle
      return ctxOps.probeOnPig(id, name, item);
    }
    if (item instanceof as || id == ej.aU.bf) { // ItemShears / ItemDye
      return ctxOps.probeOnSheep(id, name, item, meta);
    }
    if (item instanceof gz) { // ItemHoe
      return probeBlockUse(id, name, item, meta, "grass_top", na.v.bn, 0, 64, 2, 1,
          0, 64, 2, false);
    }
    if (id == ej.Q.bf || id == na.aA.bn) { // seeds / crops
      return probeBlockUse(id, name, item, meta, "farmland_top", na.aB.bn, 0, 64, 2, 1,
          0, 65, 2, false);
    }
    if (id == ej.aH.bf || id == na.aY.bn) { // reed item / block
      return ctxOps.probeReedUse(id, name, item);
    }
    if (item instanceof ps || id == na.aG.bn || id == na.aJ.bn
        || id == na.aS.bn || id == na.bl.bn) {
      return ctxOps.probeWallUse(id, name, item, meta);
    }
    if (item instanceof ks) { // ItemMinecart
      return ctxOps.probeRailUse(id, name, item);
    }
    if (item instanceof mj) { // ItemRecord
      return ctxOps.probeJukeboxUse(id, name, item);
    }
    if (id == na.z.bn || id == na.Y.bn || id == na.ae.bn || id == na.af.bn) {
      return probeBlockUse(id, name, item, meta, "grass_top", na.v.bn, 0, 64, 2, 1,
          0, 65, 2, false);
    }
    if (id == na.aW.bn || id == na.Z.bn) {
      return probeBlockUse(id, name, item, meta, "sand_top", na.F.bn, 0, 64, 2, 1,
          0, 65, 2, false);
    }
    if (id == na.ag.bn || id == na.ah.bn) {
      return probeBlockUse(id, name, item, meta, "stone_dark_top", na.u.bn, 0, 64, 2, 1,
          0, 65, 2, true);
    }
    return probeBlockUse(id, name, item, meta, "stone_top", na.u.bn, 0, 64, 2, 1,
        0, 65, 2, false);
  }

  private CensusModels.UseRow probeRightClick(int id, String name, ej item, int meta,
      String ctx, int declaredHeal, boolean giveArrow, boolean waterPool) {
    env.resetArena(na.u.bn);
    if (waterPool) {
      env.world.a(0, 64, 2, na.C.bn, 0);
    }
    dl player = env.freshPlayer("user", 0.5D, 65.0D, 0.5D, "none");
    player.aV = 0.0F;
    player.aW = 45.0F;
    player.aX = 0.0F;
    player.aY = 45.0F;
    player.ab = 1;
    if (giveArrow) {
      player.i.a[1] = new fy(ej.j, 1, 0); // Item.arrow
    }
    fy stack = new fy(item, 1, meta);
    player.i.a[0] = stack;
    int beforeEnts = env.world.b.size();
    fy result = stack.a(env.world, player); // useItemRightClick
    int healDelta = player.ab - 1;
    int resultId = result != null && result.a > 0 ? result.c : -1;
    int consumed = resultId == id ? (1 - result.a) : 1;
    int durDelta = result != null && result.c == id ? (result.h() - meta) : 0;
    String spawned = ctxOps.firstSpawnedEntity(beforeEnts);
    int placedId = env.world.a(0, 65, 2);
    int placedMeta = placedId > 0 ? env.world.c(0, 65, 2) : -1;
    String extra = "none";
    if (giveArrow && player.i.a[1] == null) {
      extra = "consumed_arrow_1";
    } else if (waterPool && env.world.a(0, 64, 2) == 0) {
      extra = "emptied_water_source";
    }
    boolean ok = consumed > 0 || durDelta > 0 || resultId != id || placedId > 0 || healDelta > 0
        || !"none".equals(spawned);
    return new CensusModels.UseRow(id, name, ctx, ok, consumed, durDelta, resultId, placedId,
        placedMeta, healDelta, declaredHeal, spawned, extra);
  }

  private CensusModels.UseRow probeBlockUse(int id, String name, ej item, int meta, String ctx,
      int baseBlock, int tx, int ty, int tz, int side, int checkX, int checkY, int checkZ,
      boolean darkRoof) {
    env.resetArena(baseBlock);
    if (darkRoof) {
      for (int dx = -4; dx <= 4; dx++) {
        for (int dz = -4; dz <= 4; dz++) {
          OfficialCensusWorld.setBlockSilent(env.world, dx, 68, dz, na.u.bn, 0);
        }
      }
      env.world.a(18000L);
      env.world.g();
      env.drainLighting();
    }
    dl player = env.freshPlayer("builder", 0.5D, 65.0D, 0.5D, "none");
    fy stack = new fy(item, 1, meta);
    int beforeEnts = env.world.b.size();
    int beforeBlock = env.world.a(checkX, checkY, checkZ);
    boolean used = stack.a(player, env.world, tx, ty, tz, side); // useItem
    int afterBlock = env.world.a(checkX, checkY, checkZ);
    int placedId = afterBlock != beforeBlock ? afterBlock : 0;
    int placedMeta = placedId > 0 ? env.world.c(checkX, checkY, checkZ) : -1;
    int consumed = 1 - stack.a;
    int resultId = stack.a > 0 ? stack.c : -1;
    return new CensusModels.UseRow(id, name, ctx, used, consumed, stack.h() - meta, resultId,
        placedId, placedMeta, 0, 0, ctxOps.firstSpawnedEntity(beforeEnts), "none");
  }
}
