import java.io.File;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.src.Block;
import net.minecraft.src.ColorizerFoliage;
import net.minecraft.src.ColorizerGrass;
import net.minecraft.src.ColorizerWater;
import net.minecraft.src.EffectRenderer;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityRenderer;
import net.minecraft.src.FontRenderer;
import net.minecraft.src.GameSettings;
import net.minecraft.src.GuiIngame;
import net.minecraft.src.ItemRenderer;
import net.minecraft.src.OpenGlCapsChecker;
import net.minecraft.src.PlayerControllerSP;
import net.minecraft.src.RenderEngine;
import net.minecraft.src.RenderGlobal;
import net.minecraft.src.RenderManager;
import net.minecraft.src.SaveConverterMcRegion;
import net.minecraft.src.Session;
import net.minecraft.src.TextureCompassFX;
import net.minecraft.src.TextureFX;
import net.minecraft.src.TextureFlamesFX;
import net.minecraft.src.TextureLavaFlowFX;
import net.minecraft.src.TexturePackList;
import net.minecraft.src.TexturePortalFX;
import net.minecraft.src.TextureWatchFX;
import net.minecraft.src.TextureWaterFlowFX;
import net.minecraft.src.UnexpectedThrowable;
import net.minecraft.src.World;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GLContext;

/** RetroMCP mapped-name implementation of {@link RenderGame}. */
final class MappedRenderGame implements RenderGame {
  private static final Map<String, String> ROLES = roles();

  private static Map<String, String> roles() {
    Map<String, String> m = new LinkedHashMap<>();
    m.put("net/minecraft/src/World", "world");
    m.put("net/minecraft/src/Entity", "entity");
    m.put("net/minecraft/src/BlockChest", "block");
    m.put("net/minecraft/src/BlockFurnace", "block");
    m.put("net/minecraft/src/BlockDispenser", "block");
    m.put("net/minecraft/src/Item", "item");
    m.put("net/minecraft/src/TileEntityDispenser", "tile");
    m.put("net/minecraft/src/Explosion", "explosion");
    m.put("net/minecraft/src/GuiMainMenu", "gui-main");
    return Collections.unmodifiableMap(m);
  }

  Minecraft mc;
  World world;
  List<Entity> tracked = Collections.emptyList();
  Path runDir;
  RenderRunLoop loop;

  @Override
  public Map<String, String> randomRoles() {
    return ROLES;
  }

  @Override
  public Object client() {
    return mc;
  }

  @Override
  public int entityId(Object entity) {
    return ((Entity) entity).entityId;
  }

  @Override
  public int blockId(Object block) {
    return ((Block) block).blockID;
  }

  @Override
  public void boot(Path runDir, RenderScene scene) throws Exception {
    this.runDir = runDir;
    GLContext.setOcclusionQueriesEnabled(scene.advancedOpengl);
    if ("procedural".equals(scene.texturePack)
        || "procedural-available".equals(scene.texturePack)) {
      ProceduralTexturePack.install(runDir);
    }
    mc = new Minecraft(null, null, null, WIDTH, HEIGHT, false) {
      @Override
      public void displayUnexpectedThrowable(UnexpectedThrowable crash) {
        throw new IllegalStateException("Minecraft crash: " + crash.description, crash.exception);
      }
    };
    File dir = runDir.toFile();
    RenderReflect.set(mc, Minecraft.class, "mcDataDir", dir);
    RenderReflect.set(
        mc, Minecraft.class, "saveLoader", new SaveConverterMcRegion(new File(dir, "saves")));
    mc.session = new Session("Worldline", "");
    mc.gameSettings = new GameSettings(mc, dir);
    applySettings(mc.gameSettings, scene);
    mc.texturePackList = new TexturePackList(mc, dir);
    mc.renderEngine = new RenderEngine(mc.texturePackList, mc.gameSettings);
    mc.fontRenderer = new FontRenderer(mc.gameSettings, "/font/default.png", mc.renderEngine);
    ColorizerWater.func_28182_a(mc.renderEngine.func_28149_a("/misc/watercolor.png"));
    ColorizerGrass.func_28181_a(mc.renderEngine.func_28149_a("/misc/grasscolor.png"));
    ColorizerFoliage.func_28152_a(mc.renderEngine.func_28149_a("/misc/foliagecolor.png"));
    mc.entityRenderer = new EntityRenderer(mc);
    RenderManager.instance.itemRenderer = new ItemRenderer(mc);
    mc.statFileWriter = MappedRenderSupport.newStatWriter();
    mc.mouseHelper = MappedRenderSupport.newMouseHelper();
    mc.playerController = new PlayerControllerSP(mc);
    initGlState();
    RenderReflect.set(mc, Minecraft.class, "glCapabilities", new OpenGlCapsChecker());
    registerDynamicTextures();
    mc.renderGlobal = new RenderGlobal(mc, mc.renderEngine);
    GL11.glViewport(0, 0, WIDTH, HEIGHT);
    mc.effectRenderer = new EffectRenderer(null, mc.renderEngine);
    mc.ingameGUI = new GuiIngame(mc);
    for (String msg : scene.chatMessages) {
      mc.ingameGUI.addChatMessage(msg);
    }
    if (!scene.recordMessage.isEmpty()) {
      mc.ingameGUI.setRecordPlayingMessage(scene.recordMessage);
    }
    mc.inGameHasFocus = false;
    loop = new RenderRunLoop(mc);
    loop.boot();
  }

