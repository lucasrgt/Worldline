/**
 * Coverage category of a client class by its RetroMCP name. Everything not matched is game
 * logic; the excluded families are rendering, GL/windowing, audio, library, and multiplayer
 * networking (unreachable in a singleplayer world). See docs/reference/client-simulation.md.
 */
final class ClientstepCategory {
  private static final String[][] RULES = {
      {"render", "Render"}, {"render", "Model"}, {"render", "Tessellator"},
      {"render", "WorldRenderer"}, {"render", "ItemRenderer"}, {"render", "MapItemRenderer"},
      {"render", "FontRenderer"}, {"render", "Frustrum"}, {"render", "ClippingHelper"},
      {"render", "TileEntitySpecialRenderer"}, {"render", "TileEntityRenderer"},
      {"render", "TileEntityChestRenderer"}, {"render", "TileEntitySignRenderer"},
      {"render", "TileEntityMobSpawnerRenderer"}, {"render", "TileEntityPistonRenderer"},
      {"render", "TileEntityEnchantmentTableRenderer"}, {"render", "ActiveRenderInfo"},
      {"render", "ChestItemRenderHelper"}, {"render", "Colorizer"}, {"render", "Texture"},
      {"render", "ImageBuffer"}, {"render", "ThreadDownloadImage"}, {"render", "EffectRenderer"},
      {"render", "ScreenShotHelper"}, {"render", "ScaledResolution"},
      {"render", "PlayerControllerTest"}, {"gl", "GLAllocation"}, {"gl", "OpenGlCapsChecker"},
      {"gl", "OpenGlHelper"}, {"gl", "GameWindowListener"}, {"gl", "CanvasMinecraftApplet"},
      {"gl", "CanvasIsomPreview"}, {"gl", "IsoImageBuffer"}, {"gl", "CanvasCrashReport"},
      {"gl", "PanelCrashReport"}, {"gl", "MinecraftApplet"}, {"gl", "MinecraftAppletImpl"},
      {"gl", "MinecraftImpl"}, {"gl", "ThreadSleepForever"}, {"gl", "ThreadDownloadResources"},
      {"gl", "ThreadCheckHasPaid"}, {"gl", "ThreadRunIsoClient"}, {"gl", "MouseHelper"},
      {"gl", "GuiParticle"}, {"gl", "Particle"}, {"gl", "PlayerUsageSnooper"}, {"gl", "PostHttp"},
      {"sound", "Sound"}, {"sound", "CodecMus"}, {"sound", "MusInputStream"},
      {"network", "Packet"}, {"network", "NetHandler"}, {"network", "NetClientHandler"},
      {"network", "NetworkManager"}, {"network", "NetworkReader"}, {"network", "NetworkWriter"},
      {"network", "NetworkMasterThread"}, {"network", "ThreadConnect"},
      {"network", "ThreadCloseConnection"}, {"network", "ThreadMonitorConnection"},
      {"network", "WorldClient"}, {"network", "EntityClientPlayerMP"},
      {"network", "EntityOtherPlayerMP"}, {"network", "PlayerControllerMP"},
      {"network", "GuiConnecting"}, {"network", "GuiDownloadTerrain"},
      {"network", "GuiMultiplayer"}, {"network", "GuiConnectFailed"}, {"network", "GuiSleepMP"},
      {"network", "NetClientHandlerEntity"}, {"network", "StatsSyncher"},
      {"network", "ThreadStatSyncher"}};

  private ClientstepCategory() {
  }

  static String of(String named) {
    if (named.startsWith("com/jcraft/") || named.startsWith("paulscode/")) {
      return "sound";
    }
    String simple = named.substring(named.lastIndexOf('/') + 1);
    if (simple.startsWith("J_") || named.startsWith("argo/")) {
      return "library";
    }
    if (simple.startsWith("Entity") && simple.endsWith("FX")) {
      return "render";
    }
    for (String[] rule : RULES) {
      if (simple.startsWith(rule[1])) {
        return rule[0];
      }
    }
    return "logic";
  }
}
