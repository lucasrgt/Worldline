import java.io.IOException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.lwjgl.opengl.GL11;

/**
 * The vanilla Beta 1.7.3 {@code Minecraft.run} frame and {@code Minecraft.runTick} tick, replayed
 * by both render twins through RetroMCP names ({@link RenderNames}). Line numbers cite the
 * RetroMCP {@code Minecraft.java}; {@code census/run-loop/run-loop-census.tsv} gives every call of both
 * loops its render status. Members are named {@code Owner:name} (fields) and
 * {@code Owner:name:desc} (methods).
 *
 * <p>A still scene runs {@code ticks} settle ticks before its frame: the client half of runTick
 * (textures, renderer fog and held item, clouds, ambient display ticks, particles, the tutorial
 * toast) with the world, the HUD counters and the open screen held as the scene writes them.
 * A sequence tick is the whole runTick except input and the player join (the camera is held).
 */
final class RenderRunLoop {
  private static final String MC = "net/minecraft/client/Minecraft";
  private static final String SRC = "net/minecraft/src/";
  private static final String WORLD = SRC + "World";
  private static final String GS = SRC + "GameSettings";
  private static final String MATH = SRC + "MathHelper";
  private static final String ACH = "(L" + SRC + "Achievement;)";
  private static final int GL_SCISSOR_TEST = 0x0C11;
  private static final int SETTLE_LIMIT = 20_000;

  private final RenderNames names;
  private final Object mc;
  private final Map<String, Method> methods = new HashMap<>();

  RenderRunLoop(Object mc) throws IOException {
    this.names = RenderNames.load();
    this.mc = mc;
  }

  /** {@code startGame:248}: the tutorial text names the inventory key. */
  void boot() throws ReflectiveOperationException {
    Object format = names.cls(SRC + "StatStringFormatKeyInv")
        .getConstructor(names.cls(MC)).newInstance(mc);
    call(get(null, SRC + "AchievementList:openInventory"),
        SRC + "Achievement:setStatStringFormatter:(L" + SRC + "IStatStringFormat;)L" + SRC
            + "Achievement;", format);
  }

  /** One {@code Minecraft.run} frame (lines 507-598) after its ticks. */
  void frame(float partial) {
    frameStart(partial);
    call(mc("entityRenderer"), SRC + "EntityRenderer:updateCameraAndRender:(F)V", partial);
    frameEnd();
  }

  /** Lines 507-557: pools, fancy grass, the frame's light updates and the partial block damage. */
  void frameStart(float partial) {
    call(null, SRC + "AxisAlignedBB:clearBoundingBoxPool:()V");
    call(null, SRC + "Vec3D:initialize:()V");
    put(null, SRC + "RenderBlocks:fancyGrass", get(settings(), GS + ":fancyGraphics"));
    GL11.glEnable(GL11.GL_TEXTURE_2D);
    Object world = mc("theWorld");
    if (world != null) {
      call(world, WORLD + ":updatingLighting:()Z");
    }
    Object player = mc("thePlayer");
    if (player != null && (Boolean) call(player, SRC + "Entity:isEntityInsideOpaqueBlock:()Z")) {
      put(settings(), GS + ":thirdPersonView", false);
    }
    if (mc("playerController") != null) {
      call(mc("playerController"), SRC + "PlayerController:setPartialTime:(F)V", partial);
    }
  }

  /** Lines 568-598: the F3 chart (tick time 0), the toast window, F2, and the pause flag. */
  void frameEnd() {
    if ((Boolean) get(settings(), GS + ":showDebugInfo")) {
      call(mc, MC + ":displayDebugInfo:(J)V", 0L);
    }
    call(mc("guiAchievement"), SRC + "GuiAchievement:updateAchievementWindow:()V");
    call(mc, MC + ":screenshotListener:()V");
    Object screen = mc("currentScreen");
    boolean paused = !(Boolean) call(mc, MC + ":isMultiplayerWorld:()Z") && screen != null
        && (Boolean) call(screen, SRC + "GuiScreen:doesGuiPauseGame:()Z");
    put(mc, MC + ":isGamePaused", paused);
  }

  /** A still scene's settle tick: the client half of runTick, world and HUD held. */
  void settleTick() {
    tick(false);
  }

  /** A sequence tick: runTick (lines 932-1164) without input and without the player join. */
  void sequenceTick() {
    tick(true);
  }