  @Override
  public void loadWorld(Path runDir, RenderScene scene) {
    world = MappedRenderWorld.loadWorld(runDir, scene);
    mc.theWorld = world;
  }

  @Override
  public void applyWorldEdits(RenderScene scene) {
    MappedRenderWorld.applyEdits(world, scene);
  }

  @Override
  public void applyTimeAndWeather(RenderScene scene) {
    MappedRenderWorld.applyTimeAndWeather(world, scene);
  }

  @Override
  public void setupPlayer(RenderScene scene) {
    MappedRenderEntities.setupPlayer(mc, world, scene);
  }

  @Override
  public void spawnEntities(RenderScene scene) {
    tracked = MappedRenderEntities.spawnAll(world, scene);
  }

  @Override
  public void openScreen(RenderScene scene) {
    MappedRenderScreens.open(mc, world, runDir, scene);
  }

  @Override
  public void renderFrame(RenderScene scene) {
    if (scene.achievementToast >= 0) { // queued achievementToastMs (default 1500) before the frame
      loop.achievementToast(scene.achievementToast, scene.achievementToastMs);
    }
    prepareRender(scene);
    loop.frame(scene.partialTicks);
  }

  @Override
  public void settle(RenderScene scene) {
    if (world != null && mc.theWorld == world) {
      loop.frameStart(scene.partialTicks); // the chunks are built with the frame's fancy grass
      Block.leaves.setGraphicsLevel(scene.fancy);
      mc.renderGlobal.changeWorld(world);
      mc.effectRenderer.clearEffects(world);
      loop.drain(true);
      for (int i = 0; i < scene.warmupTicks; i++) {
        loop.settleTick();
      }
      loop.drain(false);
      loop.settleVignette(scene.partialTicks);
    }
  }

  @Override
  public void prepareRender(RenderScene scene) {
    loop.frameStart(scene.partialTicks);
    if (world != null && mc.theWorld == world) { // a GUI action may have closed the world
      loop.drain(false);
      mc.entityRenderer.renderWorld(scene.partialTicks, 0L);
      mc.entityRenderer.renderWorld(scene.partialTicks, 0L);
    } else {
      mc.renderEngine.updateDynamicTextures();
    }
  }

  @Override
  public void applyEvent(RenderScene scene, RenderScene.EventOp event) throws Exception {
    MappedRenderEvents.apply(mc, world, tracked, event);
  }

  @Override
  public void advanceTick(RenderScene scene) {
    RenderClock.advanceTick();
    if (world == null) {
      mc.renderEngine.updateDynamicTextures();
      return;
    }
    loop.sequenceTick();
    loop.drain(false);
  }

  @Override
  public void renderPartial(float partialTicks) {
    loop.frame(partialTicks);
  }

  @Override
  public void shutdown() {
    if (mc != null) {
      mc.running = false;
    }
  }

  private void registerDynamicTextures() {
    mc.renderEngine.registerTextureFX(
        (TextureFX) RenderReflect.get(mc, Minecraft.class, "textureLavaFX"));
    mc.renderEngine.registerTextureFX(
        (TextureFX) RenderReflect.get(mc, Minecraft.class, "textureWaterFX"));
    mc.renderEngine.registerTextureFX(new TexturePortalFX());
    mc.renderEngine.registerTextureFX(new TextureCompassFX(mc));
    mc.renderEngine.registerTextureFX(new TextureWatchFX(mc));
    mc.renderEngine.registerTextureFX(new TextureWaterFlowFX());
    mc.renderEngine.registerTextureFX(new TextureLavaFlowFX());
    mc.renderEngine.registerTextureFX(new TextureFlamesFX(0));
    mc.renderEngine.registerTextureFX(new TextureFlamesFX(1));
  }

  private static void applySettings(GameSettings settings, RenderScene scene) {
    settings.musicVolume = 0.0F;
    settings.soundVolume = 0.0F;
    settings.renderDistance = scene.renderDistance;
    settings.guiScale = scene.guiScale;
    settings.viewBobbing = scene.viewBobbing;
    settings.anaglyph = scene.anaglyph;
    settings.advancedOpengl = scene.advancedOpengl;
    settings.limitFramerate = scene.limitFramerate;
    settings.fancyGraphics = scene.fancy;
    settings.ambientOcclusion = scene.effectiveAmbientOcclusion();
    settings.difficulty = 2;
    settings.hideGUI = scene.hideGui;
    settings.thirdPersonView = scene.thirdPerson;
    settings.smoothCamera = scene.smoothCamera;
    settings.showDebugInfo = false;
    if (!scene.lastServer.isEmpty()) {
      settings.lastServer = scene.lastServer;
    }
    if ("procedural".equals(scene.texturePack)) {
      settings.skin = ProceduralTexturePack.PACK_NAME;
    }
  }

  private static void initGlState() {
    GL11.glEnable(GL11.GL_TEXTURE_2D);
    GL11.glShadeModel(GL11.GL_SMOOTH);
    GL11.glClearDepth(1.0D);
    GL11.glEnable(GL11.GL_DEPTH_TEST);
    GL11.glDepthFunc(GL11.GL_LEQUAL);
    GL11.glEnable(GL11.GL_ALPHA_TEST);
    GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
    GL11.glCullFace(GL11.GL_BACK);
    GL11.glMatrixMode(GL11.GL_PROJECTION);
    GL11.glLoadIdentity();
    GL11.glMatrixMode(GL11.GL_MODELVIEW);
  }
}
