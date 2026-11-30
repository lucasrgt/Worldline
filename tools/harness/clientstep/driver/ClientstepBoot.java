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
    mc.session = new Session("Worldline", "-");
    ClientstepReflect.set(mc, net.minecraft.client.Minecraft.class, "@f:net/minecraft/client/Minecraft:mcDataDir",
        directory);
    ClientstepReflect.set(mc, net.minecraft.client.Minecraft.class, "@f:net/minecraft/client/Minecraft:saveLoader",
        new SaveConverterMcRegion(new File(directory, "saves")));
    mc.gameSettings = new GameSettings(mc, directory);
    mc.gameSettings.difficulty = script.difficulty;
    if (script.trace >= 2)
      sound.enableFeel(mc.gameSettings);
    mc.texturePackList = new TexturePackList(mc, directory);
    mc.renderEngine = new ClientstepBoundaries.Textures(mc.texturePackList, mc.gameSettings);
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
    boolean frames = script.render.equals("frames");
    if (frames) // Minecraft.startGame builds it right after the GL state; RenderGlobal reads it
      ClientstepReflect.set(mc, type, "@f:net/minecraft/client/Minecraft:glCapabilities", new OpenGlCapsChecker());
    ClientstepBoundaries.View view = ClientstepBoundaries.View.create(mc, mc.renderEngine, recorder, frames);
    mc.renderGlobal = view;
    ClientstepFeel.Effects effects = new ClientstepFeel.Effects(mc.theWorld, mc.renderEngine, script.trace >= 2);
    view.bind(effects);
    mc.effectRenderer = effects;
    mc.ingameGUI = new GuiIngame(mc);
    ClientstepScript.require(!Display.isCreated(), "headless boot created a display");
    return effects;
  }

  /** GuiSelectWorld.selectWorld: a PlayerControllerSP, Minecraft.startWorld, then in-game focus. */
  static void load(net.minecraft.client.Minecraft mc, ClientstepScript script) {
    mc.playerController = new PlayerControllerSP(mc);
    if (script.world.equals("generated")) {
      mc.startWorld("world", "world", script.seed);
    } else {
      mc.changeWorld1(null);
      ISaveHandler save = new ClientstepFlatWorld(mc.getSaveLoader().getSaveLoader("world", false));
      World world = new World(save, "world", script.seed);
      mc.statFileWriter.readStat(world.isNewWorld ? StatList.createWorldStat : StatList.loadWorldStat, 1);
      mc.statFileWriter.readStat(StatList.startGameStat, 1);
      mc.changeWorld2(world, world.isNewWorld ? "Generating level" : "Loading level");
    }
    mc.displayGuiScreen(null);
    ClientstepScript.require(mc.inGameHasFocus, "the client did not take in-game focus");
  }
}
