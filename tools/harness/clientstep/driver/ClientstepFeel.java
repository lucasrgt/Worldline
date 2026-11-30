package net.minecraft.src;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * Per-tick client "feel" observation for {@code client-trace 2}: spawned and live particles,
 * sound event parameters, music and cave ambient countdowns, camera bobbing and hurt tilt,
 * overlays, HUD state (heart shake, hotbar pickup animation, chat ages, achievement toast),
 * held-item equip/swing progress, and TextureFX pixel hashes.
 */
final class ClientstepFeel {
  private static final Object[][] FX_TYPES = {{EntityBubbleFX.class, "bubble"},
      {EntityDiggingFX.class, "digging"}, {EntityExplodeFX.class, "explode"},
      {EntityFlameFX.class, "flame"}, {EntityFootStepFX.class, "footstep"},
      {EntityHeartFX.class, "heart"}, {EntityLavaFX.class, "lava"},
      {EntityNoteFX.class, "note"}, {EntityPickupFX.class, "pickup"},
      {EntityPortalFX.class, "portal"}, {EntityRainFX.class, "rain"},
      {EntityReddustFX.class, "reddust"}, {EntitySlimeFX.class, "slime"},
      {EntitySmokeFX.class, "smoke"}, {EntitySnowShovelFX.class, "snowshovel"},
      {EntitySplashFX.class, "splash"}, {EntityFX.class, "fx"}};
  private static final Object[][] TEXTURE_FX = {{TextureWaterFX.class, "water"},
      {TextureWaterFlowFX.class, "water-flow"}, {TextureLavaFX.class, "lava"},
      {TextureLavaFlowFX.class, "lava-flow"}, {TexturePortalFX.class, "portal"},
      {TextureCompassFX.class, "compass"}, {TextureWatchFX.class, "clock"}};
  private final net.minecraft.client.Minecraft mc;
  private final ClientstepBoundaries.Sound sound;
  private final Effects effects;

  ClientstepFeel(net.minecraft.client.Minecraft mc, ClientstepBoundaries.Sound sound, Effects effects) {
    this.mc = mc;
    this.sound = sound;
    this.effects = effects;
  }

  /** EffectRenderer spy recording every EntityFX added during a tick. */
  static final class Effects extends EffectRenderer {
    final List<String> spawned = new ArrayList<>();
    final boolean feel;
    String spawnTag;
    ClientstepPerception perception;

    Effects(World world, RenderEngine engine, boolean feel) {
      super(world, engine);
      this.feel = feel;
    }

    @Override
    public void addEffect(EntityFX fx) {
      super.addEffect(fx);
      if (perception != null)
        perception.added(spawnTag, fx);
      else if (feel)
        spawned.add("pf " + (spawnTag != null ? spawnTag : fxType(fx)) + " "
            + ClientstepObserver.bits(fx.posX) + " " + ClientstepObserver.bits(fx.posY) + " "
            + ClientstepObserver.bits(fx.posZ) + " " + ClientstepObserver.bits(fx.motionX) + " "
            + ClientstepObserver.bits(fx.motionY) + " " + ClientstepObserver.bits(fx.motionZ));
    }
  }

  static String soundEvent(String name, float x, float y, float z, float volume, float pitch) {
    return "se " + name + " " + ClientstepObserver.bits(x) + " " + ClientstepObserver.bits(y) + " "
        + ClientstepObserver.bits(z) + " " + ClientstepObserver.bits(volume) + " "
        + ClientstepObserver.bits(pitch);
  }

  /**
   * Mirrors the SoundManager.playRandomMusicIfReady countdown without loading OpenAL, as if the
   * music pool were installed and nothing were playing; true when a track would be selected.
   */
  static boolean tickMusic(SoundManager manager, GameSettings settings) {
    if (settings == null || settings.musicVolume == 0.0F)
      return false;
    int ticks = (Integer) ClientstepReflect.get(manager, SoundManager.class,
        "@f:net/minecraft/src/SoundManager:ticksBeforeMusic", int.class);
    if (ticks > 0) {
      ClientstepReflect.set(manager, SoundManager.class,
          "@f:net/minecraft/src/SoundManager:ticksBeforeMusic", int.class, ticks - 1);
      return false;
    }
    Random rand = (Random) ClientstepReflect.get(manager, SoundManager.class,
        "@f:net/minecraft/src/SoundManager:rand", Random.class);
    ClientstepReflect.set(manager, SoundManager.class,
        "@f:net/minecraft/src/SoundManager:ticksBeforeMusic", int.class, rand.nextInt(12000) + 12000);
    return true;
  }

