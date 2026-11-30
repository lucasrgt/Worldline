package net.minecraft.src;

import java.io.IOException;

/**
 * Per-tick living-entity animation state observation for Minecraft 1.2.5 ({@code client-trace 3}).
 * Emits one {@code a} line per {@link EntityLiving} within {@code entity-radius} in
 * {@code loadedEntityList} order, including 1.2.5 head yaw, sheep grass-eating timer, villager
 * profession, enderman carried block, and mod-used entity species animation fields.
 */
final class ClientstepAnim {
  private ClientstepAnim() {
  }

  static void observe(ClientstepObserver out, World world, EntityPlayerSP player, int radius)
      throws IOException {
    double limit = (double) radius * radius;
    for (Object value : world.loadedEntityList) {
      if (!(value instanceof EntityLiving)) {
        continue;
      }
      EntityLiving living = (EntityLiving) value;
      if (living != player && living.getDistanceSqToEntity(player) > limit) {
        continue;
      }
      out.line(format(living));
    }
  }

  private static String format(EntityLiving living) {
    StringBuilder line = new StringBuilder("a ").append(living.entityId).append(' ')
        .append(ClientstepObserver.name(living))
        .append(" swing=").append(ClientstepObserver.bits(living.field_703_S))
        .append(" limb=").append(ClientstepObserver.bits(living.field_704_R))
        .append(" plimb=").append(ClientstepObserver.bits(living.field_705_Q))
        .append(" body=").append(ClientstepObserver.bits(living.renderYawOffset))
        .append(" head=").append(ClientstepObserver.bits(living.rotationYawHead))
        .append(" yaw=").append(ClientstepObserver.bits(living.rotationYaw))
        .append(" pitch=").append(ClientstepObserver.bits(living.rotationPitch))
        .append(" hurt=").append(living.hurtTime)
        .append(" death=").append(living.deathTime);
    species(living, line);
    return line.toString();
  }

  private static void species(EntityLiving living, StringBuilder line) {
    if (living instanceof EntitySheep) {
      EntitySheep sheep = (EntitySheep) living;
      int graze = ((Integer) ClientstepReflect.get(
          sheep, EntitySheep.class, "@f:net/minecraft/src/EntitySheep:sheepTimer")).intValue();
      line.append(" sheared=").append(ClientstepObserver.flag(sheep.getSheared()))
          .append(" color=").append(sheep.getFleeceColor())
          .append(" graze=").append(graze);
    } else if (living instanceof EntityWolf) {
      wolf((EntityWolf) living, line);
    } else if (living instanceof EntityCreeper) {
      EntityCreeper creeper = (EntityCreeper) living;
      int state = creeper.getDataWatcher().getWatchableObjectByte(16);
      line.append(" fuse=").append(creeper.timeSinceIgnited).append(':')
          .append(creeper.lastActiveTime)
          .append(" state=").append(state)
          .append(" power=").append(ClientstepObserver.flag(creeper.getPowered()))
          .append(" flash=").append(ClientstepObserver.bits(creeper.setCreeperFlashTime(0F)));
    } else if (living instanceof EntityChicken) {
      EntityChicken chicken = (EntityChicken) living;
      line.append(" wing=").append(ClientstepObserver.bits(chicken.field_752_b))
          .append(" pwing=").append(ClientstepObserver.bits(chicken.field_756_e))
          .append(" dest=").append(ClientstepObserver.bits(chicken.destPos))
          .append(" pdest=").append(ClientstepObserver.bits(chicken.field_757_d))
          .append(" wspd=").append(ClientstepObserver.bits(chicken.field_755_h))
          .append(" egg=").append(chicken.timeUntilNextEgg);
    } else if (living instanceof EntityVillager) {
      EntityVillager villager = (EntityVillager) living;
      line.append(" prof=").append(villager.getProfession())
          .append(" age=").append(villager.getGrowingAge());
    } else if (living instanceof EntityEnderman) {
      EntityEnderman enderman = (EntityEnderman) living;
      line.append(" carry=").append(enderman.getCarried()).append(':')
          .append(enderman.getCarryingData());
    } else if (living instanceof EntitySlime) {
      EntitySlime slime = (EntitySlime) living;
      line.append(" size=").append(slime.getSlimeSize())
          .append(" squish=").append(ClientstepObserver.bits(slime.field_768_a)).append(':')
          .append(ClientstepObserver.bits(slime.field_767_b));
    } else if (living instanceof EntitySquid) {
      EntitySquid squid = (EntitySquid) living;
      line.append(" spitch=").append(ClientstepObserver.bits(squid.field_21089_a)).append(':')
          .append(ClientstepObserver.bits(squid.field_21088_b))
          .append(" syaw=").append(ClientstepObserver.bits(squid.field_21087_c))
          .append(" tent=").append(ClientstepObserver.bits(squid.tentacleAngle)).append(':')
          .append(ClientstepObserver.bits(squid.lastTentacleAngle));
    } else if (living instanceof EntitySpider) {
      EntitySpider spider = (EntitySpider) living;
      line.append(" climb=").append(ClientstepObserver.flag(spider.isOnLadder())).append(':')
          .append(ClientstepObserver.flag(spider.isCollidedHorizontally));
    } else if (living instanceof EntityPig) {
      EntityPig pig = (EntityPig) living;
      line.append(" saddle=").append(ClientstepObserver.flag(pig.getSaddled()));
    } else if (living instanceof EntityGhast) {
      EntityGhast ghast = (EntityGhast) living;
      int face = ghast.getDataWatcher().getWatchableObjectByte(16);
      line.append(" atk=").append(ghast.attackCounter).append(':')
          .append(ghast.prevAttackCounter).append(" face=").append(face);
    }
  }

  private static void wolf(EntityWolf wolf, StringBuilder line) {
    float tilt = ((Float) ClientstepReflect.get(
        wolf, EntityWolf.class, "@f:net/minecraft/src/EntityWolf:field_25048_b")).floatValue();
    float prevTilt = ((Float) ClientstepReflect.get(
        wolf, EntityWolf.class, "@f:net/minecraft/src/EntityWolf:field_25054_c")).floatValue();
    boolean shaking = ((Boolean) ClientstepReflect.get(
        wolf, EntityWolf.class, "@f:net/minecraft/src/EntityWolf:field_25052_g")).booleanValue();
    float shakeTime = ((Float) ClientstepReflect.get(
        wolf, EntityWolf.class, "@f:net/minecraft/src/EntityWolf:timeWolfIsShaking")).floatValue();
    float prevShake = ((Float) ClientstepReflect.get(wolf, EntityWolf.class,
        "@f:net/minecraft/src/EntityWolf:prevTimeWolfIsShaking")).floatValue();
    line.append(" tail=").append(ClientstepObserver.bits(wolf.getTailRotation()))
        .append(" whp=").append(wolf.getDataWatcher().getWatchableObjectInt(18))
        .append(" sit=").append(ClientstepObserver.flag(wolf.isSitting()))
        .append(" tame=").append(ClientstepObserver.flag(wolf.isTamed()))
        .append(" angry=").append(ClientstepObserver.flag(wolf.isAngry()))
        .append(" tilt=").append(ClientstepObserver.bits(tilt)).append(':')
        .append(ClientstepObserver.bits(prevTilt))
        .append(" shake=").append(ClientstepObserver.flag(wolf.getWolfShaking())).append(':')
        .append(ClientstepObserver.flag(shaking)).append(':')
        .append(ClientstepObserver.bits(shakeTime)).append(':')
        .append(ClientstepObserver.bits(prevShake));
  }
}
