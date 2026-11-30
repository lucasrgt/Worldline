import java.util.ArrayList;
import java.util.List;
import net.minecraft.src.BiomeGenBase;
import net.minecraft.src.Block;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityList;
import net.minecraft.src.EntityLiving;
import net.minecraft.src.EnumCreatureType;
import net.minecraft.src.EnumSkyBlock;
import net.minecraft.src.Material;
import net.minecraft.src.SpawnListEntry;

/** RetroMCP mapped implementation of natural spawn-condition and biome-spawn probes. */
final class MappedSpawnOps {
  private final MappedCensusWorld env;
  private final MappedEntityOps entityOps;

  MappedSpawnOps(MappedCensusWorld env, MappedEntityOps entityOps) {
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
    env.world.difficultySetting = cond.difficulty();
    env.world.setWorldTime("daylight".equals(cond.lightMode()) ? 6000L : 18000L);
    buildSpawnChamber(baseX, y, baseZ, cond);
    int sky = env.world.getSavedLightValue(EnumSkyBlock.Sky, baseX, y, baseZ);
    int block = env.world.getSavedLightValue(EnumSkyBlock.Block, baseX, y, baseZ);
    int combined = env.world.getBlockLightValue(baseX, y, baseZ);
    Entity entity = entityOps.spawnVariant(spec, variant, baseX + 0.5D, y, baseZ + 0.5D);
    MappedCensusWorld.seedEntityRand(entity, CensusConfig.SPAWN_SEED + spec.entityId());
    int successes = 0;
    EntityLiving living = (EntityLiving) entity;
    for (int t = 0; t < trials; t++) {
      if (living.getCanSpawnHere()) {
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
            id = Block.waterStill.blockID;
          } else if (darkRoof && (cy == topY || Math.abs(dx) == radius
              || Math.abs(dz) == radius)) {
            id = Block.stone.blockID;
          }
          MappedCensusWorld.setBlockSilent(env.world, bx + dx, cy, bz + dz, id, 0);
        }
        if (!darkRoof) {
          for (int cy = topY + 1; cy <= 127; cy++) {
            MappedCensusWorld.setBlockSilent(env.world, bx + dx, cy, bz + dz, 0, 0);
          }
        }
      }
    }
    if ("dim".equals(cond.lightMode())) {
      MappedCensusWorld.setBlockSilent(env.world, bx + 7, y, bz, Block.torchWood.blockID, 0);
    } else if ("bright".equals(cond.lightMode())) {
      MappedCensusWorld.setBlockSilent(env.world, bx + 1, y, bz, Block.torchWood.blockID, 0);
    }
    env.world.calculateInitialSkylight();
    env.drainLighting();
  }

  List<CensusModels.BiomeSpawnRow> observeBiomeSpawns() {
    BiomeGenBase[] biomes = {
        BiomeGenBase.rainforest, BiomeGenBase.swampland, BiomeGenBase.seasonalForest,
        BiomeGenBase.forest, BiomeGenBase.savanna, BiomeGenBase.shrubland,
        BiomeGenBase.taiga, BiomeGenBase.desert, BiomeGenBase.plains,
        BiomeGenBase.iceDesert, BiomeGenBase.tundra, BiomeGenBase.hell,
        BiomeGenBase.field_28054_m
    };
    List<CensusModels.BiomeSpawnRow> rows = new ArrayList<>();
    for (BiomeGenBase biome : biomes) {
      for (EnumCreatureType type : EnumCreatureType.values()) {
        List<?> list = biome.getSpawnableList(type);
        if (list == null) {
          continue;
        }
        String mat = type.getCreatureMaterial() == Material.water ? "water" : "air";
        String typeName = type == EnumCreatureType.monster ? "monster"
            : (type == EnumCreatureType.creature ? "creature" : "waterCreature");
        for (Object raw : list) {
          SpawnListEntry entry = (SpawnListEntry) raw;
          Entity sample = createByClass(entry.entityClass);
          int eid = EntityList.getEntityID(sample);
          String ename = EntityList.getEntityString(sample);
          int maxPack = ((EntityLiving) sample).getMaxSpawnedInChunk();
          rows.add(new CensusModels.BiomeSpawnRow(biome.biomeName, typeName,
              type.getMaxNumberOfCreature(), mat, eid, ename, entry.spawnRarityRate, maxPack));
        }
      }
    }
    return rows;
  }

  private Entity createByClass(Class<?> cls) {
    try {
      return (Entity) cls.getConstructor(net.minecraft.src.World.class).newInstance(env.world);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("failed to instantiate " + cls.getName(), error);
    }
  }
}
