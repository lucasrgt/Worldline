package net.minecraft.src;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Writes {@code client-trace 1..3} observations for Minecraft 1.2.5 scoped to mod-used client
 * surfaces. Delegates Anvil chunks to {@link ClientstepChunks}, entity/tile/render state to
 * {@link ClientstepState}, and entity animations to {@link ClientstepAnim}.
 */
final class ClientstepObserver implements AutoCloseable {
  private static final Object[][] SCREENS = {
      {GuiInventory.class, "inventory"}, {GuiCrafting.class, "crafting"},
      {GuiChest.class, "chest"}, {GuiFurnace.class, "furnace"},
      {GuiDispenser.class, "dispenser"}, {GuiEnchantment.class, "enchant"},
      {GuiBrewingStand.class, "brewing"}, {GuiContainerCreative.class, "creative"},
      {GuiGameOver.class, "gameover"}, {GuiIngameMenu.class, "menu"},
      {GuiEditSign.class, "sign"}, {GuiChat.class, "chat"}, {GuiSleepMP.class, "sleep"},
      {GuiMainMenu.class, "mainmenu"}, {GuiSelectWorld.class, "selectworld"},
      {GuiConnecting.class, "connecting"}, {GuiDownloadTerrain.class, "terrain"},
      {GuiDisconnected.class, "connectfailed"}};
  private static final Object[][] ENTITIES = {
      {EntityPlayerSP.class, "PlayerSP"}, {EntityLightningBolt.class, "LightningBolt"},
      {EntityFishHook.class, "FishHook"}, {EntityPotion.class, "ThrownPotion"},
      {EntityOtherPlayerMP.class, "OtherPlayerMP"}};

  private final net.minecraft.client.Minecraft mc;
  private final ClientstepScript script;
  private final ClientstepBoundaries.Sound sound;
  private final ClientstepBoundaries.Recorder recorder;
  private final ClientstepFrame frame;
  private final ClientstepModTrace modTrace;
  private final BufferedWriter out;
  private final ClientstepChunks chunks;
  private final ClientstepState state = new ClientstepState();
  private String inventory = "";
  private String dig = "";
  private String ray;
  private long lines;
  ClientstepConnect connect;

  ClientstepObserver(net.minecraft.client.Minecraft mc, ClientstepScript script, Path trace,
      ClientstepBoundaries.Sound sound, ClientstepBoundaries.Recorder recorder,
      ClientstepFrame frame, ClientstepModTrace modTrace) throws IOException {
    this.mc = mc;
    this.script = script;
    this.sound = sound;
    this.sound.observeParams = script.observeSoundParams;
    this.recorder = recorder;
    this.frame = frame;
    this.modTrace = modTrace;
    this.chunks = new ClientstepChunks(mc);
    this.out = Files.newBufferedWriter(trace, StandardCharsets.UTF_8);
  }

  void line(String text) throws IOException {
    out.write(text);
    out.write('\n');
    lines++;
  }

  void captureRay() {
    MovingObjectPosition hit = mc.objectMouseOver;
    if (hit == null) {
      ray = "r -";
    } else if (hit.typeOfHit == EnumMovingObjectType.TILE) {
      ray = "r b " + hit.blockX + " " + hit.blockY + " " + hit.blockZ + " "
          + hit.sideHit + " " + vec(hit.hitVec);
    } else {
      ray = "r e " + hit.entityHit.entityId + " " + vec(hit.hitVec);
    }
  }

