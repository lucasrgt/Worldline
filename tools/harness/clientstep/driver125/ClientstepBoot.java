package net.minecraft.src;

import java.io.File;
import java.util.LinkedHashSet;
import java.util.TreeSet;
import org.lwjgl.opengl.Display;

/**
 * Headless Minecraft 1.2.5 client boot and singleplayer Anvil world loader. Initializes every
 * non-window subsystem in {@code Minecraft.startGame} order, applies Java 8+ determinism
 * neutralizations ({@code World.scheduledTickSet} -> {@code LinkedHashSet}), and drains
 * {@code ThreadedFileIOBase}.
 */
final class ClientstepBoot {
  private ClientstepBoot() {
  }

  static void boot(net.minecraft.client.Minecraft mc, ClientstepScript script, File directory,
      ClientstepBoundaries.Sound sound, ClientstepBoundaries.Recorder recorder) {
    OpenGlHelper.initializeTextures();
    mc.session = new Session("Worldline", "-");
    mc.mcDataDir = directory;
    Class<?> mcType = net.minecraft.client.Minecraft.class;
    ClientstepReflect.set(mc, mcType, "@f:net/minecraft/client/Minecraft:saveLoader",
        new AnvilSaveConverter(new File(directory, "saves")));
    mc.gameSettings = new GameSettings(mc, directory);
    mc.gameSettings.difficulty = script.difficulty;
    mc.texturePackList = new TexturePackList(mc, directory);
    mc.renderEngine = new ClientstepBoundaries.Textures(mc.texturePackList, mc.gameSettings);
    mc.fontRenderer = new FontRenderer(mc.gameSettings, "/font/default.png", mc.renderEngine,
        false);
    mc.standardGalacticFontRenderer = new FontRenderer(
        mc.gameSettings, "/font/alternate.png", mc.renderEngine, false);
    ColorizerWater.setWaterBiomeColorizer(mc.renderEngine.getTextureContents("/misc/watercolor.png"));
    ColorizerGrass.setGrassBiomeColorizer(mc.renderEngine.getTextureContents("/misc/grasscolor.png"));
    ColorizerFoliage.getFoilageBiomeColorizer(
        mc.renderEngine.getTextureContents("/misc/foliagecolor.png"));
    mc.entityRenderer = new EntityRenderer(mc);
    RenderManager.instance.itemRenderer = new ItemRenderer(mc);
    RenderManager.instance.renderEngine = mc.renderEngine;
    RenderManager.instance.options = mc.gameSettings;
    TileEntityRenderer.instance.renderEngine = mc.renderEngine;
    mc.statFileWriter = ClientstepBoundaries.Stats.create();
    AchievementList.openInventory.setStatStringFormatter(new StatStringFormatKeyInv(mc));
    mc.mouseHelper = new MouseHelper(new java.awt.Component() {
      private static final long serialVersionUID = 1L;
    });
    mc.sndManager = sound;
    mc.loadingScreen = new ClientstepBoundaries.Loading(mc);
    mc.renderEngine.registerTextureFX((TextureFX) ClientstepReflect.get(
        mc, mcType, "@f:net/minecraft/client/Minecraft:textureLavaFX"));
    mc.renderEngine.registerTextureFX((TextureFX) ClientstepReflect.get(
        mc, mcType, "@f:net/minecraft/client/Minecraft:textureWaterFX"));
    mc.renderEngine.registerTextureFX(new TexturePortalFX());
    mc.renderEngine.registerTextureFX(new TextureCompassFX(mc));
    mc.renderEngine.registerTextureFX(new TextureWatchFX(mc));
    mc.renderEngine.registerTextureFX(new TextureWaterFlowFX());
    mc.renderEngine.registerTextureFX(new TextureLavaFlowFX());
    mc.renderEngine.registerTextureFX(new TextureFlamesFX(0));
    mc.renderEngine.registerTextureFX(new TextureFlamesFX(1));
    boolean frames = script.render.equals("frames");
    if (frames) {
      ClientstepReflect.set(mc, mcType, "@f:net/minecraft/client/Minecraft:glCapabilities",
          new OpenGlCapsChecker());
    }
    mc.renderGlobal = ClientstepBoundaries.View.create(mc, mc.renderEngine, recorder, frames);
    mc.effectRenderer = new EffectRenderer(mc.theWorld, mc.renderEngine);
    mc.ingameGUI = new GuiIngame(mc);
    ClientstepScript.require(!Display.isCreated(), "headless 1.2.5 boot created a display");
  }

  static void load(net.minecraft.client.Minecraft mc, ClientstepScript script) {
    mc.playerController = new PlayerControllerSP(mc);
    WorldSettings settings = new WorldSettings(script.seed, 0, true, false, WorldType.DEFAULT);
    if (script.world.equals("generated")) {
      mc.startWorld("world", "world", settings);
    } else {
      mc.changeWorld1(null);
      ISaveHandler save = new ClientstepFlatWorld(
          mc.getSaveLoader().getSaveLoader("world", false));
      World world = new World(save, "world", settings);
      mc.statFileWriter.readStat(
          world.isNewWorld ? StatList.createWorldStat : StatList.loadWorldStat, 1);
      mc.statFileWriter.readStat(StatList.startGameStat, 1);
      mc.changeWorld2(world, world.isNewWorld ? "Generating level" : "Loading level");
    }
    stabilizeWorld(mc.theWorld);
    drainIo();
    mc.displayGuiScreen(null);
    ClientstepScript.require(mc.inGameHasFocus, "the 1.2.5 client did not take in-game focus");
  }

  /** Replaces World.scheduledTickSet with a LinkedHashSet so iteration never depends on HashSet. */
  static void stabilizeWorld(World world) {
    if (world == null) {
      return;
    }
    Object current = ClientstepReflect.get(
        world, World.class, "@f:net/minecraft/src/World:scheduledTickSet");
    if (!(current instanceof LinkedHashSet)) {
      TreeSet tree = (TreeSet) ClientstepReflect.get(
          world, World.class, "@f:net/minecraft/src/World:scheduledTickTreeSet");
      ClientstepReflect.set(world, World.class, "@f:net/minecraft/src/World:scheduledTickSet",
          new LinkedHashSet<Object>(tree));
    }
  }

  static void drainIo() {
    try {
      ThreadedFileIOBase.threadedIOInstance.waitForFinish();
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted waiting for ThreadedFileIOBase", error);
    }
  }
}
