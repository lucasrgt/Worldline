import java.util.ArrayList;
import java.util.List;

/** Official-JAR twin of MappedSpawnOps. */
final class OfficialSpawnOps {
  private final OfficialCensusWorld env;
  private final OfficialEntityOps entityOps;

  OfficialSpawnOps(OfficialCensusWorld env, OfficialEntityOps entityOps) {
    this.env = env;
    this.entityOps = entityOps;
  }

  CensusModels.SpawnCellRow observeSpawnCell(CensusModels.EntitySpec spec, String variant,
      String condition, int trials) {
    CensusConstants.SpawnConditionSpec cond = CensusConstants.spawnCondition(condition);
    int cx = cond.slimeChunk() ? env.slimeChunkX : env.nonSlimeChunkX;
    int baseX = cx * 16 + 8;
    int baseZ = 8;
    int y = cond.y();
    env.clearEntities();
    env.world.q = cond.difficulty();
    env.world.a("daylight".equals(cond.lightMode()) ? 6000L : 18000L);
    buildSpawnChamber(baseX, y, baseZ, cond);
    int sky = env.world.a(co.a, baseX, y, baseZ); // EnumSkyBlock.Sky
    int block = env.world.a(co.b, baseX, y, baseZ); // EnumSkyBlock.Block
    int combined = env.world.l(baseX, y, baseZ); // getBlockLightValue
    lq entity = entityOps.spawnVariant(spec, variant, baseX + 0.5D, y, baseZ + 0.5D);
    OfficialCensusWorld.seedEntityRand(entity, CensusConfig.SPAWN_SEED + spec.entityId());
    int successes = 0;
    hl living = (hl) entity;
    for (int t = 0; t < trials; t++) {
      if (living.d()) { // getCanSpawnHere
        successes++;
      }
    }
    return new CensusModels.SpawnCellRow(sky, block, combined, successes, trials);
  }

  private void buildSpawnChamber(int bx, int y, int bz, CensusConstants.SpawnConditionSpec cond) {
    boolean darkRoof = !"daylight".equals(cond.lightMode());
    int radius = 8;
    int topY = y + 12;
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        for (int cy = y - 1; cy <= topY; cy++) {
          int id = 0;
          if (cy == y - 1) {
            id = cond.floorBlock();
          } else if (cond.fillWater() && cy <= y + 1 && Math.abs(dx) <= 3 && Math.abs(dz) <= 3) {
            id = na.C.bn; // Block.waterStill
          } else if (darkRoof && (cy == topY || Math.abs(dx) == radius
              || Math.abs(dz) == radius)) {
            id = na.u.bn; // Block.stone
          }
          OfficialCensusWorld.setBlockSilent(env.world, bx + dx, cy, bz + dz, id, 0);
        }
        if (!darkRoof) {
          for (int cy = topY + 1; cy <= 127; cy++) {
            OfficialCensusWorld.setBlockSilent(env.world, bx + dx, cy, bz + dz, 0, 0);
          }
        }
      }
    }
    if ("dim".equals(cond.lightMode())) {
      OfficialCensusWorld.setBlockSilent(env.world, bx + 7, y, bz, na.ar.bn, 0);
    } else if ("bright".equals(cond.lightMode())) {
      OfficialCensusWorld.setBlockSilent(env.world, bx + 1, y, bz, na.ar.bn, 0);
    }
    env.world.g();
    env.drainLighting();
  }

  List<CensusModels.BiomeSpawnRow> observeBiomeSpawns() {
    gs[] biomes = {
        gs.a, gs.b, gs.c, gs.d, gs.e, gs.f, gs.g, gs.h, gs.i, gs.j, gs.k, gs.l, gs.m
    };
    List<CensusModels.BiomeSpawnRow> rows = new ArrayList<>();
    for (gs biome : biomes) {
      for (hh type : hh.values()) {
        List<?> list = biome.a(type);
        if (list == null) {
          continue;
        }
        String mat = type.c() == hj.g ? "water" : "air"; // Material.water = hj.g
        String typeName = type == hh.a ? "monster" : (type == hh.b ? "creature" : "waterCreature");
        for (Object raw : list) {
          aq entry = (aq) raw;
          lq sample = createByClass(entry.a);
          int eid = ga.a(sample); // getEntityID
          String ename = ga.b(sample); // getEntityString
          int maxPack = ((hl) sample).l();
          rows.add(new CensusModels.BiomeSpawnRow(biome.n, typeName, type.b(), mat, eid, ename,
              entry.b, maxPack));
        }
      }
    }
    return rows;
  }

  private lq createByClass(Class<?> cls) {
    try {
      return (lq) cls.getConstructor(dj.class).newInstance(env.world);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("failed to instantiate " + cls.getName(), error);
    }
  }
}