  void observe(String head, int tick) throws IOException {
    World world = mc.theWorld;
    EntityPlayerSP player = mc.thePlayer;
    if (world == null) { // a menu tick of a rejoin: no world, no player
      line(head + " time=- rng=- math=" + Long.toHexString(ClientstepReflect.state(ClientstepReflect.math()))
          + " display=" + ClientstepRandom.displayCalls() + " next-id=" + nextEntityId()
          + " entities=- tiles=- screen=" + screen() + " focus=" + (mc.inGameHasFocus ? 1 : 0) + " dim=-"
          + (script.render.equals("frames") ? " renders=" + WorldRenderer.chunksUpdated : ""));
      ray = null;
      events();
      if (connect != null) {
        connect.observe(this, null, null, script.radius);
      }
      return;
    }
    line(head + " time=" + world.getWorldTime()
        + " rng=" + Long.toHexString(ClientstepReflect.state(world.rand))
        + " math=" + Long.toHexString(ClientstepReflect.state(ClientstepReflect.math()))
        + " display=" + ClientstepRandom.displayCalls()
        + " next-id=" + nextEntityId()
        + " entities=" + world.loadedEntityList.size()
        + " tiles=" + world.loadedTileEntityList.size()
        + " screen=" + screen()
        + " focus=" + (mc.inGameHasFocus ? 1 : 0)
        + " dim=" + player.dimension
        + (script.render.equals("frames") ? " renders=" + WorldRenderer.chunksUpdated : ""));
    observePlayer(player);
    inventory(player);
    if (modTrace != null) {
      modTrace.observeTiles(world, this);
    } else {
      state.tileEntities(world, player, script.radius, this);
    }
    if (ray == null) {
      captureRay();
    }
    line(ray);
    ray = null;
    dig();
    ClientstepState.entities(world, player, script.radius, script.trace, modTrace != null, this);
    chunks.blocks(world, this);
    events();
    if (script.trace >= 2) {
      ClientstepState.observeModClientState(mc, player, script, frame, this);
    }
    if (script.trace >= 3) {
      ClientstepAnim.observe(this, world, player, script.radius);
    }
    if (tick >= 0 && (tick % script.digestEvery == 0 || tick == script.ticks)) {
      chunks.digest(tick, this);
    }
    if (connect != null) {
      connect.observe(this, world, player, script.radius);
    }
  }

  private void observePlayer(EntityPlayerSP player) throws IOException {
    FoodStats fs = player.getFoodStats();
    float exh = ((Float) ClientstepReflect.get(
        fs, FoodStats.class, "@f:net/minecraft/src/FoodStats:foodExhaustionLevel")).floatValue();
    int fTimer = ((Integer) ClientstepReflect.get(
        fs, FoodStats.class, "@f:net/minecraft/src/FoodStats:foodTimer")).intValue();
    int fire = ((Integer) ClientstepReflect.get(
        player, Entity.class, "@f:net/minecraft/src/Entity:fire")).intValue();
    int sleep = ((Integer) ClientstepReflect.get(
        player, EntityPlayer.class, "@f:net/minecraft/src/EntityPlayer:sleepTimer")).intValue();
    PlayerCapabilities cap = player.capabilities;
    String fx = ClientstepState.potions(player);
    line("p " + bits(player.posX) + " " + bits(player.posY) + " " + bits(player.posZ) + " "
        + bits(player.motionX) + " " + bits(player.motionY) + " " + bits(player.motionZ) + " "
        + bits(player.rotationYaw) + " " + bits(player.rotationPitch)
        + " g=" + flag(player.onGround) + " fall=" + bits(player.fallDistance)
        + " hp=" + player.getHealth() + " air=" + player.getAir() + " fire=" + fire
        + " hurt=" + player.hurtTime + " sneak=" + flag(player.isSneaking())
        + " sprint=" + flag(player.isSprinting())
        + " ride=" + (player.ridingEntity == null
            ? "-" : Integer.toString(player.ridingEntity.entityId))
        + " sleep=" + flag(player.isPlayerSleeping()) + ":" + sleep
        + " portal=" + bits(player.timeInPortal) + " dead=" + flag(player.isDead)
        + " food=" + fs.getFoodLevel() + ":" + bits(fs.getSaturationLevel()) + ":"
        + bits(exh) + ":" + fTimer
        + " xp=" + player.experienceLevel + ":" + player.experienceTotal + ":"
        + bits(player.experience)
        + " cap=" + flag(cap.disableDamage) + flag(cap.isFlying)
        + flag(cap.allowFlying) + flag(cap.isCreativeMode)
        + (fx.equals("-") ? "" : " fx=" + fx));
  }

  private void inventory(EntityPlayerSP player) throws IOException {
    StringBuilder text = new StringBuilder();
    InventoryPlayer inv = player.inventory;
    for (ItemStack stack : inv.mainInventory) {
      text.append(stack(stack)).append(' ');
    }
    text.append('|');
    for (ItemStack stack : inv.armorInventory) {
      text.append(' ').append(stack(stack));
    }
    text.append(" | cursor ").append(stack(inv.getItemStack()));
    Container open = player.craftingInventory;
    if (open != null) {
      text.append(" | window ").append(open.windowId);
      for (Object slot : open.inventorySlots) {
        text.append(' ').append(stack(((Slot) slot).getStack()));
      }
      if (open instanceof ContainerEnchantment) {
        int[] lvls = ((ContainerEnchantment) open).enchantLevels;
        text.append(" | ench ").append(lvls[0]).append(',').append(lvls[1])
            .append(',').append(lvls[2]);
      }
    }
    String value = text.toString();
    line("inv slot=" + inv.currentItem + " hash=" + ClientstepNbt.sha(value).substring(0, 16));
    if (!value.equals(inventory)) {
      line("I " + value);
    }
    inventory = value;
  }

