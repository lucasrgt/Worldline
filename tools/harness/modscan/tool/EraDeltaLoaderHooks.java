import java.util.Map;
import java.util.Set;

/**
 * Classifies Forge, FML, and ModLoader surfaces, loader callback overrides, and Forge-injected
 * hooks on vanilla Minecraft 1.2.5 classes.
 */
final class EraDeltaLoaderHooks {
  private static final Set<String> MODLOADER_CLASSES = Set.of(
      "ModLoader", "BaseMod", "BaseModMp", "ModLoaderMp", "MLProp",
      "EntityRendererProxy", "Packet230ModLoader");

  private static final Set<String> FORGE_VANILLA_HOOKS = Set.of(
      "addCreativeItems", "getTextureFile", "getBlockDropped", "getBlockEntity",
      "getTileEntity", "hasTileEntity", "getHardness", "getLightValue",
      "isBlockSolidOnSide", "isBlockNormalCube", "isFlammable", "getFlammability",
      "getFireSpreadSpeed", "isFireSource", "isLadder", "isAirBlock",
      "isBlockReplaceable", "isWood", "isLeaves", "removeBlockByPlayer",
      "quantityDropped", "canConnectRedstone", "canMakeSlopes", "getBasicRailMetadata",
      "getRailMaxSpeed", "hasPowerBit", "isFlexibleRail", "onMinecartPass",
      "onItemUseFirst", "onUsingItemTick", "onBlockStartBreak", "getRenderPasses",
      "isRepairable", "getIconIndex", "getArmorTextureFile", "canUpdate",
      "getDescriptionPacket", "onDataPacket", "getEntityData", "openGui",
      "getSaveFolder", "canBeRidden", "getCartItem", "getCollisionHandler",
      "setCollisionHandler", "getMaxSpeedRail", "setMaxSpeedRail", "isPoweredCart",
      "isStorageCart", "setCanUseRail", "setDragAir", "setMaxSpeedAirLateral",
      "setMaxSpeedAirVertical", "addSmelting", "getSmeltingResult", "subHit",
      "defaultDragAir", "defaultMaxSpeedAirLateral", "defaultMaxSpeedAirVertical");

  private static final Set<String> RAIL_ONLY_HOOKS = Set.of(
      "canMakeSlopes", "getBasicRailMetadata", "getRailMaxSpeed", "hasPowerBit",
      "isFlexibleRail", "onMinecartPass");

  private static final Map<String, String> LOADER_CALLBACK_OWNERS = Map.ofEntries(
      Map.entry("clientSideRequired", "forge/NetworkMod"),
      Map.entry("serverSideRequired", "forge/NetworkMod"),
      Map.entry("getNameAndVersion", "forge/NetworkMod"),
      Map.entry("setup", "cpw/mods/fml/client/FMLTextureFX"),
      Map.entry("getTextureFile", "forge/ITextureProvider"),
      Map.entry("getArmorTextureFile", "forge/IArmorTextureProvider"),
      Map.entry("getStartInventorySide", "forge/ISidedInventory"),
      Map.entry("getSizeInventorySide", "forge/ISidedInventory"),
      Map.entry("canConnectRedstone", "forge/IConnectRedstone"),
      Map.entry("onConnect", "forge/IConnectionHandler"),
      Map.entry("onLogin", "forge/IConnectionHandler"),
      Map.entry("onDisconnect", "forge/IConnectionHandler"),
      Map.entry("onPacketData", "forge/IPacketHandler"),
      Map.entry("onTakenFromCrafting", "forge/ICraftingHandler"),
      Map.entry("getItemBurnTime", "forge/IFuelHandler"),
      Map.entry("getGuiElement", "forge/IGuiHandler"),
      Map.entry("handleRenderType", "forge/IItemRenderer"),
      Map.entry("shouldUseRenderHelper", "forge/IItemRenderer"),
      Map.entry("renderItem", "forge/IItemRenderer"),
      Map.entry("onEntityCollision", "forge/IMinecartCollisionHandler"),
      Map.entry("getCollisionBox", "forge/IMinecartCollisionHandler"),
      Map.entry("getMinecartCollisionBox", "forge/IMinecartCollisionHandler"),
      Map.entry("getBoundingBox", "forge/IMinecartCollisionHandler"),
      Map.entry("onMinecartUpdate", "forge/IMinecartHandler"),
      Map.entry("onMinecartEntityCollision", "forge/IMinecartHandler"),
      Map.entry("onMinecartInteract", "forge/IMinecartHandler"),
      Map.entry("adjustVelocity", "forge/IMinecartHandler"),
      Map.entry("canRenderInPass", "forge/IMultipassRender"),
      Map.entry("registerOre", "forge/IOreHandler"),
      Map.entry("onWorldLoad", "forge/ISaveEventHandler"),
      Map.entry("onWorldSave", "forge/ISaveEventHandler"),
      Map.entry("onChunkLoad", "forge/ISaveEventHandler"),
      Map.entry("onChunkUnload", "forge/ISaveEventHandler"),
      Map.entry("onChunkSaveData", "forge/ISaveEventHandler"),
      Map.entry("onChunkLoadData", "forge/ISaveEventHandler"),
      Map.entry("canUnloadChunk", "forge/IChunkLoadHandler"),
      Map.entry("addActiveChunks", "forge/IChunkLoadHandler"),
      Map.entry("canUpdateEntity", "forge/IChunkLoadHandler"),
      Map.entry("onEntityInteract", "forge/IEntityInteractHandler"),
      Map.entry("isShearable", "forge/IShearable"),
      Map.entry("onSheared", "forge/IShearable"),
      Map.entry("getSpecialExplosionResistance", "forge/ISpecialResistance"),
      Map.entry("readSpawnData", "forge/ISpawnHandler"),
      Map.entry("writeSpawnData", "forge/ISpawnHandler"),
      Map.entry("fillCustomBucket", "forge/IBucketHandler"));

