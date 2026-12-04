package net.minecraft.src;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

/**
 * Writes the {@code client-trace 1} to {@code 5} observation of the client after each tick. Chunk
 * and block lines come from ClientstepChunks, feel lines from ClientstepFeel, per-entity animation
 * lines from ClientstepAnim, perception events from ClientstepPerception and statistics from
 * ClientstepStats.
 */
final class ClientstepObserver implements AutoCloseable {
  private static final Object[][] SCREENS = {{GuiInventory.class, "inventory"},
      {GuiCrafting.class, "crafting"}, {GuiChest.class, "chest"}, {GuiFurnace.class, "furnace"},
      {GuiDispenser.class, "dispenser"}, {GuiGameOver.class, "gameover"},
      {GuiIngameMenu.class, "menu"}, {GuiEditSign.class, "sign"}, {GuiChat.class, "chat"},
      {GuiSleepMP.class, "sleep"}, {GuiMainMenu.class, "mainmenu"},
      {GuiSelectWorld.class, "selectworld"}, {GuiConnecting.class, "connecting"},
      {GuiDownloadTerrain.class, "terrain"}, {GuiConnectFailed.class, "connectfailed"}};
  private static final Object[][] ENTITIES = {{EntityPlayerSP.class, "PlayerSP"},
      {EntityLightningBolt.class, "LightningBolt"}, {EntityFish.class, "FishHook"},
      {EntityOtherPlayerMP.class, "OtherPlayerMP"}};
  private final net.minecraft.client.Minecraft mc;
  private final ClientstepScript script;
  private final ClientstepBoundaries.Sound sound;
  private final ClientstepBoundaries.Recorder recorder;
  private final ClientstepFeel feel;
  private final ClientstepPerception perception;
  private final ClientstepStats stats;
  private final ClientstepModTrace modTrace;
  private final BufferedWriter out;
  private final ClientstepChunks chunks;
  private String inventory = "";
  private String dig = "";
  private long lines;
  /** Connect mode: its ei, mp, peer and net lines end every observation. */
  ClientstepConnect connect;

  ClientstepObserver(net.minecraft.client.Minecraft mc, ClientstepScript script, Path trace,
      ClientstepBoundaries.Sound sound, ClientstepBoundaries.Recorder recorder,
      ClientstepFeel feel, ClientstepPerception perception, ClientstepStats stats,
      ClientstepModTrace modTrace) throws IOException {
    this.mc = mc;
    this.stats = stats;
    this.modTrace = modTrace;
    this.perception = perception;
    this.script = script;
    this.sound = sound;
    this.recorder = recorder;
    this.feel = feel;
    chunks = new ClientstepChunks(mc);
    out = Files.newBufferedWriter(trace, StandardCharsets.UTF_8);
  }

  void line(String text) throws IOException {
    out.write(text);
    out.write('\n');
    lines++;
  }

  void observe(String head, int tick) throws IOException {
    World world = mc.theWorld;
    EntityPlayerSP player = mc.thePlayer;
    if (world == null) { // a menu tick of a rejoin: no world, no player
      line(head + " time=- rng=- math=" + hex(ClientstepReflect.state(ClientstepReflect.math()))
          + " display=" + ClientstepRandom.displayCalls() + " next-id=" + nextEntityId() + " entities=- screen="
          + screen() + " focus=" + (mc.inGameHasFocus ? 1 : 0) + " dim=-"
          + (script.render.equals("frames") ? " renders=" + WorldRenderer.chunksUpdated : ""));
      events();
      if (perception != null)
        perception.observe(this);
      if (stats != null)
        stats.observe(this);
      if (connect != null)
        connect.observe(this, null, null, script.radius);
      return;
    }
    line(head + " time=" + world.getWorldTime() + " rng=" + hex(ClientstepReflect.state(world.rand))
        + " math=" + hex(ClientstepReflect.state(ClientstepReflect.math())) + " display="
        + ClientstepRandom.displayCalls() + " next-id=" + nextEntityId() + " entities="
        + world.loadedEntityList.size() + " screen=" + screen() + " focus="
        + (mc.inGameHasFocus ? 1 : 0) + " dim=" + player.dimension
        + (script.render.equals("frames") ? " renders=" + WorldRenderer.chunksUpdated : ""));
    line("p " + bits(player.posX) + " " + bits(player.posY) + " " + bits(player.posZ) + " "
        + bits(player.motionX) + " " + bits(player.motionY) + " " + bits(player.motionZ) + " "
        + bits(player.rotationYaw) + " " + bits(player.rotationPitch) + " g=" + flag(player.onGround)
        + " fall=" + bits(player.fallDistance) + " hp=" + player.health + " air=" + player.air
        + " fire=" + player.fire + " hurt=" + player.hurtTime + " sneak=" + flag(player.isSneaking())
        + " ride=" + (player.ridingEntity == null ? "-" : Integer.toString(player.ridingEntity.entityId))
        + " sleep=" + flag(player.isPlayerSleeping()) + ":" + sleepTimer(player) + " portal="
        + bits(player.timeInPortal) + " dead=" + flag(player.isDead));
    inventory(player);
    ray();
    dig();
    entities(world, player);
    chunks.blocks(world, this);
    if (modTrace != null)
      modTrace.observeTiles(world, this);
    events();
    if (feel != null)
      feel.observe(this);
    if (script.trace >= 3)
      ClientstepAnim.observe(this, world, player, script.radius);
    if (perception != null)
      perception.observe(this);
    if (stats != null)
      stats.observe(this);
    if (tick >= 0 && (tick % script.digestEvery == 0 || tick == script.ticks))
      chunks.digest(tick, this);
    if (connect != null)
      connect.observe(this, world, player, script.radius);
  }