  private void dig() throws IOException {
    if (!(mc.playerController instanceof PlayerControllerSP)) {
      return;
    }
    Object ctrl = mc.playerController;
    Class<?> type = PlayerControllerSP.class;
    String value = "m "
        + ClientstepReflect.get(ctrl, type, "@f:net/minecraft/src/PlayerControllerSP:curBlockX")
        + " " + ClientstepReflect.get(
            ctrl, type, "@f:net/minecraft/src/PlayerControllerSP:curBlockY")
        + " " + ClientstepReflect.get(
            ctrl, type, "@f:net/minecraft/src/PlayerControllerSP:curBlockZ")
        + " damage=" + bits(((Float) ClientstepReflect.get(
            ctrl, type, "@f:net/minecraft/src/PlayerControllerSP:curBlockDamage")).floatValue())
        + " step=" + bits(((Float) ClientstepReflect.get(ctrl, type,
            "@f:net/minecraft/src/PlayerControllerSP:blockDestroySoundCounter")).floatValue())
        + " wait=" + ClientstepReflect.get(
            ctrl, type, "@f:net/minecraft/src/PlayerControllerSP:blockHitWait");
    if (!value.equals(dig)) {
      line(value);
    }
    dig = value;
  }

  private void events() throws IOException {
    for (Map.Entry<String, Integer> entry : sound.events.entrySet()) {
      line("s " + entry.getKey() + " " + entry.getValue());
    }
    if (script.observeSoundParams) {
      for (String detail : sound.detailed) {
        line("se " + detail);
      }
    }
    for (Map.Entry<String, Integer> entry : recorder.particles.entrySet()) {
      line("f " + entry.getKey() + " " + entry.getValue());
    }
    for (Map.Entry<String, Integer> entry : recorder.aux.entrySet()) {
      line("x " + entry.getKey() + " " + entry.getValue());
    }
    sound.events.clear();
    sound.detailed.clear();
    recorder.particles.clear();
    recorder.aux.clear();
    Object[] layers = (Object[]) ClientstepReflect.get(
        mc.effectRenderer, EffectRenderer.class, "@f:net/minecraft/src/EffectRenderer:fxLayers");
    line("fx " + ((List<?>) layers[0]).size() + " " + ((List<?>) layers[1]).size() + " "
        + ((List<?>) layers[2]).size() + " " + ((List<?>) layers[3]).size());
    if (sound.seamAbove || sound.seamBelow || script.awtSeam) {
      for (String s : ClientstepSeamOps.collect(
          sound.above, sound.seamAbove, sound.seamBelow, script.awtSeam)) {
        line(s);
      }
    }
  }

  long finish() throws IOException {
    line("end " + (lines + 1));
    out.close();
    return lines;
  }

  @Override
  public void close() throws IOException {
    out.close();
  }

  private String screen() {
    GuiScreen screen = mc.currentScreen;
    if (screen == null) {
      return "-";
    }
    for (Object[] row : SCREENS) {
      if (screen.getClass() == row[0]) {
        return (String) row[1];
      }
    }
    return "other";
  }

  static String name(Entity entity) {
    String name = EntityList.getEntityString(entity);
    if (name != null) {
      return ClientstepModTrace.safeToken(name);
    }
    for (Object[] row : ENTITIES) {
      if (entity.getClass() == row[0]) {
        return (String) row[1];
      }
    }
    return "other";
  }

  static String stack(ItemStack stack) {
    if (stack == null) {
      return "-";
    }
    String base = stack.itemID + ":" + stack.stackSize + ":" + stack.getItemDamage();
    return stack.stackTagCompound == null ? base
        : base + "#" + ClientstepNbt.hash(stack.stackTagCompound);
  }

  private static int nextEntityId() {
    return ((Integer) ClientstepReflect.get(
        null, Entity.class, "@f:net/minecraft/src/Entity:nextEntityID")).intValue();
  }

  private static String vec(Vec3D vec) {
    return bits(vec.xCoord) + " " + bits(vec.yCoord) + " " + bits(vec.zCoord);
  }

  static String flag(boolean value) { return value ? "1" : "0"; }
  static String bits(double value) { return Long.toHexString(Double.doubleToRawLongBits(value)); }
  static String bits(float value) { return Integer.toHexString(Float.floatToRawIntBits(value)); }
}
