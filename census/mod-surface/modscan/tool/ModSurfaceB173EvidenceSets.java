import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Domain class and hook sets for {@link ModSurfaceB173Evidence}, mirroring the committed Beta
 * 1.7.3 render, saves, worldgen, wire, and client-simulation coverage suites.
 */
final class ModSurfaceB173EvidenceSets {
  static final Set<String> SERVER_COVERED_INTERFACES = setOf(
      "net/minecraft/src/IAnimals",
      "net/minecraft/src/IBlockAccess",
      "net/minecraft/src/IChunkLoader",
      "net/minecraft/src/IChunkProvider",
      "net/minecraft/src/ICommandListener",
      "net/minecraft/src/ICrafting",
      "net/minecraft/src/IInventory",
      "net/minecraft/src/IMob",
      "net/minecraft/src/IPlayerFileData",
      "net/minecraft/src/IProgressUpdate",
      "net/minecraft/src/IRecipe",
      "net/minecraft/src/ISaveFormat",
      "net/minecraft/src/ISaveHandler",
      "net/minecraft/src/IStatType",
      "net/minecraft/src/IUpdatePlayerListBox",
      "net/minecraft/src/IWorldAccess");

  static final Set<String> WIRE_CORE_CLASSES = setOf(
      "net/minecraft/src/DataWatcher",
      "net/minecraft/src/EntityClientPlayerMP",
      "net/minecraft/src/EntityOtherPlayerMP",
      "net/minecraft/src/GuiChat",
      "net/minecraft/src/GuiConnecting",
      "net/minecraft/src/GuiSleepMP",
      "net/minecraft/src/NetClientHandler",
      "net/minecraft/src/NetHandler",
      "net/minecraft/src/NetworkManager",
      "net/minecraft/src/Packet",
      "net/minecraft/src/PlayerControllerMP",
      "net/minecraft/src/WorldClient");

  static final Set<String> SAVES_CLASSES = setOf(
      "net/minecraft/src/CompressedStreamTools",
      "net/minecraft/src/MapData",
      "net/minecraft/src/MapStorage",
      "net/minecraft/src/McRegionChunkLoader",
      "net/minecraft/src/NBTBase",
      "net/minecraft/src/NBTTagByte",
      "net/minecraft/src/NBTTagByteArray",
      "net/minecraft/src/NBTTagCompound",
      "net/minecraft/src/NBTTagDouble",
      "net/minecraft/src/NBTTagEnd",
      "net/minecraft/src/NBTTagFloat",
      "net/minecraft/src/NBTTagInt",
      "net/minecraft/src/NBTTagList",
      "net/minecraft/src/NBTTagLong",
      "net/minecraft/src/NBTTagShort",
      "net/minecraft/src/NBTTagString",
      "net/minecraft/src/PlayerNBTManager",
      "net/minecraft/src/RegionFile",
      "net/minecraft/src/RegionFileCache",
      "net/minecraft/src/RegionFileChunkBuffer",
      "net/minecraft/src/SaveConverterMcRegion",
      "net/minecraft/src/SaveFormatOld",
      "net/minecraft/src/SaveHandler",
      "net/minecraft/src/SaveOldDir",
      "net/minecraft/src/WorldInfo",
      "net/minecraft/src/WorldSavedData");

  static final Set<String> CLIENT_PROVEN_CLASSES = setOf(
      "net/minecraft/client/Minecraft",
      "net/minecraft/src/EntityPlayerSP",
      "net/minecraft/src/EnumOptions",
      "net/minecraft/src/GameSettings",
      "net/minecraft/src/KeyBinding",
      "net/minecraft/src/MouseFilter",
      "net/minecraft/src/MouseHelper",
      "net/minecraft/src/MovementInput",
      "net/minecraft/src/MovementInputFromOptions",
      "net/minecraft/src/PlayerController",
      "net/minecraft/src/PlayerControllerSP",
      "net/minecraft/src/ScaledResolution",
      "net/minecraft/src/ScreenShotHelper",
      "net/minecraft/src/SoundManager",
      "net/minecraft/src/StatFileWriter",
      "net/minecraft/src/StatsSyncher",
      "net/minecraft/src/Timer");

