import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Official-JAR twin of MappedEntityOps. */
final class OfficialEntityOps {
  private final OfficialCensusWorld env;

  OfficialEntityOps(OfficialCensusWorld env) {
    this.env = env;
  }

  List<CensusModels.EntitySpec> registeredEntities() {
    Map<Integer, Class<?>> byId = new TreeMap<>();
    Map<?, ?> ids = (Map<?, ?>) CensusReflect.read(null, ga.class, "c"); // IDtoClassMapping
    for (Map.Entry<?, ?> entry : ids.entrySet()) {
      byId.put((Integer) entry.getKey(), (Class<?>) entry.getValue());
    }
    Map<Class<?>, String> names = new HashMap<>();
    Map<?, ?> classNames = (Map<?, ?>) CensusReflect.read(null, ga.class, "b"); // classToStringMapping
    for (Map.Entry<?, ?> entry : classNames.entrySet()) {
      names.put((Class<?>) entry.getKey(), (String) entry.getValue());
    }
    List<CensusModels.EntitySpec> specs = new ArrayList<>();
    for (Map.Entry<Integer, Class<?>> entry : byId.entrySet()) {
      Class<?> cls = entry.getValue();
      boolean instantiable = !Modifier.isAbstract(cls.getModifiers());
      boolean living = hl.class.isAssignableFrom(cls); // EntityLiving
      specs.add(new CensusModels.EntitySpec(entry.getKey(), names.get(cls), instantiable,
          living, classify(cls)));
    }
    specs.add(new CensusModels.EntitySpec(-1, "Player", true, true, "player"));
    return specs;
  }

  private static String classify(Class<?> cls) {
    if (ep.class.isAssignableFrom(cls) || ok.class.isAssignableFrom(cls)
        || nb.class.isAssignableFrom(cls)) {
      return "hostile";
    }
    if (ae.class.isAssignableFrom(cls)) { // EntityWaterMob
      return "water";
    }
    if (ao.class.isAssignableFrom(cls)) { // EntityAnimal
      return "passive";
    }
    return hl.class.isAssignableFrom(cls) ? "living" : "object";
  }

  lq spawnVariant(CensusModels.EntitySpec spec, String variant, double x, double y, double z) {
    lq entity;
    if (spec.entityId() < 0) {
      entity = env.freshPlayer("subject", x, y, z, "none");
    } else {
      entity = ga.a(spec.entityName(), env.world); // EntityList.createEntityInWorld
      CensusConfig.require(entity != null, "failed to instantiate " + spec.entityName());
      entity.c(x, y, z, 0.0F, 0.0F);
    }
    applyVariant(entity, variant, x, y, z);
    return entity;
  }

  private void applyVariant(lq entity, String variant, double x, double y, double z) {
    if (entity instanceof nb) {
      int size = "size-1".equals(variant) ? 1 : ("size-2".equals(variant) ? 2 : 4);
      ((nb) entity).e(size); // setSlimeSize
    } else if (entity instanceof eh && "tamed".equals(variant)) {
      eh wolf = (eh) entity;
      wolf.d(true); // setIsTamed
      wolf.a("anchor"); // setOwner
      wolf.ab = 20;
    } else if (entity instanceof ec && "powered".equals(variant)) {
      ((ec) entity).aa().b(17, Byte.valueOf((byte) 1)); // getDataWatcher().updateObject
    } else if (entity instanceof ce && "sheared".equals(variant)) {
      ((ce) entity).a(true); // setSheared
    } else if (entity instanceof oc && "burning".equals(variant)) {
      ((oc) entity).by = 200; // fire
    } else if (entity instanceof pi && "angry".equals(variant)) {
      pi pz = (pi) entity;
      dl attacker = env.freshPlayer("provoker", x + 1.0D, y, z, "none");
      pz.a(attacker, 1); // attackEntityFrom
      pz.m_(); // onUpdate
      pz.c(x, y, z, 0.0F, 0.0F); // setLocationAndAngles
      pz.aS = 0.0D;
      pz.aT = 0.0D;
      pz.aU = 0.0D;
      pz.ba = true;
      pz.ab = 20;
      pz.bB = 0;
    }
  }

  CensusModels.EntityAttrs observeAttrs(CensusModels.EntitySpec spec, String variant) {
    if (!spec.instantiable()) {
      return new CensusModels.EntityAttrs("NA", "NA", "NA", "NA", "NA", "NA", "NA", "NA", "NA",
          "NA", "NA", "NA", "NA");
    }
    env.resetArena(na.u.bn); // Block.stone.blockID
    lq base = spawnVariant(spec, variant, 0.5D, 65.0D, 0.5D);
    String width = Float.toString(base.bj);
    String height = Float.toString(base.bk);
    String eyeHeight = Float.toString(base.t()); // getEyeHeight
    String maxHealth = base instanceof hl ? Integer.toString(((hl) base).ab) : "NA";
    String moveSpeed = base instanceof hl
        ? Float.toString(CensusReflect.readFloat(base, hl.class, "aE")) : "NA";
    boolean immune = CensusReflect.readBoolean(base, lq.class, "bD"); // isImmuneToFire
    String maxSpawn = base instanceof hl ? Integer.toString(((hl) base).l()) : "NA";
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
    env.resetArena(na.u.bn);
    lq entity = spawnVariant(spec, variant, 0.5D, 65.0D, 0.5D);
    hl living = (hl) entity;
    living.ab = 200;
    living.by = 0;
    OfficialCensusWorld.seedEntityRand(entity, CensusConfig.ENTITY_SEED + 77);
    boolean ignited = false;
    for (int tick = 0; tick < 200; tick++) {
      entity.c(0.5D, 65.0D, 0.5D); // setPosition
      entity.aS = 0.0D;
      entity.aT = 0.0D;
      entity.aU = 0.0D;
      entity.ba = true;
      entity.m_(); // onUpdate
      if (entity.by > 0) {
        ignited = true;
      }
    }
    return new int[] {ignited ? 1 : 0, 200 - living.ab};
  }

  private int observeFall(CensusModels.EntitySpec spec, String variant, int dropHeight) {
    env.resetArena(na.u.bn);
    env.world.a(18000L);
    env.world.g();
    env.drainLighting();
    lq entity = spawnVariant(spec, variant, 0.5D, 65.0D + dropHeight, 0.5D);
    hl living = (hl) entity;
    living.ab = 200;
    living.bB = 0;
    entity.by = 0; // fire
    entity.c(0.5D, 65.0D + dropHeight, 0.5D, 0.0F, 0.0F);
    entity.aS = 0.0D;
    entity.aT = 0.0D;
    entity.aU = 0.0D;
    entity.ba = false;
    CensusReflect.writeFloat(entity, lq.class, "bn", 0.0F); // fallDistance
    if (entity instanceof dl) {
      dl player = (dl) entity;
      double y = 65.0D + dropHeight;
      double vy = 0.0D;
      for (int tick = 0; tick < 100; tick++) {
        vy = (vy - 0.08D) * 0.98D;
        double nextY = y + vy;
        boolean landed = nextY <= 65.0D;
        double dy = landed ? 65.0D - y : vy;
        y = landed ? 65.0D : nextY;
        player.c(0.5D, y, 0.5D);
        player.b(dy, landed); // handleFalling
        if (landed) {
          break;
        }
      }
      return 200 - player.ab;
    }
    for (int tick = 0; tick < 100; tick++) {
      entity.aS = 0.0D;
      entity.aU = 0.0D;
      entity.m_();
      if (entity.ba && tick > 0) {
        break;
      }
    }
    return 200 - living.ab;
  }
}
