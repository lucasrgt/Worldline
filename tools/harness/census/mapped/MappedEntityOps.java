import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.src.Block;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityAnimal;
import net.minecraft.src.EntityCreeper;
import net.minecraft.src.EntityFlying;
import net.minecraft.src.EntityList;
import net.minecraft.src.EntityLiving;
import net.minecraft.src.EntityMob;
import net.minecraft.src.EntityPig;
import net.minecraft.src.EntityPigZombie;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.EntitySheep;
import net.minecraft.src.EntitySlime;
import net.minecraft.src.EntityWaterMob;
import net.minecraft.src.EntityWolf;

/** RetroMCP mapped implementation of entity registry, spawning, attributes, daylight, and fall. */
final class MappedEntityOps {
  private final MappedCensusWorld env;

  MappedEntityOps(MappedCensusWorld env) {
    this.env = env;
  }

  List<CensusModels.EntitySpec> registeredEntities() {
    Map<Integer, Class<?>> byId = new TreeMap<>();
    Map<?, ?> ids = (Map<?, ?>) CensusReflect.read(null, EntityList.class, "IDtoClassMapping");
    for (Map.Entry<?, ?> entry : ids.entrySet()) {
      byId.put((Integer) entry.getKey(), (Class<?>) entry.getValue());
    }
    Map<Class<?>, String> names = new HashMap<>();
    Map<?, ?> classNames = (Map<?, ?>) CensusReflect.read(null, EntityList.class, "classToStringMapping");
    for (Map.Entry<?, ?> entry : classNames.entrySet()) {
      names.put((Class<?>) entry.getKey(), (String) entry.getValue());
    }
    List<CensusModels.EntitySpec> specs = new ArrayList<>();
    for (Map.Entry<Integer, Class<?>> entry : byId.entrySet()) {
      Class<?> cls = entry.getValue();
      boolean instantiable = !Modifier.isAbstract(cls.getModifiers());
      boolean living = EntityLiving.class.isAssignableFrom(cls);
      specs.add(new CensusModels.EntitySpec(entry.getKey(), names.get(cls), instantiable,
          living, classify(cls)));
    }
    specs.add(new CensusModels.EntitySpec(-1, "Player", true, true, "player"));
    return specs;
  }

  private static String classify(Class<?> cls) {
    if (EntityMob.class.isAssignableFrom(cls) || EntityFlying.class.isAssignableFrom(cls)
        || EntitySlime.class.isAssignableFrom(cls)) {
      return "hostile";
    }
    if (EntityWaterMob.class.isAssignableFrom(cls)) {
      return "water";
    }
    if (EntityAnimal.class.isAssignableFrom(cls)) {
      return "passive";
    }
    return EntityLiving.class.isAssignableFrom(cls) ? "living" : "object";
  }

  Entity spawnVariant(CensusModels.EntitySpec spec, String variant, double x, double y, double z) {
    Entity entity;
    if (spec.entityId() < 0) {
      entity = env.freshPlayer("subject", x, y, z, "none");
    } else {
      entity = EntityList.createEntityInWorld(spec.entityName(), env.world);
      CensusConfig.require(entity != null, "failed to instantiate " + spec.entityName());
      entity.setLocationAndAngles(x, y, z, 0.0F, 0.0F);
    }
    applyVariant(entity, variant, x, y, z);
    return entity;
  }

  private void applyVariant(Entity entity, String variant, double x, double y, double z) {
    if (entity instanceof EntitySlime) {
      int size = "size-1".equals(variant) ? 1 : ("size-2".equals(variant) ? 2 : 4);
      ((EntitySlime) entity).setSlimeSize(size);
    } else if (entity instanceof EntityWolf && "tamed".equals(variant)) {
      EntityWolf wolf = (EntityWolf) entity;
      wolf.setIsTamed(true);
      wolf.setOwner("anchor");
      wolf.health = 20;
    } else if (entity instanceof EntityCreeper && "powered".equals(variant)) {
      ((EntityCreeper) entity).getDataWatcher().updateObject(17, Byte.valueOf((byte) 1));
    } else if (entity instanceof EntitySheep && "sheared".equals(variant)) {
      ((EntitySheep) entity).setSheared(true);
    } else if (entity instanceof EntityPig && "burning".equals(variant)) {
      ((EntityPig) entity).fire = 200;
    } else if (entity instanceof EntityPigZombie && "angry".equals(variant)) {
      EntityPigZombie pz = (EntityPigZombie) entity;
      EntityPlayerMP attacker = env.freshPlayer("provoker", x + 1.0D, y, z, "none");
      pz.attackEntityFrom(attacker, 1);
      pz.onUpdate();
      pz.setLocationAndAngles(x, y, z, 0.0F, 0.0F);
      pz.motionX = 0.0D;
      pz.motionY = 0.0D;
      pz.motionZ = 0.0D;
      pz.onGround = true;
      pz.health = 20;
      pz.field_9083_ac = 0;
    }
  }