  private static final Set<String> BASEMOD_CALLBACKS = Set.of(
      "load", "modsLoaded", "getVersion", "getPriorities", "addFuel", "addRenderer",
      "generateSurface", "generateNether", "onTickInGame", "onTickInGUI",
      "keyboardEvent", "registerAnimation", "renderInvBlock", "renderWorldBlock",
      "receiveCustomPacket", "onPacket250Received", "takenFromCrafting",
      "takenFromFurnace", "onItemPickup", "dispenseEntity", "clientConnect",
      "clientDisconnect");

  private EraDeltaLoaderHooks() {
  }

  static String loaderSurfaceOf(String internalClass) {
    if (internalClass.startsWith("forge/") || internalClass.startsWith("net/minecraftforge/")) {
      return "forge";
    }
    if (internalClass.startsWith("cpw/mods/fml/")) return "fml";
    if (MODLOADER_CLASSES.contains(internalClass)) return "modloader";
    return null;
  }

  static boolean isForgeVanillaHookOverride(String methodName) {
    return FORGE_VANILLA_HOOKS.contains(methodName);
  }

  static String resolveLoaderCallbackOwner(String methodName, Set<String> loaderParents) {
    String owner = LOADER_CALLBACK_OWNERS.get(methodName);
    if (owner != null && loaderParents.contains(owner)) return owner;
    if (BASEMOD_CALLBACKS.contains(methodName)
        && (loaderParents.contains("BaseMod") || loaderParents.contains("forge/NetworkMod"))) {
      return "BaseMod";
    }
    return null;
  }

  /** Maps Forge vanilla hook overrides/calls on Block/Item subclasses to the patched base class. */
  static String canonicalHookOwner(String namedVanillaClass, String hookName, EraJarIndex mc125) {
    if (RAIL_ONLY_HOOKS.contains(hookName)) return namedVanillaClass;
    for (EraDeltaModels.ClassInfo ci : mc125.namedHierarchy(namedVanillaClass)) {
      if ("net/minecraft/src/Block".equals(ci.named)) return "net/minecraft/src/Block";
      if ("net/minecraft/src/Item".equals(ci.named)) return "net/minecraft/src/Item";
      if ("net/minecraft/src/TileEntity".equals(ci.named)) return "net/minecraft/src/TileEntity";
      if ("getEntityData".equals(hookName) && "net/minecraft/src/Entity".equals(ci.named)) {
        return "net/minecraft/src/Entity";
      }
    }
    return namedVanillaClass;
  }
}