  void observe(ClientstepObserver out) throws IOException {
    particles(out);
    audio(out);
    camera(out);
    hud(out);
    hand(out);
    textures(out);
  }

  private void particles(ClientstepObserver out) throws IOException {
    for (String entry : effects.spawned)
      out.line(entry);
    effects.spawned.clear();
    Object[] layers = (Object[]) ClientstepReflect.get(mc.effectRenderer, EffectRenderer.class,
        "@f:net/minecraft/src/EffectRenderer:fxLayers");
    Map<String, Integer> live = new TreeMap<>();
    for (Object layer : layers)
      for (Object item : (List<?>) layer)
        live.merge(fxType((EntityFX) item), 1, Integer::sum);
    if (live.isEmpty()) {
      out.line("fxt -");
      return;
    }
    StringBuilder text = new StringBuilder("fxt");
    for (Map.Entry<String, Integer> entry : live.entrySet())
      text.append(' ').append(entry.getKey()).append('=').append(entry.getValue());
    out.line(text.toString());
  }

  private void audio(ClientstepObserver out) throws IOException {
    for (String entry : sound.detailed)
      out.line(entry);
    sound.detailed.clear();
    World world = mc.theWorld;
    int music = (Integer) ClientstepReflect.get(sound, SoundManager.class,
        "@f:net/minecraft/src/SoundManager:ticksBeforeMusic", int.class);
    int cave = (Integer) ClientstepReflect.get(world, World.class,
        "@f:net/minecraft/src/World:soundCounter");
    float rain = (Float) ClientstepReflect.get(world, World.class,
        "@f:net/minecraft/src/World:rainingStrength");
    float thunder = (Float) ClientstepReflect.get(world, World.class,
        "@f:net/minecraft/src/World:thunderingStrength");
    out.line("snd music=" + music + " cave=" + cave + " rain=" + ClientstepObserver.bits(rain)
        + " thunder=" + ClientstepObserver.bits(thunder) + " flash=" + world.field_27172_i
        + " bolts=" + world.weatherEffects.size());
  }

  private void camera(ClientstepObserver out) throws IOException {
    EntityPlayerSP player = mc.thePlayer;
    out.line("cam dist=" + ClientstepObserver.bits(player.distanceWalkedModified)
        + " pdist=" + ClientstepObserver.bits(player.prevDistanceWalkedModified)
        + " pcyaw=" + ClientstepObserver.bits(player.field_775_e)
        + " cyaw=" + ClientstepObserver.bits(player.field_774_f)
        + " pcpitch=" + ClientstepObserver.bits(player.cameraPitch)
        + " cpitch=" + ClientstepObserver.bits(player.field_9328_R)
        + " hurt=" + player.hurtTime + "/" + player.maxHurtTime + "@"
        + ClientstepObserver.bits(player.attackedAtYaw));
    ItemStack helmet = player.inventory.armorItemInSlot(3);
    boolean pumpkin = !mc.gameSettings.thirdPersonView && helmet != null
        && helmet.itemID == Block.pumpkin.blockID;
    int sleepTimer = (Integer) ClientstepReflect.get(player, EntityPlayer.class,
        "@f:net/minecraft/src/EntityPlayer:sleepTimer");
    out.line("ovl water=" + flag(player.isInsideOfMaterial(Material.water))
        + " fire=" + flag(player.isBurning()) + " pumpkin=" + flag(pumpkin)
        + " portal=" + flag(player.timeInPortal > 0.0F) + ":"
        + ClientstepObserver.bits(player.prevTimeInPortal) + ":"
        + ClientstepObserver.bits(player.timeInPortal)
        + " wall=" + flag(player.isEntityInsideOpaqueBlock())
        + " sleep=" + flag(player.isPlayerSleeping()) + ":" + sleepTimer);
  }

