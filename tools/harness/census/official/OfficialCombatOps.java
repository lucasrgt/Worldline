/** Official-JAR twin of MappedCombatOps. */
final class OfficialCombatOps {
  private final OfficialCensusWorld env;
  private final OfficialEntityOps entityOps;

  OfficialCombatOps(OfficialCensusWorld env, OfficialEntityOps entityOps) {
    this.env = env;
    this.entityOps = entityOps;
  }

  CensusModels.CombatRow observeCombat(CensusModels.EntitySpec spec, String variant,
      int difficulty, String armorTier) {
    env.resetArena(na.u.bn);
    env.world.a(18000L);
    env.world.g();
    env.drainLighting();
    env.world.q = difficulty;
    dl player = env.freshPlayer("target", 0.5D, 65.0D, 0.5D, armorTier);
    int armorBefore = player.i.g(); // getTotalArmorValue
    int armorAfterHit1 = armorBefore;
    int[] hits = new int[10];
    int total = 0;
    String mode = "melee";
    for (int hit = 0; hit < 10; hit++) {
      boolean explosive = "Creeper".equals(spec.entityName())
          || "PrimedTnt".equals(spec.entityName()) || "Ghast".equals(spec.entityName());
      if (explosive && hit > 0) {
        rebuildExplosionFloor();
      }
      env.clearEntities();
      env.world.q = difficulty;
      env.world.a(18000L);
      player.bh = false;
      player.ab = 20;
      player.bB = 0;
      player.ad = 0;
      player.c(0.5D, 65.0D, 0.5D, 0.0F, 0.0F);
      player.aS = 0.0D;
      player.aT = 0.0D;
      player.aU = 0.0D;
      env.world.b(player);
      mode = executeAttack(spec, variant, player, hit);
      int dmg = 20 - player.ab;
      hits[hit] = dmg;
      total += dmg;
      if (hit == 0) {
        armorAfterHit1 = player.i.g();
      }
    }
    int armorAfter10 = player.i.g();
    int expectedPieces = "none".equals(armorTier) ? 0 : 4;
    int remaining = 0;
    for (fy piece : player.i.b) {
      if (piece != null) {
        remaining++;
      }
    }
    return new CensusModels.CombatRow(mode, hits[0], hits[1], hits[4], hits[9], total,
        armorBefore, armorAfterHit1, armorAfter10, expectedPieces - remaining);
  }

  private void rebuildExplosionFloor() {
    for (int x = -6; x <= 6; x++) {
      for (int z = -6; z <= 6; z++) {
        for (int y = 63; y <= 72; y++) {
          OfficialCensusWorld.setBlockSilent(env.world, x, y, z, y <= 64 ? na.u.bn : 0, 0);
        }
      }
    }
  }

  private String executeAttack(CensusModels.EntitySpec spec, String variant, dl player, int hit) {
    String name = spec.entityName();
    if ("Creeper".equals(name)) {
      ec creeper = (ec) entityOps.spawnVariant(spec, variant, 2.0D, 65.0D, 0.5D);
      CensusReflect.writeInt(creeper, ec.class, "a", 29); // timeSinceIgnited
      creeper.aa().b(16, Byte.valueOf((byte) 1));
      CensusReflect.invokeHierarchy(creeper, "a",
          new Class<?>[] {lq.class, float.class}, player, 1.5F);
      return "powered".equals(variant) ? "explosion_charged" : "explosion";
    }
    if ("PrimedTnt".equals(name)) {
      kg tnt = new kg(env.world, 2.0D, 65.5D, 0.5D);
      tnt.a = 0;
      tnt.aS = 0.0D;
      tnt.aT = 0.0D;
      tnt.aU = 0.0D;
      tnt.m_();
      return "explosion";
    }
    if ("Ghast".equals(name)) {
      aw ghast = new aw(env.world);
      ghast.c(6.0D, 66.0D, 0.5D, 0.0F, 0.0F);
      bj fb = new bj(env.world, ghast, -1.0D, 0.0D, 0.0D);
      fb.c(1.5D, 66.0D, 0.5D);
      fb.aS = -1.5D;
      fb.aT = 0.0D;
      fb.aU = 0.0D;
      fb.m_();
      return "fireball";
    }
    if ("Skeleton".equals(name)) {
      dv skel = new dv(env.world);
      skel.c(2.5D, 65.0D, 0.5D, 0.0F, 0.0F);
      lp arrow = new lp(env.world, skel);
      arrow.c(1.5D, 66.0D, 0.5D);
      arrow.aS = -1.5D;
      arrow.aT = 0.0D;
      arrow.aU = 0.0D;
      arrow.m_();
      return "arrow";
    }
    if ("Arrow".equals(name)) {
      lp arrow = new lp(env.world, 1.5D, 66.0D, 0.5D);
      arrow.aS = -1.5D;
      arrow.aT = 0.0D;
      arrow.aU = 0.0D;
      arrow.m_();
      return "arrow";
    }
    if ("Snowball".equals(name)) {
      be ball = new be(env.world, 1.5D, 66.0D, 0.5D);
      ball.aS = -1.5D;
      ball.aT = 0.0D;
      ball.aU = 0.0D;
      ball.m_();
      return "projectile";
    }
    if ("Slime".equals(name)) {
      nb slime = (nb) entityOps.spawnVariant(spec, variant, 0.8D, 65.0D, 0.5D);
      slime.b(player); // onCollideWithPlayer
      return "collide";
    }
    if ("Player".equals(name)) {
      dl attacker = env.freshPlayer("attacker", 1.5D, 65.0D, 0.5D, "none");
      attacker.d(player); // attackTargetEntityWithCurrentItem
      return "player_unarmed";
    }
    lq attacker = entityOps.spawnVariant(spec, variant, 1.5D, 65.0D, 0.5D);
    OfficialCensusWorld.seedEntityRand(attacker, CensusConfig.ENTITY_SEED + hit);
    ((hl) attacker).ah = 0; // attackTime
    CensusReflect.invokeHierarchy(attacker, "a",
        new Class<?>[] {lq.class, float.class}, player, 1.0F);
    return "melee";
  }
}
