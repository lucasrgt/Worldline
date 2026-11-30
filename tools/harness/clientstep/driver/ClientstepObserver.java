package net.minecraft.src;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Writes the {@code client-trace 1} observation of the client after each tick. */
final class ClientstepObserver implements AutoCloseable {
  private static final Object[][] SCREENS = {{GuiInventory.class, "inventory"},
      {GuiCrafting.class, "crafting"}, {GuiChest.class, "chest"}, {GuiFurnace.class, "furnace"},
      {GuiDispenser.class, "dispenser"}, {GuiGameOver.class, "gameover"},
      {GuiIngameMenu.class, "menu"}, {GuiEditSign.class, "sign"}, {GuiChat.class, "chat"},
      {GuiSleepMP.class, "sleep"}, {GuiMainMenu.class, "mainmenu"}};
  private static final Object[][] ENTITIES = {{EntityPlayerSP.class, "PlayerSP"},
      {EntityLightningBolt.class, "LightningBolt"}, {EntityFish.class, "FishHook"}};
  private final net.minecraft.client.Minecraft mc;
  private final ClientstepScript script;
  private final ClientstepBoundaries.Sound sound;
  private final ClientstepBoundaries.Recorder recorder;
  private final BufferedWriter out;
  private final Map<Long, byte[][]> chunks = new TreeMap<>();
  private World seen;
  private String inventory = "";
  private String dig = "";
  private long lines;

