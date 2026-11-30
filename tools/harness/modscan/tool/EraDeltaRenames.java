import java.util.Map;
import java.util.Set;

/**
 * Verified official Minecraft 1.2.5 to Beta 1.7.3 class renames, RetroMCP member renames, and
 * Protocol 29 wire-changed packet classes. Every target is re-checked against official b1.7.3 JAR
 * bytecode before any match is reported.
 */
final class EraDeltaRenames {
  static final Map<String, String> CLASS_RENAMES = Map.ofEntries(
      Map.entry("net/minecraft/src/WorldSavedData", "net/minecraft/src/MapDataBase"),
      Map.entry("net/minecraft/src/EntityFishHook", "net/minecraft/src/EntityFish"),
      Map.entry("net/minecraft/src/EntityBreakingFX", "net/minecraft/src/EntitySlimeFX"),
      Map.entry("net/minecraft/src/GuiDisconnected", "net/minecraft/src/GuiConnectFailed"),
      Map.entry("net/minecraft/src/IntHashMap", "net/minecraft/src/MCHash"),
      Map.entry("net/minecraft/src/IntHashMapEntry", "net/minecraft/src/MCHashEntry"),
      Map.entry("net/minecraft/src/LongHashMap", "net/minecraft/src/PlayerHash"),
      Map.entry("net/minecraft/src/LongHashMapEntry", "net/minecraft/src/PlayerHashEntry"),
      Map.entry("net/minecraft/src/PathFinder", "net/minecraft/src/Pathfinder"),
      Map.entry("net/minecraft/src/Facing", "net/minecraft/src/PistonBlockTextures"),
      Map.entry("net/minecraft/src/ModelSign", "net/minecraft/src/SignModel"),
      Map.entry("net/minecraft/src/PacketCount", "net/minecraft/src/PacketCounter"),
      Map.entry("net/minecraft/src/ItemMetadata", "net/minecraft/src/ItemLog"),
      Map.entry("net/minecraft/src/AnvilChunkLoader", "net/minecraft/src/McRegionChunkLoader"),
      Map.entry("net/minecraft/src/AnvilSaveConverter",
          "net/minecraft/src/SaveConverterMcRegion"),
      Map.entry("net/minecraft/src/AnvilSaveHandler", "net/minecraft/src/SaveOldDir"),
      Map.entry("net/minecraft/src/PlayerControllerCreative",
          "net/minecraft/src/PlayerControllerTest"));

  static final Map<String, String> MEMBER_RENAMES = Map.ofEntries(
      Map.entry("net/minecraft/src/World#f:isRemote", "multiplayerWorld"),
      Map.entry("net/minecraft/src/World#m:spawnEntityInWorld", "entityJoinedWorld"),
      Map.entry("net/minecraft/src/World#m:getSaveHandler", "getWorldFile"),
      Map.entry("net/minecraft/src/World#m:updateLightByType", "scheduleLightingUpdate"),
      Map.entry("net/minecraft/src/World#m:playAuxSFX", "func_28106_e"),
      Map.entry("net/minecraft/src/World#m:getBlockDensity", "func_675_a"),
      Map.entry("net/minecraft/src/World#m:isRaining", "func_27161_C"),
      Map.entry("net/minecraft/src/Container#m:mergeItemStack", "func_28125_a"),
      Map.entry("net/minecraft/src/Container#m:transferStackInSlot", "getStackInSlot"),
      Map.entry("net/minecraft/src/NBTTagList#m:appendTag", "setTag"),
      Map.entry("net/minecraft/src/Block#m:setTickRandomly", "setTickOnLoad"),
      Map.entry("net/minecraft/src/Block#m:getMixedBrightnessForBlock", "getBlockBrightness"),
      Map.entry("net/minecraft/src/Entity#m:setDead", "setEntityDead"),
      Map.entry("net/minecraft/src/Entity#m:getBrightness", "getEntityBrightness"),
      Map.entry("net/minecraft/src/IInventory#m:isUseableByPlayer", "canInteractWith"),
      Map.entry("net/minecraft/src/RenderBlocks#m:renderBlockAsItem", "renderBlockOnInventory"),
      Map.entry("net/minecraft/src/StepSound#m:getBreakSound", "stepSoundDir"),
      Map.entry("net/minecraft/src/StepSound#m:getStepSound", "func_1145_d"),
      Map.entry("net/minecraft/src/GuiScreen#f:allowUserInput", "field_948_f"),
      Map.entry("net/minecraft/src/ItemStack#m:loadItemStackFromNBT", "<init>"));

  static final Set<String> PROTOCOL_29_CHANGED = Set.of(
      "Packet0KeepAlive", "Packet1Login", "Packet2Handshake", "Packet3Chat",
      "Packet8UpdateHealth", "Packet9Respawn", "Packet15Place", "Packet24MobSpawn",
      "Packet51MapChunk", "Packet52MultiBlockChange", "Packet61DoorChange",
      "Packet70Bed", "Packet100OpenWindow", "Packet102WindowClick",
      "Packet103SetSlot", "Packet104WindowItems", "Packet255KickDisconnect");

  private EraDeltaRenames() {
  }
}