  private void hud(ClientstepObserver out) throws IOException {
    EntityPlayerSP player = mc.thePlayer;
    StringBuilder anim = new StringBuilder();
    for (int slot = 0; slot < 9; slot++) {
      if (slot > 0)
        anim.append(',');
      ItemStack stack = player.inventory.mainInventory[slot];
      anim.append(stack == null ? 0 : stack.animationsToGo);
    }
    List<?> chat = (List<?>) ClientstepReflect.get(mc.ingameGUI, GuiIngame.class,
        "@f:net/minecraft/src/GuiIngame:chatMessageList");
    out.line("hud shake=" + flag(player.health <= 4) + " anim=" + anim + " chat=" + chat.size());
    for (int index = 0; index < chat.size(); index++) {
      ChatLine line = (ChatLine) chat.get(index);
      out.line("chat " + index + " age=" + line.updateCounter + " " + safe(line.message));
    }
    GuiAchievement toast = mc.guiAchievement;
    Achievement ach = (Achievement) ClientstepReflect.get(toast, GuiAchievement.class,
        "@f:net/minecraft/src/GuiAchievement:theAchievement");
    long start = (Long) ClientstepReflect.get(toast, GuiAchievement.class,
        "@f:net/minecraft/src/GuiAchievement:field_25083_f");
    boolean info = (Boolean) ClientstepReflect.get(toast, GuiAchievement.class,
        "@f:net/minecraft/src/GuiAchievement:field_27103_i");
    String title = (String) ClientstepReflect.get(toast, GuiAchievement.class,
        "@f:net/minecraft/src/GuiAchievement:field_25085_d");
    String text = (String) ClientstepReflect.get(toast, GuiAchievement.class,
        "@f:net/minecraft/src/GuiAchievement:field_25084_e");
    boolean active = ach != null && start != 0L;
    long timer = active ? ClientstepClock.millis() - start : 0L;
    out.line("ach active=" + flag(active) + " info=" + flag(info) + " id="
        + (ach == null ? "-" : Integer.toString(ach.statId)) + " timer=" + timer
        + " | " + safe(title) + " | " + safe(text));
  }

  private void hand(ClientstepObserver out) throws IOException {
    EntityPlayerSP player = mc.thePlayer;
    ItemRenderer renderer = mc.entityRenderer.itemRenderer;
    float equip = (Float) ClientstepReflect.get(renderer, ItemRenderer.class,
        "@f:net/minecraft/src/ItemRenderer:equippedProgress");
    float prevEquip = (Float) ClientstepReflect.get(renderer, ItemRenderer.class,
        "@f:net/minecraft/src/ItemRenderer:prevEquippedProgress");
    out.line("hand equip=" + ClientstepObserver.bits(equip) + " pequip="
        + ClientstepObserver.bits(prevEquip) + " swing="
        + ClientstepObserver.bits(player.swingProgress) + " pswing="
        + ClientstepObserver.bits(player.prevSwingProgress) + " swinging="
        + flag(player.isSwinging) + ":" + player.swingProgressInt);
  }

  private void textures(ClientstepObserver out) throws IOException {
    List<?> list = (List<?>) ClientstepReflect.get(mc.renderEngine, RenderEngine.class,
        "@f:net/minecraft/src/RenderEngine:textureList");
    for (Object item : list) {
      TextureFX fx = (TextureFX) item;
      out.line("tfx " + textureName(fx) + " " + ClientstepObserver.sha(fx.imageData));
    }
  }

  static String fxType(EntityFX fx) {
    Class<?> type = fx.getClass();
    for (Object[] row : FX_TYPES)
      if (type == row[0])
        return (String) row[1];
    return "other";
  }

  private static String textureName(TextureFX fx) {
    Class<?> type = fx.getClass();
    if (type == TextureFlamesFX.class)
      return fx.iconIndex == Block.fire.blockIndexInTexture ? "fire-0" : "fire-1";
    for (Object[] row : TEXTURE_FX)
      if (type == row[0])
        return (String) row[1];
    return "other-" + fx.iconIndex;
  }

  private static String safe(String value) {
    return value == null ? "-" : value.replace('\n', ' ').replace('\r', ' ');
  }

  private static String flag(boolean value) {
    return value ? "1" : "0";
  }
}
