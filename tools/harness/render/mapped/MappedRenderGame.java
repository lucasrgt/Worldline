import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.src.Block;
import net.minecraft.src.ColorizerFoliage;
import net.minecraft.src.ColorizerGrass;
import net.minecraft.src.ColorizerWater;
import net.minecraft.src.ContainerWorkbench;
import net.minecraft.src.EffectRenderer;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityRenderer;
import net.minecraft.src.FontRenderer;
import net.minecraft.src.GameSettings;
import net.minecraft.src.GuiChest;
import net.minecraft.src.GuiCrafting;
import net.minecraft.src.GuiFurnace;
import net.minecraft.src.GuiGameOver;
import net.minecraft.src.GuiIngame;
import net.minecraft.src.GuiIngameMenu;
import net.minecraft.src.GuiInventory;
import net.minecraft.src.GuiMainMenu;
import net.minecraft.src.GuiOptions;
import net.minecraft.src.ItemRenderer;
import net.minecraft.src.ItemStack;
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
import net.minecraft.src.TileEntityChest;
import net.minecraft.src.TileEntityFurnace;
import net.minecraft.src.UnexpectedThrowable;
import net.minecraft.src.World;
import org.lwjgl.opengl.GL11;

/** RetroMCP mapped-name implementation of {@link RenderGame}. */
final class MappedRenderGame implements RenderGame {
  private static final Map<String, String> ROLES = Map.ofEntries(
      Map.entry("net/minecraft/src/World", "world"),
      Map.entry("net/minecraft/src/Entity", "entity"),
      Map.entry("net/minecraft/src/BlockChest", "block"),
      Map.entry("net/minecraft/src/BlockFurnace", "block"),
      Map.entry("net/minecraft/src/BlockDispenser", "block"),
      Map.entry("net/minecraft/src/Item", "item"),
      Map.entry("net/minecraft/src/TileEntityDispenser", "tile"),
      Map.entry("net/minecraft/src/Explosion", "explosion"),
      Map.entry("net/minecraft/src/GuiMainMenu", "gui-main"));

  Minecraft mc;
  World world;
  List<Entity> tracked = List.of();

  @Override
  public Map<String, String> randomRoles() {
    return ROLES;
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
  public void boot(Path runDir, RenderScene scene) {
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
    mc.inGameHasFocus = false;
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
    switch (scene.screen) {
      case "none" -> mc.displayGuiScreen(null);
      case "main-menu" -> mc.displayGuiScreen(new GuiMainMenu());
      case "options" -> mc.displayGuiScreen(new GuiOptions(new GuiMainMenu(), mc.gameSettings));
      case "pause" -> mc.displayGuiScreen(new GuiIngameMenu());
      case "inventory" -> mc.displayGuiScreen(new GuiInventory(mc.thePlayer));
      case "crafting" -> openCrafting(scene);
      case "furnace" -> openFurnace(scene);
      case "chest" -> openChest(scene);
      case "death" -> mc.displayGuiScreen(new GuiGameOver());
      default -> throw new IllegalArgumentException("unknown screen: " + scene.screen);
    }
  }

  @Override
  public void renderFrame(RenderScene scene) {
    prepareRender(scene);
    mc.entityRenderer.updateCameraAndRender(scene.partialTicks);
  }

  @Override
  public void prepareRender(RenderScene scene) {
    if (world != null) {
      Block.leaves.setGraphicsLevel(scene.fancy);
      mc.renderGlobal.changeWorld(world);
      mc.effectRenderer.clearEffects(world);
      mc.renderGlobal.updateRenderers(mc.renderViewEntity, true);
      while (!mc.renderGlobal.updateRenderers(mc.renderViewEntity, false)) {
        // Drain every dirty WorldRenderer deterministically with no wall-clock cutoff.
      }
      for (int i = 0; i < scene.warmupTicks; i++) {
        mc.renderEngine.updateDynamicTextures();
        mc.entityRenderer.updateRenderer();
        mc.effectRenderer.updateEffects();
        mc.renderGlobal.updateClouds();
      }
      mc.entityRenderer.renderWorld(scene.partialTicks, 0L);
      mc.entityRenderer.renderWorld(scene.partialTicks, 0L);
    } else {
      mc.renderEngine.updateDynamicTextures();
    }
  }

  @Override
  public void applyEvent(RenderScene scene, RenderScene.EventOp event) {
    MappedRenderEvents.apply(mc, world, tracked, event);
  }

  @Override
  public void advanceTick(RenderScene scene) {
    RenderClock.advanceTick();
    if (world == null) {
      mc.renderEngine.updateDynamicTextures();
      return;
    }
    mc.renderEngine.updateDynamicTextures();
    mc.entityRenderer.updateRenderer();
    mc.renderGlobal.updateClouds();
    world.updateEntities();
    if (mc.thePlayer != null && mc.thePlayer.hurtTime > 0) {
      mc.thePlayer.hurtTime--;
    }
    world.setAllowedMobSpawns(false, false);
    world.tick();
    mc.effectRenderer.updateEffects();
    while (!mc.renderGlobal.updateRenderers(mc.renderViewEntity, false)) {
      // Rebuild any chunks dirtied during the tick deterministically.
    }
  }

  @Override
  public void renderPartial(float partialTicks) {
    mc.entityRenderer.updateCameraAndRender(partialTicks);
  }

  @Override
  public void shutdown() {
    if (mc != null) {
      mc.running = false;
    }
  }

  private void openCrafting(RenderScene scene) {
    GuiCrafting gui = new GuiCrafting(mc.thePlayer.inventory, world, 0, 64, 0);
    mc.displayGuiScreen(gui);
    ContainerWorkbench container = (ContainerWorkbench) gui.inventorySlots;
    for (RenderScene.SlotItem item : scene.craftItems) {
      container.craftMatrix.setInventorySlotContents(
          item.slot(), new ItemStack(item.itemId(), item.count(), item.damage()));
    }
    container.onCraftMatrixChanged(container.craftMatrix);
  }

  private void openFurnace(RenderScene scene) {
    TileEntityFurnace furnace = new TileEntityFurnace();
    furnace.furnaceBurnTime = scene.furnaceBurn;
    furnace.currentItemBurnTime = scene.furnaceCurrentBurn;
    furnace.furnaceCookTime = scene.furnaceCook;
    for (RenderScene.SlotItem item : scene.furnaceItems) {
      furnace.setInventorySlotContents(
          item.slot(), new ItemStack(item.itemId(), item.count(), item.damage()));
    }
    mc.displayGuiScreen(new GuiFurnace(mc.thePlayer.inventory, furnace));
  }

  private void openChest(RenderScene scene) {
    TileEntityChest chest = new TileEntityChest();
    for (RenderScene.SlotItem item : scene.chestItems) {
      chest.setInventorySlotContents(
          item.slot(), new ItemStack(item.itemId(), item.count(), item.damage()));
    }
    mc.displayGuiScreen(new GuiChest(mc.thePlayer.inventory, chest));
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
    settings.viewBobbing = false;
    settings.anaglyph = false;
    settings.advancedOpengl = false;
    settings.limitFramerate = 0;
    settings.fancyGraphics = scene.fancy;
    settings.ambientOcclusion = scene.fancy;
    settings.difficulty = 2;
    settings.hideGUI = scene.hideGui;
    settings.thirdPersonView = false;
    settings.showDebugInfo = false;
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