  private void inventory(EntityPlayerSP player) throws IOException {
    StringBuilder text = new StringBuilder();
    InventoryPlayer inv = player.inventory;
    for (ItemStack stack : inv.mainInventory)
      text.append(stack(stack)).append(' ');
    text.append('|');
    for (ItemStack stack : inv.armorInventory)
      text.append(' ').append(stack(stack));
    text.append(" | cursor ").append(stack(inv.getItemStack()));
    Container open = player.craftingInventory;
    if (open != null) {
      text.append(" | window ").append(open.windowId);
      for (Object slot : open.slots)
        text.append(' ').append(stack(((Slot) slot).getStack()));
    }
    String value = text.toString();
    line("inv slot=" + inv.currentItem + " hash=" + sha(value).substring(0, 16));
    if (!value.equals(inventory))
      line("I " + value);
    inventory = value;
  }

  private String ray;

  /** objectMouseOver as runTick left it, before a rendered frame recomputes it. */
  void captureRay() {
    MovingObjectPosition hit = mc.objectMouseOver;
    if (hit == null)
      ray = "r -";
    else if (hit.typeOfHit == EnumMovingObjectType.TILE)
      ray = "r b " + hit.blockX + " " + hit.blockY + " " + hit.blockZ + " " + hit.sideHit + " " + vec(hit.hitVec);
    else
      ray = "r e " + hit.entityHit.entityId + " " + vec(hit.hitVec);
  }

  private void ray() throws IOException {
    if (ray == null)
      captureRay();
    line(ray);
    ray = null;
  }

  private void dig() throws IOException {
    if (!(mc.playerController instanceof PlayerControllerSP))
      return;
    Object controller = mc.playerController;
    Class<?> type = PlayerControllerSP.class;
    String value = "m "
        + ClientstepReflect.get(controller, type, "@f:net/minecraft/src/PlayerControllerSP:field_1074_c")
        + " " + ClientstepReflect.get(controller, type, "@f:net/minecraft/src/PlayerControllerSP:field_1073_d")
        + " " + ClientstepReflect.get(controller, type, "@f:net/minecraft/src/PlayerControllerSP:field_1072_e")
        + " damage=" + bits((Float) ClientstepReflect.get(controller, type,
            "@f:net/minecraft/src/PlayerControllerSP:curBlockDamage"))
        + " step=" + bits((Float) ClientstepReflect.get(controller, type,
            "@f:net/minecraft/src/PlayerControllerSP:field_1069_h"))
        + " wait=" + ClientstepReflect.get(controller, type, "@f:net/minecraft/src/PlayerControllerSP:blockHitWait");
    if (!value.equals(dig))
      line(value);
    dig = value;
  }

