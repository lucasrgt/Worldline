package net.minecraft.src;

import java.io.File;
import org.lwjgl.opengl.Display;

/**
 * Headless Minecraft 1.2.5 client boot and singleplayer Anvil world loader. Initializes every
 * non-window subsystem in {@code Minecraft.startGame} order and drains {@code ThreadedFileIOBase}.
 * {@code World.scheduledTickSet} stays the game's HashSet: its tree bins break ties by identity
 * hash, which {@code -XX:hashCode=2} on every twin JVM makes the same in all four processes.
 */
final class ClientstepBoot {
  private ClientstepBoot() {
  }

  static void boot(net.minecraft.client.Minecraft mc, ClientstepScript script, File directory,
      ClientstepBoundaries.Sound sound, ClientstepBoundaries.Recorder recorder) {
    OpenGlHelper.initializeTextures();
    File dataDir = ClientstepLoaderHooks.dataDir(directory);
    mc.session = new Session(script.player, "-");
    mc.mcDataDir = dataDir;
    Class<?> mcType = net.minecraft.client.Minecraft.class;
    File saves = new File(dataDir, "saves");
    ClientstepReflect.set(mc, mcType, "@f:net/minecraft/client/Minecraft:saveLoader",
        script.world.equals("flat") ? new ClientstepFlatWorld.Saves(saves) : new AnvilSaveConverter(saves));
    mc.gameSettings = new GameSettings(mc, dataDir);
    mc.gameSettings.difficulty = script.difficulty;
    if (script.soundAbove() || script.soundBelow()) {
      sound.enableSeams(script.soundAbove(), script.soundBelow(), mc.gameSettings);
    }
    if (script.soundBelow()) {
      sound.loadSoundSettings(mc.gameSettings);
      ClientstepSeamOps.installSoundPools(sound);
    }
    mc.texturePackList = new TexturePackList(mc, dataDir);
    mc.renderEngine = new ClientstepBoundaries.Textures(mc.texturePackList, mc.gameSettings);
    mc.fontRenderer = new FontRenderer(mc.gameSettings, "/font/default.png", mc.renderEngine,
        false);
    mc.standardGalacticFontRenderer = new FontRenderer(
        mc.gameSettings, "/font/alternate.png", mc.renderEngine, false);
    ClientstepLoaderHooks.onPreLoad(mc);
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
    ClientstepLoaderHooks.onLoadComplete(mc);
    mc.gameSettings.difficulty = script.difficulty;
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
    ClientstepLoaderHooks.afterTextureFX(mc);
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

  /**
   * GuiSelectWorld.selectWorld for a new world: a PlayerControllerSP, Minecraft.startWorld with the
   * script's WorldSettings, then in-game focus. A flat world loads through the same call: its save
   * format builds the surface flat. The file IO thread is drained once the world is loaded.
   */
  static void load(net.minecraft.client.Minecraft mc, ClientstepScript script) {
    mc.playerController = new PlayerControllerSP(mc);
    mc.startWorld("world", "world", new WorldSettings(script.seed, 0, true, false, WorldType.DEFAULT));
    drainIo();
    mc.displayGuiScreen(null);
    ClientstepScript.require(mc.inGameHasFocus, "the 1.2.5 client did not take in-game focus");
  }

  /**
   * Waits until ThreadedFileIOBase has written every queued chunk. AnvilChunkLoader serves a chunk
   * that is still queued from memory, so the wait only fixes the thread timing to one the real
   * client can have.
   */
  static void drainIo() {
    try {
      ThreadedFileIOBase.threadedIOInstance.waitForFinish();
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted waiting for ThreadedFileIOBase", error);
    }
  }
}
