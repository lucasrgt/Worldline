package net.minecraft.src;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Formats mod-used Minecraft 1.2.5 entity, tile-entity, potion, particle-layer, hand/camera,
 * render-hook, and TextureFX trace lines for {@link ClientstepObserver}.
 */
final class ClientstepState {
  private static final String[] TFX_NAMES = {
      "lava", "water", "portal", "compass", "clock", "water-flow", "lava-flow", "fire-0", "fire-1"};
  private final Map<String, String> tileSnapshots = new TreeMap<String, String>();

  void tileEntities(World world, EntityPlayerSP player, int radius, ClientstepObserver out)
      throws IOException {
    double limit = (double) radius * radius;
    Map<String, String> current = new TreeMap<String, String>();
    Map<?, ?> names = (Map<?, ?>) ClientstepReflect.get(
        null, TileEntity.class, "@f:net/minecraft/src/TileEntity:classToNameMap");
    for (Object value : world.loadedTileEntityList) {
      TileEntity tile = (TileEntity) value;
      double dx = tile.xCoord + 0.5D - player.posX;
      double dy = tile.yCoord + 0.5D - player.posY;
      double dz = tile.zCoord + 0.5D - player.posZ;
      if (dx * dx + dy * dy + dz * dz > limit) {
        continue;
      }
      NBTTagCompound tag = new NBTTagCompound();
      tile.writeToNBT(tag);
      String key = tile.xCoord + " " + tile.yCoord + " " + tile.zCoord;
      String raw = (String) names.get(tile.getClass());
      current.put(key, (raw == null ? "other" : ClientstepModTrace.safeToken(raw)) + " "
          + ClientstepNbt.hash(tag));
    }
    for (String removed : new ArrayList<String>(tileSnapshots.keySet())) {
      if (!current.containsKey(removed)) {
        tileSnapshots.remove(removed);
        out.line("te- " + removed);
      }
    }
    for (Map.Entry<String, String> entry : current.entrySet()) {
      String prev = tileSnapshots.get(entry.getKey());
      if (!entry.getValue().equals(prev)) {
        tileSnapshots.put(entry.getKey(), entry.getValue());
        out.line("te " + entry.getKey() + " " + entry.getValue());
      }
    }
  }

  static void entities(World world, EntityPlayerSP player, int radius, int trace,
      boolean modded, ClientstepObserver out) throws IOException {
    double limit = (double) radius * radius;
    for (Object value : world.loadedEntityList) {
      Entity entity = (Entity) value;
      if (entity == player || entity.getDistanceSqToEntity(player) > limit) {
        continue;
      }
      String extra = entityExtra(entity, trace);
      String nbt = modded && hasTypedNbt(entity)
          ? ClientstepModTrace.entityNbtSuffix(entity) : "";
      out.line("e " + entity.entityId + " " + ClientstepObserver.name(entity) + " "
          + ClientstepObserver.bits(entity.posX) + " " + ClientstepObserver.bits(entity.posY) + " "
          + ClientstepObserver.bits(entity.posZ) + " " + ClientstepObserver.bits(entity.motionX)
          + " " + ClientstepObserver.bits(entity.motionY) + " "
          + ClientstepObserver.bits(entity.motionZ) + extra
          + (entity.riddenByEntity != null ? " rider=" + entity.riddenByEntity.entityId : "")
          + nbt);
    }
  }

  private static boolean hasTypedNbt(Entity entity) {
    return !(entity instanceof EntityItem || entity instanceof EntityXPOrb
        || entity instanceof EntityPotion || entity instanceof EntityMinecart);
  }

  private static String entityExtra(Entity entity, int trace) {
    if (entity instanceof EntityItem) {
      EntityItem drop = (EntityItem) entity;
      return " item=" + ClientstepObserver.stack(drop.item) + " age=" + drop.age
          + (trace >= 2 ? " hover=" + ClientstepObserver.bits(drop.field_804_d) : "");
    }
    if (entity instanceof EntityXPOrb) {
      EntityXPOrb orb = (EntityXPOrb) entity;
      return " xp=" + orb.getXpValue() + " age=" + orb.xpOrbAge;
    }
    if (entity instanceof EntityPotion) {
      return " potion=" + ((EntityPotion) entity).getPotionDamage();
    }
    if (entity instanceof EntityMinecart) {
      EntityMinecart cart = (EntityMinecart) entity;
      int fuel = ((Integer) ClientstepReflect.get(
          cart, EntityMinecart.class, "@f:net/minecraft/src/EntityMinecart:fuel")).intValue();
      return " type=" + cart.minecartType + " fuel=" + fuel;
    }
    if (entity instanceof EntityLiving) {
      EntityLiving living = (EntityLiving) entity;
      String fx = potions(living);
      return " hp=" + living.getHealth() + (fx.equals("-") ? "" : " fx=" + fx);
    }
    return "";
  }