  CensusModels.EntityAttrs observeAttrs(CensusModels.EntitySpec spec, String variant) {
    if (!spec.instantiable()) {
      return new CensusModels.EntityAttrs("NA", "NA", "NA", "NA", "NA", "NA", "NA", "NA", "NA",
          "NA", "NA", "NA", "NA");
    }
    env.resetArena(Block.stone.blockID);
    Entity base = spawnVariant(spec, variant, 0.5D, 65.0D, 0.5D);
    String width = Float.toString(base.width);
    String height = Float.toString(base.height);
    String eyeHeight = Float.toString(base.getEyeHeight());
    String maxHealth = base instanceof EntityLiving
        ? Integer.toString(((EntityLiving) base).health) : "NA";
    String moveSpeed = base instanceof EntityLiving
        ? Float.toString(CensusReflect.readFloat(base, EntityLiving.class, "moveSpeed")) : "NA";
    boolean immune = CensusReflect.readBoolean(base, Entity.class, "isImmuneToFire");
    String maxSpawn = base instanceof EntityLiving
        ? Integer.toString(((EntityLiving) base).getMaxSpawnedInChunk()) : "NA";
    int[] daylight = observeDaylight(spec, variant);
    String ignited = spec.living() ? Boolean.toString(daylight[0] > 0) : "NA";
    String fireDmg = spec.living() ? Integer.toString(daylight[1]) : "NA";
    String burns = spec.living() ? Boolean.toString(daylight[0] > 0 && daylight[1] > 0) : "NA";
    String fall3 = spec.living() ? Integer.toString(observeFall(spec, variant, 3)) : "NA";
    String fall6 = spec.living() ? Integer.toString(observeFall(spec, variant, 6)) : "NA";
    String fall10 = spec.living() ? Integer.toString(observeFall(spec, variant, 10)) : "NA";
    return new CensusModels.EntityAttrs(width, height, eyeHeight, maxHealth, moveSpeed,
        Boolean.toString(immune), ignited, fireDmg, burns, maxSpawn, fall3, fall6, fall10);
  }

  private int[] observeDaylight(CensusModels.EntitySpec spec, String variant) {
    if (!spec.living()) {
      return new int[] {0, 0};
    }
    env.resetArena(Block.stone.blockID);
    Entity entity = spawnVariant(spec, variant, 0.5D, 65.0D, 0.5D);
    EntityLiving living = (EntityLiving) entity;
    living.health = 200;
    living.fire = 0;
    MappedCensusWorld.seedEntityRand(entity, CensusConfig.ENTITY_SEED + 77);
    boolean ignited = false;
    for (int tick = 0; tick < 200; tick++) {
      entity.setPosition(0.5D, 65.0D, 0.5D);
      entity.motionX = 0.0D;
      entity.motionY = 0.0D;
      entity.motionZ = 0.0D;
      entity.onGround = true;
      entity.onUpdate();
      if (entity.fire > 0) {
        ignited = true;
      }
    }
    return new int[] {ignited ? 1 : 0, 200 - living.health};
  }

  private int observeFall(CensusModels.EntitySpec spec, String variant, int dropHeight) {
    env.resetArena(Block.stone.blockID);
    env.world.setWorldTime(18000L);
    env.world.calculateInitialSkylight();
    env.drainLighting();
    Entity entity = spawnVariant(spec, variant, 0.5D, 65.0D + dropHeight, 0.5D);
    EntityLiving living = (EntityLiving) entity;
    living.health = 200;
    living.field_9083_ac = 0;
    entity.fire = 0;
    entity.setLocationAndAngles(0.5D, 65.0D + dropHeight, 0.5D, 0.0F, 0.0F);
    entity.motionX = 0.0D;
    entity.motionY = 0.0D;
    entity.motionZ = 0.0D;
    entity.onGround = false;
    CensusReflect.writeFloat(entity, Entity.class, "fallDistance", 0.0F);
    if (entity instanceof EntityPlayerMP) {
      EntityPlayerMP player = (EntityPlayerMP) entity;
      double y = 65.0D + dropHeight;
      double vy = 0.0D;
      for (int tick = 0; tick < 100; tick++) {
        vy = (vy - 0.08D) * 0.98D;
        double nextY = y + vy;
        boolean landed = nextY <= 65.0D;
        double dy = landed ? 65.0D - y : vy;
        y = landed ? 65.0D : nextY;
        player.setPosition(0.5D, y, 0.5D);
        player.handleFalling(dy, landed);
        if (landed) {
          break;
        }
      }
      return 200 - player.health;
    }
    for (int tick = 0; tick < 100; tick++) {
      entity.motionX = 0.0D;
      entity.motionZ = 0.0D;
      entity.onUpdate();
      if (entity.onGround && tick > 0) {
        break;
      }
    }
    return 200 - living.health;
  }
}
