package net.minecraft.src;

import java.io.File;
import org.lwjgl.opengl.Display;

/** Builds the headless client object graph and loads the script's singleplayer world. */
final class ClientstepBoot {
  private ClientstepBoot() {
  }

  /** Minecraft.startGame without the window, GL setup, audio, resource download and menus. */
  static ClientstepFeel.Effects boot(net.minecraft.client.Minecraft mc, ClientstepScript script,
      File directory, ClientstepBoundaries.Sound sound, ClientstepBoundaries.Recorder recorder,
      ClientstepStats stats) {
    mc.session = new Session(script.player, "-");
    ClientstepReflect.set(mc, net.minecraft.client.Minecraft.class, "@f:net/minecraft/client/Minecraft:mcDataDir",
        directory);
    ClientstepLoaderHooks.beforeBoot(mc, directory);
    File saves = new File(directory, "saves");
    ClientstepReflect.set(mc, net.minecraft.client.Minecraft.class, "@f:net/minecraft/client/Minecraft:saveLoader",
        ClientstepLoaderHooks.saveLoader(mc, saves, script.world.equals("flat")));
    mc.gameSettings = new GameSettings(mc, directory);
    mc.gameSettings.difficulty = script.difficulty;
    if (script.trace >= 2)
      sound.enableFeel(mc.gameSettings);
    if (script.soundAbove() || script.soundBelow())
      sound.enableSeams(script.soundAbove(), script.soundBelow(), mc.gameSettings);
    if (script.soundBelow()) {
      ClientstepSeamOps.installSoundPools(sound);
      sound.loadSoundSettings(mc.gameSettings);
    }
    mc.texturePackList = new TexturePackList(mc, directory);
    mc.renderEngine = new ClientstepBoundaries.Textures(mc.texturePackList, mc.gameSettings);
    ClientstepLoaderHooks.afterTextures(mc);
    mc.fontRenderer = new FontRenderer(mc.gameSettings, "/font/default.png", mc.renderEngine);
    mc.entityRenderer = new EntityRenderer(mc);
    mc.statFileWriter = ClientstepBoundaries.Stats.create(stats, mc.session);
    AchievementList.openInventory.setStatStringFormatter(new StatStringFormatKeyInv(mc));
    mc.mouseHelper = new MouseHelper(new java.awt.Component() {
      private static final long serialVersionUID = 1L;
    });
    mc.sndManager = sound;
    mc.loadingScreen = new ClientstepBoundaries.Loading(mc);
    Class<?> type = net.minecraft.client.Minecraft.class;
    if (!ClientstepLoaderHooks.isStationApi()) {
      mc.renderEngine.registerTextureFX((TextureFX) ClientstepReflect.get(mc, type,
          "@f:net/minecraft/client/Minecraft:textureLavaFX"));
      mc.renderEngine.registerTextureFX((TextureFX) ClientstepReflect.get(mc, type,
          "@f:net/minecraft/client/Minecraft:textureWaterFX"));
      mc.renderEngine.registerTextureFX(new TexturePortalFX());
      mc.renderEngine.registerTextureFX(new TextureCompassFX(mc));
      mc.renderEngine.registerTextureFX(new TextureWatchFX(mc));
      mc.renderEngine.registerTextureFX(new TextureWaterFlowFX());
      mc.renderEngine.registerTextureFX(new TextureLavaFlowFX());
      mc.renderEngine.registerTextureFX(new TextureFlamesFX(0));
      mc.renderEngine.registerTextureFX(new TextureFlamesFX(1));
    }
    boolean frames = script.render.equals("frames");
    if (frames) // Minecraft.startGame builds it right after the GL state; RenderGlobal reads it
      ClientstepReflect.set(mc, type, "@f:net/minecraft/client/Minecraft:glCapabilities", new OpenGlCapsChecker());
    ClientstepBoundaries.View view = ClientstepBoundaries.View.create(mc, mc.renderEngine, recorder, frames);
    mc.renderGlobal = view;
    ClientstepFeel.Effects effects = new ClientstepFeel.Effects(mc.theWorld, mc.renderEngine, script.trace >= 2);
    view.bind(effects);
    mc.effectRenderer = effects;
    mc.ingameGUI = new GuiIngame(mc);
    ClientstepLoaderHooks.afterBoot(mc);
    ClientstepScript.require(!Display.isCreated(), "headless boot created a display");
    return effects;
  }

  /**
   * GuiSelectWorld.selectWorld: a PlayerControllerSP, Minecraft.startWorld, then in-game focus.
   * A flat world loads through the same call: its save format builds the surface flat.
   */
  static void load(net.minecraft.client.Minecraft mc, ClientstepScript script) {
    mc.playerController = new PlayerControllerSP(mc);
    mc.startWorld("world", "world", script.seed);
    mc.displayGuiScreen(null);
    ClientstepScript.require(mc.inGameHasFocus, "the client did not take in-game focus");
  }
}
