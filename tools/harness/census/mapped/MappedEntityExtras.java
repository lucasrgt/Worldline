import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.src.Block;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityFallingSand;
import net.minecraft.src.EntityItem;
import net.minecraft.src.EntityLiving;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.EntitySkeleton;
import net.minecraft.src.Item;

/** RetroMCP mapped implementation of seeded death-drop and knockback probes. */
final class MappedEntityExtras {
  private final MappedCensusWorld env;
  private final MappedEntityOps entityOps;

  MappedEntityExtras(MappedCensusWorld env, MappedEntityOps entityOps) {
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
      env.resetArena(Block.stone.blockID);
      Entity target = entityOps.spawnVariant(spec, variant, 0.5D, 65.0D, 0.5D);
      if (target instanceof EntityFallingSand) {
        ((EntityFallingSand) target).blockID = Block.sand.blockID;
      }
      MappedCensusWorld.seedEntityRand(target,
          CensusConfig.DROP_SEED + spec.entityId() * 1000L + trial);
      Entity killer = "skeleton-kill".equals(variant)
          ? new EntitySkeleton(env.world) : env.freshPlayer("killer", 1.5D, 65.0D, 0.5D, "none");
      if (target instanceof EntityLiving) {
        EntityLiving living = (EntityLiving) target;
        living.attackEntityFrom(killer, living.health + 100);
      } else {
        target.attackEntityFrom(killer, 100);
      }
      Map<String, Integer> trialCounts = new HashMap<>();
      for (Object obj : env.world.loadedEntityList) {
        if (obj instanceof EntityItem && ((EntityItem) obj).item != null) {
          EntityItem dropped = (EntityItem) obj;
          int id = dropped.item.itemID;
          int meta = dropped.item.getItemDamage();
          String key = CensusConstants.dropKey(id, meta);
          trialCounts.merge(key, dropped.item.stackSize, Integer::sum);
          Item item = Item.itemsList[id];
          itemNames.put(key, item != null && item.getItemName() != null
              ? item.getItemName() : "item." + id);
        }
      }
      perTrial.add(trialCounts);
    }
    return CensusConstants.summarizeDrops(trials, perTrial, itemNames);
  }

  CensusModels.KnockbackRow observeKnockback(CensusModels.EntitySpec spec, String variant,
      String scenario) {
    env.resetArena(Block.stone.blockID);
    Entity victim = entityOps.spawnVariant(spec, variant, 0.5D, 65.0D, 0.5D);
    if (victim instanceof EntityLiving) {
      EntityLiving liv = (EntityLiving) victim;
      liv.health = 200;
      liv.field_9083_ac = 0;
    }
    victim.motionX = "cardinal_moving".equals(scenario) ? 0.5D : 0.0D;
    victim.motionY = "cardinal_moving".equals(scenario) ? 0.2D : 0.0D;
    victim.motionZ = 0.0D;
    double ax = -0.5D;
    double az = "diagonal_rest".equals(scenario) ? -0.5D : 0.5D;
    EntityPlayerMP attacker = env.freshPlayer("hitter", ax, 65.0D, az, "none");
    boolean damaged = victim.attackEntityFrom(attacker, 1);
    return new CensusModels.KnockbackRow(damaged, victim.motionX, victim.motionY, victim.motionZ);
  }
}