  ClientstepObserver(net.minecraft.client.Minecraft mc, ClientstepScript script, Path trace,
      ClientstepBoundaries.Sound sound, ClientstepBoundaries.Recorder recorder) throws IOException {
    this.mc = mc;
    this.script = script;
    this.sound = sound;
    this.recorder = recorder;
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
    blocks(world);
    events();
    if (tick >= 0 && (tick % script.digestEvery == 0 || tick == script.ticks))
      digest(tick);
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
    String value = "m " + ClientstepReflect.get(controller, type, "@f:net/minecraft/src/PlayerControllerSP:field_1074_c")
        + " " + ClientstepReflect.get(controller, type, "@f:net/minecraft/src/PlayerControllerSP:field_1073_d")
        + " " + ClientstepReflect.get(controller, type, "@f:net/minecraft/src/PlayerControllerSP:field_1072_e")
        + " damage=" + bits((Float) ClientstepReflect.get(controller, type, "@f:net/minecraft/src/PlayerControllerSP:curBlockDamage"))
        + " step=" + bits((Float) ClientstepReflect.get(controller, type, "@f:net/minecraft/src/PlayerControllerSP:field_1069_h"))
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
        ItemStack item = ((EntityItem) entity).item;
        extra = " item=" + stack(item) + " age=" + ((EntityItem) entity).age;
      }
      line("e " + entity.entityId + " " + name(entity) + " " + bits(entity.posX) + " "
          + bits(entity.posY) + " " + bits(entity.posZ) + " " + bits(entity.motionX) + " "
          + bits(entity.motionY) + " " + bits(entity.motionZ) + extra
          + (entity.riddenByEntity != null ? " rider=" + entity.riddenByEntity.entityId : ""));
    }
  }

  private void blocks(World world) throws IOException {
    if (world != seen) {
      if (seen != null)
        line("w " + mc.thePlayer.dimension);
      chunks.clear();
      seen = world;
    }
    Map<Long, Chunk> loaded = loaded(world);
    List<String> changes = new ArrayList<>();
    for (Long key : new ArrayList<>(chunks.keySet()))
      if (!loaded.containsKey(key)) {
        chunks.remove(key);
        line("c- " + (int) (key >> 32) + " " + (int) (long) key);
      }
    for (Map.Entry<Long, Chunk> entry : loaded.entrySet()) {
      Chunk chunk = entry.getValue();
      byte[][] before = chunks.get(entry.getKey());
      if (before == null) {
        line("c+ " + chunk.xPosition + " " + chunk.zPosition + " "
            + sha(chunk.blocks, chunk.data.data).substring(0, 16));
      } else if (Arrays.mismatch(before[0], chunk.blocks) < 0
          && Arrays.mismatch(before[1], chunk.data.data) < 0) {
        continue;
      } else {
        for (int index = 0; index < 32768; index++) {
          int meta = (chunk.data.data[index >> 1] >> ((index & 1) << 2)) & 15;
          int old = (before[1][index >> 1] >> ((index & 1) << 2)) & 15;
          if (before[0][index] != chunk.blocks[index] || meta != old) {
            int x = chunk.xPosition * 16 + (index >> 11), z = chunk.zPosition * 16 + (index >> 7 & 15);
            changes.add(x + " " + z + " " + (index & 127) + " " + (chunk.blocks[index] & 255) + " " + meta);
          }
        }
      }
      chunks.put(entry.getKey(), new byte[][] {chunk.blocks.clone(), chunk.data.data.clone()});
    }
    changes.sort(ClientstepObserver::byPosition);
    for (String change : changes) {
      String[] part = change.split(" ");
      line("b " + part[0] + " " + part[2] + " " + part[1] + " " + part[3] + " " + part[4]);
    }
  }

  private static int byPosition(String left, String right) {
    String[] a = left.split(" "), b = right.split(" ");
    for (int index = 0; index < 3; index++) {
      int order = Integer.compare(Integer.parseInt(a[index]), Integer.parseInt(b[index]));
      if (order != 0)
        return order;
    }
    return 0;
  }

  private Map<Long, Chunk> loaded(World world) {
    Map<Long, Chunk> result = new TreeMap<>();
    IChunkProvider provider = world.getIChunkProvider();
    if (!(provider instanceof ChunkProvider))
      throw new IllegalStateException("client world has no ChunkProvider");
    Class<?> type = ChunkProvider.class;
    Chunk empty = (Chunk) ClientstepReflect.get(provider, type, "@f:net/minecraft/src/ChunkProvider:field_28064_b");
    for (Object value : (List<?>) ClientstepReflect.get(provider, type, "@f:net/minecraft/src/ChunkProvider:chunkList")) {
      Chunk chunk = (Chunk) value;
      if (chunk != empty)
        result.put(((long) chunk.xPosition << 32) | (chunk.zPosition & 0xffffffffL), chunk);
    }
    return result;
  }

  private void events() throws IOException {
    for (Map.Entry<String, Integer> entry : sound.events.entrySet())
      line("s " + entry.getKey() + " " + entry.getValue());
    for (Map.Entry<String, Integer> entry : recorder.particles.entrySet())
      line("f " + entry.getKey() + " " + entry.getValue());
    for (Map.Entry<String, Integer> entry : recorder.aux.entrySet())
      line("x " + entry.getKey() + " " + entry.getValue());
    sound.events.clear();
    recorder.particles.clear();
    recorder.aux.clear();
    Object[] layers = (Object[]) ClientstepReflect.get(mc.effectRenderer,
        EffectRenderer.class, "@f:net/minecraft/src/EffectRenderer:fxLayers");
    line("fx " + ((List<?>) layers[0]).size() + " " + ((List<?>) layers[1]).size() + " "
        + ((List<?>) layers[2]).size() + " " + ((List<?>) layers[3]).size());
  }

  private void digest(int tick) throws IOException {
    MessageDigest blocks = digest(), meta = digest(), light = digest();
    for (Chunk chunk : loaded(mc.theWorld).values()) {
      byte[] header = {(byte) (chunk.xPosition >> 24), (byte) (chunk.xPosition >> 16),
          (byte) (chunk.xPosition >> 8), (byte) chunk.xPosition, (byte) (chunk.zPosition >> 24),
          (byte) (chunk.zPosition >> 16), (byte) (chunk.zPosition >> 8), (byte) chunk.zPosition};
      blocks.update(header);
      blocks.update(chunk.blocks);
      meta.update(header);
      meta.update(chunk.data.data);
      light.update(header);
      light.update(chunk.skylightMap.data);
      light.update(chunk.blocklightMap.data);
    }
    line("d " + tick + " blocks=" + hex(blocks.digest()) + " meta=" + hex(meta.digest()) + " light="
        + hex(light.digest()));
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
    return (Integer) ClientstepReflect.get(player, EntityPlayer.class, "@f:net/minecraft/src/EntityPlayer:sleepTimer");
  }

  static String stack(ItemStack stack) {
    return stack == null ? "-" : stack.itemID + ":" + stack.stackSize + ":" + stack.getItemDamage();
  }

  private static String vec(Vec3D vec) {
    return bits(vec.xCoord) + " " + bits(vec.yCoord) + " " + bits(vec.zCoord);
  }

  private static String flag(boolean value) {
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

  private static MessageDigest digest() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException error) {
      throw new AssertionError(error);
    }
  }

  static String hex(byte[] bytes) {
    StringBuilder text = new StringBuilder(bytes.length * 2);
    for (byte value : bytes)
      text.append(Character.forDigit(value >> 4 & 15, 16)).append(Character.forDigit(value & 15, 16));
    return text.toString();
  }

  private static String sha(String text) {
    return hex(digest().digest(text.getBytes(StandardCharsets.UTF_8)));
  }

  private static String sha(byte[] first, byte[] second) {
    MessageDigest digest = digest();
    digest.update(first);
    digest.update(second);
    return hex(digest.digest());
  }
}
