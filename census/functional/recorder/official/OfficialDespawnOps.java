/** Official-JAR twin of MappedDespawnOps. */
final class OfficialDespawnOps {
  private final OfficialCensusWorld env;
  private final OfficialEntityOps entityOps;

  OfficialDespawnOps(OfficialCensusWorld env, OfficialEntityOps entityOps) {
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
    env.resetArena(na.u.bn);
    dl anchor = env.freshPlayer("anchor", 0.5D, 65.0D, 0.5D, "none");
    env.world.b(anchor); // entityJoinedWorld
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
    lq entity = entityOps.spawnVariant(spec, variant, 16.5D, 65.0D, 0.5D);
    OfficialCensusWorld.seedEntityRand(entity, CensusConfig.DESPAWN_SEED + spec.entityId());
    CensusReflect.writeInt(entity, hl.class, "ay", 601); // age
    for (int i = 0; i < 4000; i++) {
      CensusReflect.invoke(entity, hl.class, "U", new Class<?>[0]); // func_27013_Q
      if (entity.bh) {
        return "despawned";
      }
      if (CensusReflect.readInt(entity, hl.class, "ay") == 0) {
        return "age_reset_at_" + (i + 1);
      }
    }
    return "survives_no_reset";
  }

  private int checkLivingDistance(CensusModels.EntitySpec spec, String variant, double x,
      int startAge, int maxCalls) {
    lq entity = entityOps.spawnVariant(spec, variant, x, 65.0D, 0.5D);
    OfficialCensusWorld.seedEntityRand(entity, CensusConfig.DESPAWN_SEED + spec.entityId());
    CensusReflect.writeInt(entity, hl.class, "ay", startAge);
    for (int i = 0; i < maxCalls; i++) {
      CensusReflect.invoke(entity, hl.class, "U", new Class<?>[0]);
      if (entity.bh) {
        return i + 1;
      }
    }
    return -1;
  }

  private String checkPeaceful(CensusModels.EntitySpec spec, String variant) {
    env.resetArena(na.u.bn);
    env.world.q = 0;
    lq entity = entityOps.spawnVariant(spec, variant, 0.5D, 65.0D, 0.5D);
    entity.m_();
    return entity.bh ? "despawned" : "survives";
  }

  private CensusModels.DespawnRow observeNonLivingDespawn(CensusModels.EntitySpec spec,
      String variant) {
    env.resetArena(na.u.bn);
    lq entity = entityOps.spawnVariant(spec, variant, 0.5D, 65.0D, 0.5D);
    if (entity instanceof ez) {
      ez item = (ez) entity;
      item.b = 5999; // age
      item.m_();
      return new CensusModels.DespawnRow("age_6000_ticks", "NA", "NA", "NA",
          item.bh ? "6000" : "alive", "NA", "survives");
    }
    if (entity instanceof lp) {
      lp arrow = (lp) entity;
      CensusReflect.writeInt(arrow, lp.class, "d", 0);
      CensusReflect.writeInt(arrow, lp.class, "e", 64);
      CensusReflect.writeInt(arrow, lp.class, "f", 0);
      CensusReflect.writeInt(arrow, lp.class, "g", na.u.bn);
      CensusReflect.writeBoolean(arrow, lp.class, "i", true);
      CensusReflect.writeInt(arrow, lp.class, "j", 1199);
      arrow.m_();
      return new CensusModels.DespawnRow("in_ground_1200_ticks", "NA", "NA", "NA",
          arrow.bh ? "1200" : "alive", "NA", "survives");
    }
    if (entity instanceof be) {
      be ball = (be) entity;
      CensusReflect.writeInt(ball, be.class, "b", 0);
      CensusReflect.writeInt(ball, be.class, "c", 64);
      CensusReflect.writeInt(ball, be.class, "d", 0);
      CensusReflect.writeInt(ball, be.class, "e", na.u.bn);
      CensusReflect.writeBoolean(ball, be.class, "f", true);
      CensusReflect.writeInt(ball, be.class, "h", 1199);
      ball.m_();
      return new CensusModels.DespawnRow("in_ground_1200_ticks", "NA", "NA", "NA",
          ball.bh ? "1200" : "alive", "NA", "survives");
    }
    if (entity instanceof kg) {
      kg primed = new kg(env.world, 0.5D, 65.0D, 0.5D);
      int ticks = 0;
      while (!primed.bh && ticks < 100) {
        primed.m_();
        ticks++;
      }
      return new CensusModels.DespawnRow("fuse_80_ticks", "NA", "NA", "NA",
          Integer.toString(ticks), "NA", "survives");
    }
    if (entity instanceof gl) {
      gl sand = new gl(env.world, 0.5D, 90.0D, 0.5D, na.F.bn);
      sand.b = 100; // fallTime
      sand.m_();
      return new CensusModels.DespawnRow("air_fall_101_ticks", "NA", "NA", "NA",
          sand.bh ? "101" : "alive", "NA", "survives");
    }
    return new CensusModels.DespawnRow("no_despawn", "NA", "NA", "NA", "never", "NA", "survives");
  }
}