  static void observeModClientState(net.minecraft.client.Minecraft mc, EntityPlayerSP player,
      ClientstepScript script, ClientstepFrame frame, ClientstepObserver out) throws IOException {
    Object[] layers = (Object[]) ClientstepReflect.get(
        mc.effectRenderer, EffectRenderer.class, "@f:net/minecraft/src/EffectRenderer:fxLayers");
    Map<String, Integer> fxCounts = new TreeMap<String, Integer>();
    for (Object layer : layers) {
      for (Object item : (List<?>) layer) {
        String fxType = fxTypeName(item.getClass());
        Integer prev = fxCounts.get(fxType);
        fxCounts.put(fxType, Integer.valueOf(prev == null ? 1 : prev.intValue() + 1));
      }
    }
    StringBuilder fxt = new StringBuilder("fxt");
    if (fxCounts.isEmpty()) {
      fxt.append(" -");
    } else {
      for (Map.Entry<String, Integer> e : fxCounts.entrySet()) {
        fxt.append(' ').append(e.getKey()).append('=').append(e.getValue());
      }
    }
    out.line(fxt.toString());
    float equip = ((Float) ClientstepReflect.get(mc.entityRenderer.itemRenderer, ItemRenderer.class,
        "@f:net/minecraft/src/ItemRenderer:equippedProgress")).floatValue();
    float pEquip = ((Float) ClientstepReflect.get(mc.entityRenderer.itemRenderer,
        ItemRenderer.class, "@f:net/minecraft/src/ItemRenderer:prevEquippedProgress")).floatValue();
    out.line("hand equip=" + ClientstepObserver.bits(equip)
        + " pequip=" + ClientstepObserver.bits(pEquip)
        + " swing=" + ClientstepObserver.bits(player.swingProgress)
        + " pswing=" + ClientstepObserver.bits(player.prevSwingProgress)
        + " swinging=" + ClientstepObserver.flag(player.isSwinging) + ":"
        + player.swingProgressInt);
    out.line("cam dist=" + ClientstepObserver.bits(player.distanceWalkedModified)
        + " pdist=" + ClientstepObserver.bits(player.prevDistanceWalkedModified)
        + " pcyaw=" + ClientstepObserver.bits(player.prevCameraYaw)
        + " cyaw=" + ClientstepObserver.bits(player.cameraYaw)
        + " pcpitch=" + ClientstepObserver.bits(player.prevCameraPitch)
        + " cpitch=" + ClientstepObserver.bits(player.cameraPitch));
    if (script.render.equals("frames")) {
      out.line("rf ents=" + frame.entitiesRendered + " tiles=" + frame.tileEntitiesCount);
    }
    List<?> tfxList = (List<?>) ClientstepReflect.get(
        mc.renderEngine, RenderEngine.class, "@f:net/minecraft/src/RenderEngine:textureList");
    for (int i = 0; i < tfxList.size(); i++) {
      TextureFX fx = (TextureFX) tfxList.get(i);
      String label = i < TFX_NAMES.length ? TFX_NAMES[i] : "fx-" + i;
      out.line("tfx " + label + " " + ClientstepNbt.sha(fx.imageData));
    }
  }

  static String potions(EntityLiving living) {
    Map<?, ?> map = (Map<?, ?>) ClientstepReflect.get(
        living, EntityLiving.class, "@f:net/minecraft/src/EntityLiving:activePotionsMap");
    if (map == null || map.isEmpty()) {
      return "-";
    }
    TreeMap<Integer, PotionEffect> sorted = new TreeMap<Integer, PotionEffect>();
    for (Object value : map.values()) {
      PotionEffect eff = (PotionEffect) value;
      sorted.put(Integer.valueOf(eff.getPotionID()), eff);
    }
    StringBuilder sb = new StringBuilder();
    for (PotionEffect eff : sorted.values()) {
      if (sb.length() > 0) {
        sb.append(',');
      }
      sb.append(eff.getPotionID()).append(':').append(eff.getAmplifier()).append(':')
          .append(eff.getDuration());
    }
    return sb.toString();
  }

  private static String fxTypeName(Class<?> type) {
    if (type == EntityFlameFX.class) { return "flame"; }
    if (type == EntityReddustFX.class) { return "reddust"; }
    if (type == EntitySpellParticleFX.class) { return "spell"; }
    if (type == EntitySmokeFX.class) { return "smoke"; }
    if (type == EntityDiggingFX.class) { return "digging"; }
    if (type == EntityPickupFX.class) { return "pickup"; }
    if (type == EntityPortalFX.class) { return "portal"; }
    if (type == EntityBubbleFX.class) { return "bubble"; }
    if (type == EntitySplashFX.class) { return "splash"; }
    if (type == EntityExplodeFX.class) { return "explode"; }
    if (type == EntityHeartFX.class) { return "heart"; }
    if (type == EntityCritFX.class) { return "crit"; }
    if (type == EntityCrit2FX.class) { return "crit2"; }
    if (type == EntityEnchantmentTableParticleFX.class) { return "enchant"; }
    return "fx";
  }
}