  private void entities(World world, EntityPlayerSP player) throws IOException {
    double limit = (double) script.radius * script.radius;
    for (Object value : world.loadedEntityList) {
      Entity entity = (Entity) value;
      if (entity == player || entity.getDistanceSqToEntity(player) > limit)
        continue;
      String extra = entity instanceof EntityLiving ? " hp=" + ((EntityLiving) entity).health : "";
      if (entity instanceof EntityItem) {
        EntityItem drop = (EntityItem) entity;
        extra = " item=" + stack(drop.item) + " age=" + drop.age
            + (feel != null ? " hover=" + bits(drop.field_804_d) : "");
      }
      line("e " + entity.entityId + " " + name(entity) + " " + bits(entity.posX) + " "
          + bits(entity.posY) + " " + bits(entity.posZ) + " " + bits(entity.motionX) + " "
          + bits(entity.motionY) + " " + bits(entity.motionZ) + extra
          + (entity.riddenByEntity != null ? " rider=" + entity.riddenByEntity.entityId : "")
          + (modTrace != null ? ClientstepModTrace.entityNbtSuffix(entity) : ""));
    }
  }

  private void events() throws IOException {
    // client-trace 4 gives "s" and "x" to perception events; the per-tick counts become "sc" and "ax"
    String sounds = perception == null ? "s " : "sc ", aux = perception == null ? "x " : "ax ";
    for (Map.Entry<String, Integer> entry : sound.events.entrySet())
      line(sounds + entry.getKey() + " " + entry.getValue());
    for (Map.Entry<String, Integer> entry : recorder.particles.entrySet())
      line("f " + entry.getKey() + " " + entry.getValue());
    for (Map.Entry<String, Integer> entry : recorder.aux.entrySet())
      line(aux + entry.getKey() + " " + entry.getValue());
    sound.events.clear();
    recorder.particles.clear();
    recorder.aux.clear();
    Object[] layers = (Object[]) ClientstepReflect.get(mc.effectRenderer,
        EffectRenderer.class, "@f:net/minecraft/src/EffectRenderer:fxLayers");
    line("fx " + ((List<?>) layers[0]).size() + " " + ((List<?>) layers[1]).size() + " "
        + ((List<?>) layers[2]).size() + " " + ((List<?>) layers[3]).size());
    if (sound.seamAbove || sound.seamBelow || script.awtSeam)
      for (String s : ClientstepSeamOps.collect(sound.above, sound.seamAbove, sound.seamBelow, script.awtSeam))
        line(s);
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
    if (screen == null)
      return "-";
    for (Object[] row : SCREENS)
      if (screen.getClass() == row[0])
        return (String) row[1];
    return "other";
  }

  static String name(Entity entity) {
    String name = EntityList.getEntityString(entity);
    if (name != null)
      return name;
    for (Object[] row : ENTITIES)
      if (entity.getClass() == row[0])
        return (String) row[1];
    return "other";
  }

  private static int nextEntityId() {
    return (Integer) ClientstepReflect.get(null, Entity.class, "@f:net/minecraft/src/Entity:nextEntityID");
  }

  private static int sleepTimer(EntityPlayer player) {
    return (Integer) ClientstepReflect.get(player, EntityPlayer.class,
        "@f:net/minecraft/src/EntityPlayer:sleepTimer");
  }

  static String stack(ItemStack stack) {
    return stack == null ? "-" : stack.itemID + ":" + stack.stackSize + ":" + stack.getItemDamage();
  }

  private static String vec(Vec3D vec) {
    return bits(vec.xCoord) + " " + bits(vec.yCoord) + " " + bits(vec.zCoord);
  }

  static String flag(boolean value) {
    return value ? "1" : "0";
  }

  static String bits(double value) {
    return Long.toHexString(Double.doubleToRawLongBits(value));
  }

  static String bits(float value) {
    return Integer.toHexString(Float.floatToRawIntBits(value));
  }

  private static String hex(long value) {
    return Long.toHexString(value);
  }

  static MessageDigest digest() {
    return ClientstepReflect.sha256();
  }

  static String hex(byte[] bytes) {
    StringBuilder text = new StringBuilder(bytes.length * 2);
    for (byte value : bytes)
      text.append(Character.forDigit(value >> 4 & 15, 16)).append(Character.forDigit(value & 15, 16));
    return text.toString();
  }

  static String sha(String text) {
    return hex(digest().digest(text.getBytes(StandardCharsets.UTF_8)));
  }

  static String sha(byte[] bytes) {
    return hex(digest().digest(bytes));
  }

  static String sha(byte[] first, byte[] second) {
    MessageDigest digest = digest();
    digest.update(first);
    digest.update(second);
    return hex(digest.digest());
  }
}
