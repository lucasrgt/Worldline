/**
 * Coverage category of a client class by its RetroMCP name. Everything not matched is game
 * logic; the excluded families are rendering, GL/windowing, audio, and multiplayer networking
 * (unreachable in a singleplayer world). The list is documented in docs/CLIENT_LOCKSTEP.md.
 */
final class ClientstepCategory {
  private static final String[][] RULES = {
      {"render", "Render"}, {"render", "Model"}, {"render", "Tessellator"}, {"render", "WorldRenderer"},
      {"render", "ItemRenderer"}, {"render", "MapItemRenderer"}, {"render", "FontRenderer"},
      {"render", "Frustrum"}, {"render", "ClippingHelper"}, {"render", "TileEntitySpecialRenderer"},
      {"render", "TileEntityRenderer"}, {"render", "TileEntityChestRenderer"},
      {"render", "TileEntitySignRenderer"}, {"render", "TileEntityMobSpawnerRenderer"},
      {"render", "TileEntityPistonRenderer"}, {"render", "Texture"}, {"render", "ImageBuffer"},
      {"render", "ThreadDownloadImage"}, {"render", "EntityFX"}, {"render", "EntityBubbleFX"},
      {"render", "EntitySmokeFX"}, {"render", "EntityNoteFX"}, {"render", "EntityPortalFX"},
      {"render", "EntityExplodeFX"}, {"render", "EntityFlameFX"}, {"render", "EntityLavaFX"},
      {"render", "EntityFootStepFX"}, {"render", "EntitySplashFX"}, {"render", "EntityReddustFX"},
      {"render", "EntitySlimeFX"}, {"render", "EntitySnowShovelFX"}, {"render", "EntityHeartFX"},
      {"render", "EntityRainFX"}, {"render", "EntityDiggingFX"}, {"render", "EntityPickupFX"},
      {"render", "EffectRenderer"}, {"render", "ScreenShotHelper"}, {"render", "ScaledResolution"},
      {"render", "PlayerControllerTest"}, {"gl", "GLAllocation"}, {"gl", "OpenGlCapsChecker"},
      {"gl", "OpenGlHelper"}, {"gl", "GameWindowListener"}, {"gl", "CanvasMinecraftApplet"},
      {"gl", "CanvasIsomPreview"}, {"gl", "IsoImageBuffer"}, {"gl", "CanvasCrashReport"},
      {"gl", "PanelCrashReport"}, {"gl", "MinecraftApplet"}, {"gl", "MinecraftAppletImpl"},
      {"gl", "MinecraftImpl"}, {"gl", "ThreadSleepForever"}, {"gl", "ThreadDownloadResources"},
      {"gl", "ThreadCheckHasPaid"}, {"gl", "ThreadRunIsoClient"}, {"gl", "MouseHelper"}, {"gl", "GuiParticle"},
      {"gl", "Particle"}, {"sound", "Sound"}, {"sound", "CodecMus"}, {"sound", "MusInputStream"},
      {"network", "Packet"}, {"network", "NetHandler"}, {"network", "NetClientHandler"},
      {"network", "NetworkManager"}, {"network", "NetworkReader"}, {"network", "NetworkWriter"},
      {"network", "NetworkMasterThread"}, {"network", "ThreadConnect"}, {"network", "ThreadCloseConnection"},
      {"network", "ThreadMonitorConnection"}, {"network", "WorldClient"}, {"network", "EntityClientPlayerMP"},
      {"network", "EntityOtherPlayerMP"}, {"network", "PlayerControllerMP"}, {"network", "GuiConnecting"},
      {"network", "GuiDownloadTerrain"}, {"network", "GuiMultiplayer"}, {"network", "GuiConnectFailed"},
      {"network", "GuiSleepMP"}, {"network", "NetClientHandlerEntity"}, {"network", "StatsSyncher"},
      {"network", "ThreadStatSyncher"}};

  private ClientstepCategory() {
  }

  static String of(String named) {
    if (named.startsWith("com/jcraft/") || named.startsWith("paulscode/"))
      return "sound"; // JOrbis and the paulscode sound system, bundled in the JAR
    if (named.startsWith("J_") || named.startsWith("argo/"))
      return "library"; // the bundled JSON parser
    String simple = named.substring(named.lastIndexOf('/') + 1);
    for (String[] rule : RULES)
      if (simple.startsWith(rule[1]))
        return rule[0];
    return "logic";
  }
}
