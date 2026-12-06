import net.minecraft.src.Block;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityArrow;
import net.minecraft.src.EntityFallingSand;
import net.minecraft.src.EntityItem;
import net.minecraft.src.EntityLiving;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.EntitySnowball;
import net.minecraft.src.EntityTNTPrimed;

/** RetroMCP mapped implementation of entity despawn-rule observations. */
final class MappedDespawnOps {
  private final MappedCensusWorld env;
  private final MappedEntityOps entityOps;

  MappedDespawnOps(MappedCensusWorld env, MappedEntityOps entityOps) {
    this.env = env;
    this.entityOps = entityOps;
  }

  CensusModels.DespawnRow observeDespawn(CensusModels.EntitySpec spec, String variant) {
    if (!spec.instantiable()) {
      return new CensusModels.DespawnRow("not_applicable", "NA", "NA", "NA", "NA", "NA", "NA");
    }
    if (spec.entityId() < 0) {
      return new CensusModels.DespawnRow("player_never", "survives", "survives", "survives",
          "NA", "survives", "survives");
    }
    if (!spec.living()) {
      return observeNonLivingDespawn(spec, variant);
    }
    env.resetArena(Block.stone.blockID);
    EntityPlayerMP anchor = env.freshPlayer("anchor", 0.5D, 65.0D, 0.5D, "none");
    env.world.entityJoinedWorld(anchor);
    String near = checkNearAgeReset(spec, variant);
    String mid0 = checkLivingDistance(spec, variant, 40.5D, 0, 1) > 0 ? "despawned" : "survives";
    int midChecks = checkLivingDistance(spec, variant, 40.5D, 601, 4000);
    String mid601 = midChecks > 0 ? "despawned" : "survives";
    String far0 = checkLivingDistance(spec, variant, 129.5D, 0, 1) > 0 ? "despawned" : "survives";
    String peaceful = checkPeaceful(spec, variant);
    String policy = "despawned".equals(far0) ? "living_distance_and_age" : "living_persistent";
    return new CensusModels.DespawnRow(policy, near, mid0, mid601,
        midChecks > 0 ? Integer.toString(midChecks) : "never", far0, peaceful);
  }

  private String checkNearAgeReset(CensusModels.EntitySpec spec, String variant) {
    Entity entity = entityOps.spawnVariant(spec, variant, 16.5D, 65.0D, 0.5D);
    MappedCensusWorld.seedEntityRand(entity, CensusConfig.DESPAWN_SEED + spec.entityId());
    CensusReflect.writeInt(entity, EntityLiving.class, "age", 601);
    for (int i = 0; i < 4000; i++) {
      CensusReflect.invoke(entity, EntityLiving.class, "func_27013_Q", new Class<?>[0]);
      if (entity.isDead) {
        return "despawned";
      }
      if (CensusReflect.readInt(entity, EntityLiving.class, "age") == 0) {
        return "age_reset_at_" + (i + 1);
      }
    }
    return "survives_no_reset";
  }

  private int checkLivingDistance(CensusModels.EntitySpec spec, String variant, double x,
      int startAge, int maxCalls) {
    Entity entity = entityOps.spawnVariant(spec, variant, x, 65.0D, 0.5D);
    MappedCensusWorld.seedEntityRand(entity, CensusConfig.DESPAWN_SEED + spec.entityId());
    CensusReflect.writeInt(entity, EntityLiving.class, "age", startAge);
    for (int i = 0; i < maxCalls; i++) {
      CensusReflect.invoke(entity, EntityLiving.class, "func_27013_Q", new Class<?>[0]);
      if (entity.isDead) {
        return i + 1;
      }
    }
    return -1;
  }

  private String checkPeaceful(CensusModels.EntitySpec spec, String variant) {
    env.resetArena(Block.stone.blockID);
    env.world.difficultySetting = 0;
    Entity entity = entityOps.spawnVariant(spec, variant, 0.5D, 65.0D, 0.5D);
    entity.onUpdate();
    return entity.isDead ? "despawned" : "survives";
  }

  private CensusModels.DespawnRow observeNonLivingDespawn(CensusModels.EntitySpec spec,
      String variant) {
    env.resetArena(Block.stone.blockID);
    Entity entity = entityOps.spawnVariant(spec, variant, 0.5D, 65.0D, 0.5D);
    if (entity instanceof EntityItem) {
      EntityItem item = (EntityItem) entity;
      item.age = 5999;
      item.onUpdate();
      return new CensusModels.DespawnRow("age_6000_ticks", "NA", "NA", "NA",
          item.isDead ? "6000" : "alive", "NA", "survives");
    }
    if (entity instanceof EntityArrow) {
      EntityArrow arrow = (EntityArrow) entity;
      CensusReflect.writeInt(arrow, EntityArrow.class, "xTile", 0);
      CensusReflect.writeInt(arrow, EntityArrow.class, "yTile", 64);
      CensusReflect.writeInt(arrow, EntityArrow.class, "zTile", 0);
      CensusReflect.writeInt(arrow, EntityArrow.class, "inTile", Block.stone.blockID);
      CensusReflect.writeBoolean(arrow, EntityArrow.class, "inGround", true);
      CensusReflect.writeInt(arrow, EntityArrow.class, "ticksInGround", 1199);
      arrow.onUpdate();
      return new CensusModels.DespawnRow("in_ground_1200_ticks", "NA", "NA", "NA",
          arrow.isDead ? "1200" : "alive", "NA", "survives");
    }
    if (entity instanceof EntitySnowball) {
      EntitySnowball ball = (EntitySnowball) entity;
      CensusReflect.writeInt(ball, EntitySnowball.class, "xTileSnowball", 0);
      CensusReflect.writeInt(ball, EntitySnowball.class, "yTileSnowball", 64);
      CensusReflect.writeInt(ball, EntitySnowball.class, "zTileSnowball", 0);
      CensusReflect.writeInt(ball, EntitySnowball.class, "inTileSnowball", Block.stone.blockID);
      CensusReflect.writeBoolean(ball, EntitySnowball.class, "inGroundSnowball", true);
      CensusReflect.writeInt(ball, EntitySnowball.class, "ticksOnGround", 1199);
      ball.onUpdate();
      return new CensusModels.DespawnRow("in_ground_1200_ticks", "NA", "NA", "NA",
          ball.isDead ? "1200" : "alive", "NA", "survives");
    }
    if (entity instanceof EntityTNTPrimed) {
      EntityTNTPrimed primed = new EntityTNTPrimed(env.world, 0.5D, 65.0D, 0.5D);
      int ticks = 0;
      while (!primed.isDead && ticks < 100) {
        primed.onUpdate();
        ticks++;
      }
      return new CensusModels.DespawnRow("fuse_80_ticks", "NA", "NA", "NA",
          Integer.toString(ticks), "NA", "survives");
    }
    if (entity instanceof EntityFallingSand) {
      EntityFallingSand sand = new EntityFallingSand(env.world, 0.5D, 90.0D, 0.5D,
          Block.sand.blockID);
      sand.fallTime = 100;
      sand.onUpdate();
      return new CensusModels.DespawnRow("air_fall_101_ticks", "NA", "NA", "NA",
          sand.isDead ? "101" : "alive", "NA", "survives");
    }
    return new CensusModels.DespawnRow("no_despawn", "NA", "NA", "NA", "never", "NA", "survives");
  }
}