  static final Set<String> RENDER_PROVEN_CLASSES = setOf(
      "net/minecraft/src/ChatLine",
      "net/minecraft/src/ClippingHelper",
      "net/minecraft/src/ClippingHelperImpl",
      "net/minecraft/src/ColorizerFoliage",
      "net/minecraft/src/ColorizerGrass",
      "net/minecraft/src/ColorizerWater",
      "net/minecraft/src/EntityFX",
      "net/minecraft/src/EntityRenderer",
      "net/minecraft/src/EntitySorter",
      "net/minecraft/src/FontRenderer",
      "net/minecraft/src/Frustrum",
      "net/minecraft/src/GLAllocation",
      "net/minecraft/src/Gui",
      "net/minecraft/src/GuiAchievement",
      "net/minecraft/src/GuiButton",
      "net/minecraft/src/GuiContainer",
      "net/minecraft/src/GuiIngame",
      "net/minecraft/src/GuiParticle",
      "net/minecraft/src/GuiScreen",
      "net/minecraft/src/GuiSlider",
      "net/minecraft/src/GuiSlot",
      "net/minecraft/src/GuiSmallButton",
      "net/minecraft/src/GuiTextField",
      "net/minecraft/src/ItemRenderer",
      "net/minecraft/src/ModelBase",
      "net/minecraft/src/ModelBed",
      "net/minecraft/src/ModelBiped",
      "net/minecraft/src/ModelBoat",
      "net/minecraft/src/ModelChicken",
      "net/minecraft/src/ModelCow",
      "net/minecraft/src/ModelCreeper",
      "net/minecraft/src/ModelGhast",
      "net/minecraft/src/ModelMinecart",
      "net/minecraft/src/ModelPig",
      "net/minecraft/src/ModelQuadruped",
      "net/minecraft/src/ModelRenderer",
      "net/minecraft/src/ModelSheep1",
      "net/minecraft/src/ModelSheep2",
      "net/minecraft/src/ModelSkeleton",
      "net/minecraft/src/ModelSlime",
      "net/minecraft/src/ModelSpider",
      "net/minecraft/src/ModelSquid",
      "net/minecraft/src/ModelWolf",
      "net/minecraft/src/ModelZombie",
      "net/minecraft/src/PositionTextureVertex",
      "net/minecraft/src/Render",
      "net/minecraft/src/RenderBlocks",
      "net/minecraft/src/RenderEngine",
      "net/minecraft/src/RenderGlobal",
      "net/minecraft/src/RenderHelper",
      "net/minecraft/src/RenderItem",
      "net/minecraft/src/RenderList",
      "net/minecraft/src/RenderLiving",
      "net/minecraft/src/RenderManager",
      "net/minecraft/src/RenderSorter",
      "net/minecraft/src/SignModel",
      "net/minecraft/src/Tessellator",
      "net/minecraft/src/TextureFX",
      "net/minecraft/src/TexturePackBase",
      "net/minecraft/src/TexturePackCustom",
      "net/minecraft/src/TexturePackDefault",
      "net/minecraft/src/TexturePackList",
      "net/minecraft/src/TexturedQuad",
      "net/minecraft/src/TileEntityRenderer",
      "net/minecraft/src/TileEntitySignRenderer",
      "net/minecraft/src/TileEntitySpecialRenderer",
      "net/minecraft/src/WorldRenderer");

  static final Set<String> RENDER_CLASS_PREFIXES = setOf(
      "ClippingHelper", "Colorizer", "EffectRenderer", "EntityFX", "EntityRenderer",
      "EntitySorter", "FontRenderer", "Frustrum", "GLAllocation", "Gui", "ItemRenderer",
      "LoadingScreenRenderer", "MapItemRenderer", "Model", "OpenGl", "PositionTextureVertex",
      "Render", "ScaledResolution", "SignModel", "Tessellator", "Texture", "TexturedQuad",
      "TileEntityMobSpawnerRenderer", "TileEntityRenderer", "TileEntitySpecialRenderer",
      "WorldRenderer");

  static final Set<String> CLIENT_RENDER_METHODS = setOf(
      "getBlockTexture", "getBlockTextureFromSide", "getBlockTextureFromSideAndMetadata",
      "shouldSideBeRendered", "colorMultiplier", "getBlockColor", "getRenderColor",
      "getRenderBlockPass", "randomDisplayTick", "getBlockBrightness", "getIconIndex",
      "getIconFromDamage", "getColorFromDamage", "getEntityTexture", "getShadowSize",
      "isInRangeToRenderDist", "isInRangeToRenderVec3D", "getTexture", "getRenderType",
      "isFull3D", "shouldRotateAroundWhenRendering", "setBlockBoundsForItemRender");

  private ModSurfaceB173EvidenceSets() {
  }

  private static Set<String> setOf(String... values) {
    return Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(values)));
  }
}