  private void tick(boolean live) {
    put(mc, MC + ":ticksRan", (Integer) mc("ticksRan") + 1); // run:524
    Object world = mc("theWorld");
    Object player = mc("thePlayer");
    boolean paused = live && (Boolean) mc("isGamePaused");
    if (live) {
      call(mc("ingameGUI"), SRC + "GuiIngame:updateTick:()V"); // :938
    }
    call(mc("entityRenderer"), SRC + "EntityRenderer:getMouseOver:(F)V", 1.0F);
    if (player != null) { // :941-948
      Object provider = call(world, WORLD + ":getIChunkProvider:()L" + SRC + "IChunkProvider;");
      if (names.isInstance(SRC + "ChunkProviderLoadOrGenerate", provider)) {
        call(provider, SRC + "ChunkProviderLoadOrGenerate:setCurrentChunkOver:(II)V",
            chunk(player, "posX"), chunk(player, "posZ"));
      }
    }
    if (!paused && world != null) {
      call(mc("playerController"), SRC + "PlayerController:updateController:()V");
    }
    GL11.glBindTexture(GL11.GL_TEXTURE_2D, (Integer) call(mc("renderEngine"),
        SRC + "RenderEngine:getTexture:(Ljava/lang/String;)I", "/terrain.png"));
    if (!paused) {
      call(mc("renderEngine"), SRC + "RenderEngine:updateDynamicTextures:()V");
    }
    if (live) {
      screens(player);
    }
    if (world != null) {
      worldTick(world, player, live, paused);
    }
    put(mc, MC + ":systemTime", RenderClock.currentTimeMillis()); // :1164
  }

  /** Lines 960-981; the GuiSleepMP branch needs a multiplayer world and input is not replayed. */
  private void screens(Object player) {
    Object screen = mc("currentScreen");
    String screenClass = SRC + "GuiScreen";
    if (screen == null && player != null) {
      if ((Integer) get(player, SRC + "EntityLiving:health") <= 0) {
        call(mc, MC + ":displayGuiScreen:(L" + screenClass + ";)V", (Object) null);
      }
    } else if (screen != null && names.isInstance(SRC + "GuiSleepMP", screen)
        && !(Boolean) call(player, SRC + "EntityLiving:isPlayerSleeping:()Z")) {
      call(mc, MC + ":displayGuiScreen:(L" + screenClass + ";)V", (Object) null);
    }
    if (mc("currentScreen") != null) {
      call(get(mc("currentScreen"), screenClass + ":field_25091_h"),
          SRC + "GuiParticle:func_25088_a:()V");
      if (mc("currentScreen") != null) {
        call(mc("currentScreen"), screenClass + ":updateScreen:()V");
      }
    }
  }

  /** Lines 1120-1162. Mob spawning stays off: scenes place their mobs. */
  private void worldTick(Object world, Object player, boolean live, boolean paused) {
    put(world, WORLD + ":difficultySetting", get(settings(), GS + ":difficulty"));
    if (!paused) {
      call(mc("entityRenderer"), SRC + "EntityRenderer:updateRenderer:()V");
      call(mc("renderGlobal"), SRC + "RenderGlobal:updateClouds:()V");
    }
    if (live && !paused) {
      int flash = (Integer) get(world, WORLD + ":field_27172_i");
      if (flash > 0) {
        put(world, WORLD + ":field_27172_i", flash - 1);
      }
      call(world, WORLD + ":updateEntities:()V");
      heldPlayerTick(player, true);
    }
    if (live && (!paused || (Boolean) call(mc, MC + ":isMultiplayerWorld:()Z"))) {
      call(world, WORLD + ":setAllowedMobSpawns:(ZZ)V", false, false);
      call(world, WORLD + ":tick:()V");
    }
    if (!paused && player != null) {
      if (!live) {
        heldPlayerTick(player, false);
      }
      call(world, WORLD + ":randomDisplayUpdates:(III)V", floor(player, "posX"),
          floor(player, "posY"), floor(player, "posZ"));
    }
    if (!paused) {
      call(mc("effectRenderer"), SRC + "EffectRenderer:updateEffects:()V");
    }
  }

  /**
   * The held camera player is not in the entity list, so its own tick is replayed in part: the
   * first lines of {@code EntityPlayerSP.onLivingUpdate} (35-36) queue the "Taking Inventory"
   * tutorial while the achievement is locked, and a sequence counts its hurt time down.
   */
  private void heldPlayerTick(Object player, boolean live) {
    if (player == null || live && ((List<?>) get(mc("theWorld"), WORLD + ":loadedEntityList"))
        .contains(player)) {
      return; // a joined camera player (join-camera) runs its own onLivingUpdate
    }
    Object inventory = get(null, SRC + "AchievementList:openInventory");
    if (!(Boolean) call(mc("statFileWriter"),
        SRC + "StatFileWriter:hasAchievementUnlocked:" + ACH + "Z", inventory)) {
      call(mc("guiAchievement"), SRC + "GuiAchievement:queueAchievementInformation:" + ACH + "V",
          inventory);
    }
    int hurt = (Integer) get(player, SRC + "EntityLiving:hurtTime");
    if (live && hurt > 0) {
      put(player, SRC + "EntityLiving:hurtTime", hurt - 1);
    }
  }

