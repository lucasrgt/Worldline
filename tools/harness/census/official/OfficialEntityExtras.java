import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Official-JAR twin of MappedEntityExtras. */
final class OfficialEntityExtras {
  private final OfficialCensusWorld env;
  private final OfficialEntityOps entityOps;

  OfficialEntityExtras(OfficialCensusWorld env, OfficialEntityOps entityOps) {
    this.env = env;
    this.entityOps = entityOps;
  }

  List<CensusModels.DropRow> observeDrops(CensusModels.EntitySpec spec, String variant,
      int trials) {
    if (!spec.instantiable() || trials == 0) {
      return Collections.singletonList(
          new CensusModels.DropRow(-1, -1, "not_applicable", 0, 0, 0, 0, "NA"));
    }
    List<Map<String, Integer>> perTrial = new ArrayList<>(trials);
    Map<String, String> itemNames = new HashMap<>();
    for (int trial = 0; trial < trials; trial++) {
      env.resetArena(na.u.bn);
      lq target = entityOps.spawnVariant(spec, variant, 0.5D, 65.0D, 0.5D);
      if (target instanceof gl) { // EntityFallingSand
        ((gl) target).a = na.F.bn; // blockID = Block.sand.blockID
      }
      OfficialCensusWorld.seedEntityRand(target,
          CensusConfig.DROP_SEED + spec.entityId() * 1000L + trial);
      lq killer = "skeleton-kill".equals(variant)
          ? new dv(env.world) : env.freshPlayer("killer", 1.5D, 65.0D, 0.5D, "none");
      if (target instanceof hl) {
        hl living = (hl) target;
        living.a(killer, living.ab + 100);
      } else {
        target.a(killer, 100);
      }
      Map<String, Integer> trialCounts = new HashMap<>();
      for (Object obj : env.world.b) {
        if (obj instanceof ez && ((ez) obj).a != null) {
          ez dropped = (ez) obj;
          int id = dropped.a.c;
          int meta = dropped.a.h();
          String key = CensusConstants.dropKey(id, meta);
          trialCounts.merge(key, dropped.a.a, Integer::sum);
          ej item = ej.c[id];
          itemNames.put(key, item != null && item.a() != null ? item.a() : "item." + id);
        }
      }
      perTrial.add(trialCounts);
    }
    return CensusConstants.summarizeDrops(trials, perTrial, itemNames);
  }

  CensusModels.KnockbackRow observeKnockback(CensusModels.EntitySpec spec, String variant,
      String scenario) {
    env.resetArena(na.u.bn);
    lq victim = entityOps.spawnVariant(spec, variant, 0.5D, 65.0D, 0.5D);
    if (victim instanceof hl) {
      hl liv = (hl) victim;
      liv.ab = 200;
      liv.bB = 0;
    }
    victim.aS = "cardinal_moving".equals(scenario) ? 0.5D : 0.0D;
    victim.aT = "cardinal_moving".equals(scenario) ? 0.2D : 0.0D;
    victim.aU = 0.0D;
    double ax = -0.5D;
    double az = "diagonal_rest".equals(scenario) ? -0.5D : 0.5D;
    dl attacker = env.freshPlayer("hitter", ax, 65.0D, az, "none");
    boolean damaged = victim.a(attacker, 1);
    return new CensusModels.KnockbackRow(damaged, victim.aS, victim.aT, victim.aU);
  }
}
