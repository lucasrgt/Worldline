import net.minecraft.src.Block;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityArrow;
import net.minecraft.src.EntityCreeper;
import net.minecraft.src.EntityFireball;
import net.minecraft.src.EntityGhast;
import net.minecraft.src.EntityLiving;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.EntitySkeleton;
import net.minecraft.src.EntitySlime;
import net.minecraft.src.EntitySnowball;
import net.minecraft.src.EntityTNTPrimed;
import net.minecraft.src.ItemStack;

/** RetroMCP mapped implementation of entity combat-vs-armor probes. */
final class MappedCombatOps {
  private final MappedCensusWorld env;
  private final MappedEntityOps entityOps;

  MappedCombatOps(MappedCensusWorld env, MappedEntityOps entityOps) {
    this.env = env;
    this.entityOps = entityOps;
  }

  CensusModels.CombatRow observeCombat(CensusModels.EntitySpec spec, String variant,
      int difficulty, String armorTier) {
    env.resetArena(Block.stone.blockID);
    env.world.setWorldTime(18000L);
    env.world.calculateInitialSkylight();
    env.drainLighting();
    env.world.difficultySetting = difficulty;
    EntityPlayerMP player = env.freshPlayer("target", 0.5D, 65.0D, 0.5D, armorTier);
    int armorBefore = player.inventory.getTotalArmorValue();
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
      env.world.difficultySetting = difficulty;
      env.world.setWorldTime(18000L);
      player.isDead = false;
      player.health = 20;
      player.field_9083_ac = 0;
      player.hurtTime = 0;
      player.setLocationAndAngles(0.5D, 65.0D, 0.5D, 0.0F, 0.0F);
      player.motionX = 0.0D;
      player.motionY = 0.0D;
      player.motionZ = 0.0D;
      env.world.entityJoinedWorld(player);
      mode = executeAttack(spec, variant, player, hit);
      int dmg = 20 - player.health;
      hits[hit] = dmg;
      total += dmg;
      if (hit == 0) {
        armorAfterHit1 = player.inventory.getTotalArmorValue();
      }
    }
    int armorAfter10 = player.inventory.getTotalArmorValue();
    int expectedPieces = "none".equals(armorTier) ? 0 : 4;
    int remaining = 0;
    for (ItemStack piece : player.inventory.armorInventory) {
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
          MappedCensusWorld.setBlockSilent(env.world, x, y, z, y <= 64 ? Block.stone.blockID : 0,
              0);
        }
      }
    }
  }

  private String executeAttack(CensusModels.EntitySpec spec, String variant,
      EntityPlayerMP player, int hit) {
    String name = spec.entityName();
    if ("Creeper".equals(name)) {
      EntityCreeper creeper = (EntityCreeper) entityOps.spawnVariant(
          spec, variant, 2.0D, 65.0D, 0.5D);
      CensusReflect.writeInt(creeper, EntityCreeper.class, "timeSinceIgnited", 29);
      creeper.getDataWatcher().updateObject(16, Byte.valueOf((byte) 1));
      CensusReflect.invokeHierarchy(creeper, "attackEntity",
          new Class<?>[] {Entity.class, float.class}, player, 1.5F);
      return "powered".equals(variant) ? "explosion_charged" : "explosion";
    }
    if ("PrimedTnt".equals(name)) {
      EntityTNTPrimed tnt = new EntityTNTPrimed(env.world, 2.0D, 65.5D, 0.5D);
      tnt.fuse = 0;
      tnt.motionX = 0.0D;
      tnt.motionY = 0.0D;
      tnt.motionZ = 0.0D;
      tnt.onUpdate();
      return "explosion";
    }
    if ("Ghast".equals(name)) {
      EntityGhast ghast = new EntityGhast(env.world);
      ghast.setLocationAndAngles(6.0D, 66.0D, 0.5D, 0.0F, 0.0F);
      EntityFireball fb = new EntityFireball(env.world, ghast, -1.0D, 0.0D, 0.0D);
      fb.setPosition(1.5D, 66.0D, 0.5D);
      fb.motionX = -1.5D;
      fb.motionY = 0.0D;
      fb.motionZ = 0.0D;
      fb.onUpdate();
      return "fireball";
    }
    if ("Skeleton".equals(name)) {
      EntitySkeleton skel = new EntitySkeleton(env.world);
      skel.setLocationAndAngles(2.5D, 65.0D, 0.5D, 0.0F, 0.0F);
      EntityArrow arrow = new EntityArrow(env.world, skel);
      arrow.setPosition(1.5D, 66.0D, 0.5D);
      arrow.motionX = -1.5D;
      arrow.motionY = 0.0D;
      arrow.motionZ = 0.0D;
      arrow.onUpdate();
      return "arrow";
    }
    if ("Arrow".equals(name)) {
      EntityArrow arrow = new EntityArrow(env.world, 1.5D, 66.0D, 0.5D);
      arrow.motionX = -1.5D;
      arrow.motionY = 0.0D;
      arrow.motionZ = 0.0D;
      arrow.onUpdate();
      return "arrow";
    }
    if ("Snowball".equals(name)) {
      EntitySnowball ball = new EntitySnowball(env.world, 1.5D, 66.0D, 0.5D);
      ball.motionX = -1.5D;
      ball.motionY = 0.0D;
      ball.motionZ = 0.0D;
      ball.onUpdate();
      return "projectile";
    }
    if ("Slime".equals(name)) {
      EntitySlime slime = (EntitySlime) entityOps.spawnVariant(spec, variant, 0.8D, 65.0D, 0.5D);
      slime.onCollideWithPlayer(player);
      return "collide";
    }
    if ("Player".equals(name)) {
      EntityPlayerMP attacker = env.freshPlayer("attacker", 1.5D, 65.0D, 0.5D, "none");
      attacker.attackTargetEntityWithCurrentItem(player);
      return "player_unarmed";
    }
    Entity attacker = entityOps.spawnVariant(spec, variant, 1.5D, 65.0D, 0.5D);
    MappedCensusWorld.seedEntityRand(attacker, CensusConfig.ENTITY_SEED + hit);
    ((EntityLiving) attacker).attackTime = 0;
    CensusReflect.invokeHierarchy(attacker, "attackEntity",
        new Class<?>[] {Entity.class, float.class}, player, 1.0F);
    return "melee";
  }
}