  /**
   * A scene toast: the achievement and its parents are unlocked first, as {@code
   * EntityPlayerSP.addStat} requires the parent, then the toast is queued and the clock moved.
   */
  void achievementToast(int index, int millis) {
    Object achievement = ((List<?>) get(null, SRC + "AchievementList:achievementList")).get(index);
    for (Object a = achievement; a != null; a = get(a, SRC + "Achievement:parentAchievement")) {
      call(mc("statFileWriter"), SRC + "StatFileWriter:readStat:(L" + SRC + "StatBase;I)V", a, 1);
    }
    call(mc("guiAchievement"), SRC + "GuiAchievement:queueTakenAchievement:" + ACH + "V",
        achievement);
    for (int tick = 0; tick < millis / 50; tick++) {
      RenderClock.advanceTick();
    }
  }

  /**
   * The overlay's vignette smoothing ({@code GuiIngame.renderVignette:294}) moves 1% per frame,
   * so a client that has looked at one light level for a while shows its fixed point. The frames
   * before the capture are replayed until {@code prevVignetteBrightness} stops changing, under
   * the conditions {@code updateCameraAndRender:393} draws the overlay; a 1-pixel scissor keeps
   * the draws cheap, and the frame clears them.
   */
  void settleVignette(float partial) {
    Object player = mc("thePlayer");
    if (mc("theWorld") == null || player == null
        || !(Boolean) call(null, MC + ":isFancyGraphicsEnabled:()Z")
        || (Boolean) get(settings(), GS + ":hideGUI") && mc("currentScreen") == null) {
      return;
    }
    float brightness = (Float) call(player, SRC + "Entity:getEntityBrightness:(F)F", partial);
    Object resolution;
    try {
      resolution = names.cls(SRC + "ScaledResolution")
          .getConstructor(names.cls(GS), int.class, int.class)
          .newInstance(settings(), mc("displayWidth"), mc("displayHeight"));
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("ScaledResolution failed", error);
    }
    int width = (Integer) call(resolution, SRC + "ScaledResolution:getScaledWidth:()I");
    int height = (Integer) call(resolution, SRC + "ScaledResolution:getScaledHeight:()I");
    Object ingame = mc("ingameGUI");
    GL11.glEnable(GL_SCISSOR_TEST);
    GL11.glScissor(0, 0, 1, 1);
    for (int frame = 0; frame < SETTLE_LIMIT; frame++) {
      Object before = get(ingame, SRC + "GuiIngame:prevVignetteBrightness");
      call(ingame, SRC + "GuiIngame:renderVignette:(FII)V", brightness, width, height);
      if (before.equals(get(ingame, SRC + "GuiIngame:prevVignetteBrightness"))) {
        GL11.glDisable(GL_SCISSOR_TEST);
        return;
      }
    }
    throw new IllegalStateException("vignette did not settle");
  }

  /**
   * Each vanilla frame runs the queued light updates (run:541) before it builds chunks
   * (renderWorld), and building a chunk can load a neighbour whose light is then queued. Steady
   * state: light, then every dirty renderer, until no light update is left.
   */
  void drain(boolean all) {
    Object world = mc("theWorld");
    String update = SRC + "RenderGlobal:updateRenderers:(L" + SRC + "EntityLiving;Z)Z";
    for (int pass = 0; pass < 64; pass++) {
      for (int limit = 200_000; (Boolean) call(world, WORLD + ":updatingLighting:()Z")
          && limit > 0; limit--) {
        // Every queued light update, 500 per call.
      }
      if (all && pass == 0) {
        call(mc("renderGlobal"), update, mc("renderViewEntity"), true);
      }
      while (!(Boolean) call(mc("renderGlobal"), update, mc("renderViewEntity"), false)) {
        // Every dirty WorldRenderer, with no wall-clock cutoff.
      }
      if (((List<?>) get(world, WORLD + ":lightingToUpdate")).isEmpty()) {
        return;
      }
    }
    throw new IllegalStateException("light and chunk updates did not settle");
  }

  private int chunk(Object player, String axis) {
    float position = (float) (int) (double) (Double) get(player, SRC + "Entity:" + axis);
    return (Integer) call(null, MATH + ":floor_float:(F)I", position) >> 4;
  }

  private int floor(Object player, String axis) {
    return (Integer) call(null, MATH + ":floor_double:(D)I", get(player, SRC + "Entity:" + axis));
  }

  private Object settings() {
    return mc("gameSettings");
  }

  private Object mc(String field) {
    return get(mc, MC + ":" + field);
  }

  private Object get(Object target, String member) {
    int colon = member.indexOf(':');
    return names.get(target, member.substring(0, colon), member.substring(colon + 1));
  }

  private void put(Object target, String member, Object value) {
    int colon = member.indexOf(':');
    names.set(target, member.substring(0, colon), member.substring(colon + 1), value);
  }

  private Object call(Object target, String member, Object... args) {
    Method method = methods.get(member);
    if (method == null) {
      String[] parts = member.split(":", 3);
      method = names.method(parts[0], parts[1], parts[2]);
      methods.put(member, method);
    }
    try {
      return method.invoke(target, args);
    } catch (ReflectiveOperationException error) {
      Throwable cause = error.getCause() != null ? error.getCause() : error;
      throw new IllegalStateException("call failed: " + member, cause);
    }
  }
}
