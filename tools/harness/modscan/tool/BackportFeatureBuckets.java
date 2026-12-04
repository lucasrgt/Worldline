import java.util.List;
import java.util.Set;

/**
 * Deterministic feature-bucket taxonomy for {@code 1.2.5-only} vanilla members called by Minecraft
 * 1.2.5 mods, driving the 1.2.5-to-Beta-1.7.3 bridge translation scope.
 */
final class BackportFeatureBuckets {
  static final List<String> ALL_BUCKETS = List.of(
      "enchanting",
      "potions",
      "xp",
      "the-end",
      "hunger",
      "anvil-chunks",
      "height-256",
      "ids-4096",
      "biomes-worldgen",
      "entity-ai",
      "villages-npcs",
      "creative-mode",
      "damage-sources",
      "rendering-lightmap-models",
      "networking-1.2.5",
      "item-nbt-and-actions",
      "blocks-items-1.2.5",
      "mobs-entities-1.2.5",
      "gui-inventory-1.2.5",
      "core-world-math-1.2.5");

  private static final Set<String> ENCHANT_MEMBERS = Set.of(
      "standardGalacticFontRenderer", "enchantItem", "func_40593_a", "hasEffect",
      "isItemTool", "enchantments", "bookcase", "createStackedBlock",
      "func_50074_q", "quantityDroppedWithBonus");

  private static final Set<String> POTION_MEMBERS = Set.of(
      "handleEntityEffect", "handleRemoveEntityEffect", "brewingStand", "cauldron",
      "netherStalk", "netherStalkSeeds", "blazePowder", "blazeRod",
      "fermentedSpiderEye", "ghastTear", "glassBottle", "magmaCream",
      "potion", "speckledMelon", "spiderEye", "goldNugget", "drink");

  private static final Set<String> XP_MEMBERS = Set.of(
      "addExperience", "removeExperience", "getExperiencePoints", "setXPStats",
      "isPlayer", "handleEntityExpOrb", "handleExperience");

  private static final Set<String> END_MEMBERS = Set.of(
      "enderPearl", "eyeOfEnder", "dragonEgg", "whiteStone",
      "getEntrancePortalLocation", "theEnd", "theEnd2");

  private static final Set<String> HUNGER_MEMBERS = Set.of(
      "addExhaustion", "canEat", "shouldHeal", "eat", "beefCooked", "beefRaw",
      "chickenCooked", "chickenRaw", "melon", "melonSeeds", "melonStem",
      "pumpkinStem", "pumpkinSeeds", "rottenFlesh", "fertilizeStem",
      "isSprinting", "setSprinting");

  private static final Set<String> HEIGHT_MEMBERS = Set.of(
      "getHeight", "getTopFilledSegment", "getAverageGroundLevel", "getYLocation");

  private static final Set<String> ANVIL_CHUNK_MEMBERS = Set.of(
      "getBlockStorageArray", "getBiomeArray", "func_48490_a",
      "enqueueRelightChecks", "resetRelightChecks", "updateSkylight",
      "getPrecipitationHeight", "getBlockLightOpacity", "populateChunk",
      "getChunkCoordIntPair");

  private static final Set<String> BIOME_WORLDGEN_CLASSES = Set.of(
      "BiomeCache", "BiomeGenBase", "IntCache", "WorldChunkManager", "WorldType",
      "WorldSettings", "WorldGenBigMushroom", "WorldGenHugeTrees", "MapGenBase",
      "MapGenMineshaft", "MapGenRavine", "MapGenStronghold", "MapGenStructure",
      "MapGenVillage", "StructureStart", "StructureStrongholdStart",
      "WeightedRandom", "SpawnerAnimals", "WorldGenerator");

  private static final Set<String> BIOME_WORLDGEN_MEMBERS = Set.of(
      "getTerrainType", "terrainType", "getBiomeGenForCoords", "canSnowAt",
      "getGameType", "isHardcoreModeEnabled", "serverMode", "difficultySetting",
      "creativeMode", "difficulty", "gameMode", "func_48217_e", "func_48218_b",
      "getWorldHasNoSky", "getMoonPhase", "getVoidFogYFactor", "getSeaLevel",
      "findClosestStructure", "getPossibleCreatures");

  private static final Set<String> AI_CLASSES = Set.of(
      "PathNavigate", "EntityLookHelper", "EntityMoveHelper", "EntityJumpHelper",
      "EntityBodyHelper", "EntitySenses", "RandomPositionGenerator",
      "EntityAgeable", "EntityTameable", "EnumCreatureAttribute");

  private static final Set<String> AI_MEMBERS = Set.of(
      "tasks", "targetTasks", "isAIEnabled", "updateAITasks", "updateAITick",
      "getNavigator", "getLookHelper", "moveHelper", "bodyHelper", "jumpTicks",
      "func_48090_aM", "getAttackTarget", "setAttackTarget", "getAITarget",
      "setRevengeTarget", "revengeTimer", "setLastAttackingEntity",
      "attackEntityAsMob", "fleeingTick", "func_48098_g", "func_48079_f",
      "prevRotationYawHead", "rotationYawHead", "detachHome", "setHomeArea",
      "getCreatureAttribute", "isEntityUndead", "inLove", "isWheat",
      "spawnBabyAnimal", "eatGrassBonus", "getSpeedModifier", "getRNG",
      "isClientWorld", "onDeathUpdate", "isChild");

  private static final Set<String> CREATIVE_MEMBERS = Set.of(
      "capabilities", "flyToggleTimer", "func_50009_aI", "func_50100_a",
      "extendedReach", "func_35639_a", "func_35643_e", "isInCreativeMode",
      "sendSlotPacket", "setCreative");

  private static final Set<String> RENDER_CLASSES = Set.of(
      "OpenGlHelper", "ActiveRenderInfo", "ModelBox", "ModelChest",
      "ModelLargeChest", "ModelBase", "ModelBiped", "ModelRenderer",
      "TileEntityChestRenderer", "ChestItemRenderHelper", "Tessellator",
      "RenderHelper", "RenderItem", "RenderLiving", "TileEntityRenderer",
      "FontRenderer", "EntityRenderer", "EntityFX");

  private static final Set<String> RENDER_MEMBERS = Set.of(
      "enableLightmap", "disableLightmap", "getLightBrightnessForSkyBlocks",
      "getBrightnessForRender", "func_48420_a", "updateAllLightTypes",
      "markBlockNeedsUpdate2");

  private static final Set<String> NET_CLASSES = Set.of(
      "Packet250CustomPayload", "Packet132TileEntityData", "Packet201PlayerInfo",
      "Packet35EntityHeadRotation", "Packet0KeepAlive", "Packet", "NetHandler",
      "NetClientHandler", "GuiMultiplayer", "ServerNBTStorage", "GuiPlayerInfo",
      "Packet1Login", "Packet70Bed", "Packet24MobSpawn");

  private static final Set<String> ITEM_NBT_ACTION_MEMBERS = Set.of(
      "addInformation", "func_46056_k", "func_46057_a", "func_46058_c",
      "getItemDisplayName", "getItemUseAction", "getMaxItemUseDuration",
      "getRarity", "setItemInUse", "getItemInUse", "getItemInUseCount",
      "getItemInUseDuration", "isUsingItem", "clearItemInUse",
      "onItemUseFinish", "stopUsingItem", "updateItemUse",
      "onPlayerStoppedUsing", "isBlocking", "doesContainerItemLeaveCraftingGrid");

  private static final Set<String> ITEMSTACK_NBT_MEMBERS = Set.of(
      "stackTagCompound", "func_46154_a", "getTagCompound", "hasTagCompound",
      "setTagCompound", "getItemNameandInformation", "getItemUseAction",
      "getMaxItemUseDuration", "getRarity");

  private static final Set<String> BLOCK_ITEM_CLASSES = Set.of(
      "Block", "BlockChest", "BlockDirectional", "BlockFence", "BlockFenceGate",
      "BlockLeaves", "BlockMushroom", "BlockPane", "BlockStoneBrick", "Item",
      "ItemArmor", "ItemBlock", "ItemBow", "ItemRecord", "EnumArmorMaterial",
      "Material", "TileEntityChest", "EntityEggInfo", "TileEntity");

  private static final Set<String> ENTITY_MOB_CLASSES = Set.of(
      "EntityBlaze", "EntityCaveSpider", "EntityMagmaCube", "EntityMooshroom",
      "EntityOcelot", "EntitySilverfish", "EntitySmallFireball",
      "EntityThrowable", "EntityArrow", "EntityCreature", "EntityCreeper",
      "EntityLiving", "EntityMob", "EntityMinecart", "EntityPlayer",
      "EntityPlayerSP", "EntityZombie", "Entity", "EntityList", "EnumStatus");

  private static final Set<String> GUI_INV_CLASSES = Set.of(
      "Container", "GuiContainer", "GuiScreen", "GuiTextField", "GuiIngame",
      "Slot", "IInventory", "InventoryCrafting", "InventoryPlayer",
      "GameSettings", "KeyBinding", "StringTranslate");

  private BackportFeatureBuckets() {
  }

  static String classify(String mc125Member) {
    int hash = mc125Member.indexOf('#');
    int colon = mc125Member.indexOf(':');
    String cls = mc125Member.substring(0, hash);
    String simple = EraDeltaConcepts.simpleName(cls);
    String mem = mc125Member.substring(hash + 1, colon);
    String desc = mc125Member.substring(colon + 1);

    if (isEnchanting(simple, mem, desc)) return "enchanting";
    if (isPotions(simple, mem, desc)) return "potions";
    if (isXp(simple, mem)) return "xp";
    if (isEnd(simple, mem)) return "the-end";
    if (isHunger(simple, mem, desc)) return "hunger";
    if (isIds4096(simple, mem)) return "ids-4096";
    if (HEIGHT_MEMBERS.contains(mem)) return "height-256";
    if (isAnvilChunks(simple, mem)) return "anvil-chunks";
    if (BIOME_WORLDGEN_CLASSES.contains(simple) || simple.startsWith("GenLayer")
        || BIOME_WORLDGEN_MEMBERS.contains(mem)) {
      return "biomes-worldgen";
    }
    if (simple.startsWith("EntityAI") || AI_CLASSES.contains(simple)
        || AI_MEMBERS.contains(mem)) {
      return "entity-ai";
    }
    if (simple.contains("Village") || simple.contains("Villager")
        || "EntityIronGolem".equals(simple) || "villageCollectionObj".equals(mem)) {
      return "villages-npcs";
    }
    if (simple.contains("Creative") || "PlayerCapabilities".equals(simple)
        || "Packet202PlayerAbilities".equals(simple) || CREATIVE_MEMBERS.contains(mem)) {
      return "creative-mode";
    }
    if (simple.contains("DamageSource") || desc.contains("DamageSource")) {
      return "damage-sources";
    }
    if (RENDER_CLASSES.contains(simple)
        || (simple.startsWith("Entity") && simple.endsWith("FX"))
        || RENDER_MEMBERS.contains(mem)) {
      return "rendering-lightmap-models";
    }
    if (NET_CLASSES.contains(simple)
        || ("GameSettings".equals(simple) && "keyBindPlayerList".equals(mem))) {
      return "networking-1.2.5";
    }
    if ("EnumAction".equals(simple) || "EnumRarity".equals(simple)
        || ("ItemStack".equals(simple) && ITEMSTACK_NBT_MEMBERS.contains(mem))
        || (("NBTTagCompound".equals(simple) || "NBTTagList".equals(simple))
            && ("copy".equals(mem) || "equals".equals(mem) || "getTag".equals(mem)))
        || ITEM_NBT_ACTION_MEMBERS.contains(mem)) {
      return "item-nbt-and-actions";
    }
    if (BLOCK_ITEM_CLASSES.contains(simple)
        || ("EntityList".equals(simple) && "entityEggs".equals(mem))) {
      return "blocks-items-1.2.5";
    }
    if (ENTITY_MOB_CLASSES.contains(simple)) return "mobs-entities-1.2.5";
    if (GUI_INV_CLASSES.contains(simple)) return "gui-inventory-1.2.5";
    return "core-world-math-1.2.5";
  }

  private static boolean isEnchanting(String simple, String mem, String desc) {
    return simple.contains("Enchantment") || "IEnchantmentModifier".equals(simple)
        || "ModelBook".equals(simple) || mem.contains("Enchant")
        || desc.contains("Enchant") || ENCHANT_MEMBERS.contains(mem);
  }

  private static boolean isPotions(String simple, String mem, String desc) {
    return simple.contains("Potion") || simple.contains("BrewingStand")
        || "Packet41EntityEffect".equals(simple) || "Packet42RemoveEntityEffect".equals(simple)
        || "EntitySpellParticleFX".equals(simple) || mem.contains("Potion")
        || desc.contains("Potion") || mem.contains("BrewingStand")
        || POTION_MEMBERS.contains(mem);
  }

  private static boolean isXp(String simple, String mem) {
    return simple.contains("XPOrb") || simple.contains("ExpBottle")
        || "Packet26EntityExpOrb".equals(simple) || "Packet43Experience".equals(simple)
        || mem.startsWith("experience") || mem.startsWith("xp")
        || XP_MEMBERS.contains(mem);
  }

  private static boolean isEnd(String simple, String mem) {
    boolean endCls = simple.contains("End") && !"EntityRenderer".equals(simple)
        && !"RenderEngine".equals(simple) && !"TileEntityRenderer".equals(simple);
    return endCls || "GuiWinGame".equals(simple) || "ComponentStrongholdStairs2".equals(simple)
        || mem.contains("End") || mem.contains("Dragon") || END_MEMBERS.contains(mem);
  }

  private static boolean isHunger(String simple, String mem, String desc) {
    return "FoodStats".equals(simple) || "ItemFood".equals(simple)
        || "ItemAppleGold".equals(simple)
        || ("Packet8UpdateHealth".equals(simple)
            && ("food".equals(mem) || "foodSaturation".equals(mem)))
        || mem.contains("Food") || mem.contains("food") || desc.contains("FoodStats")
        || HUNGER_MEMBERS.contains(mem);
  }

  private static boolean isIds4096(String simple, String mem) {
    return ("Block".equals(simple) && "useNeighborBrightness".equals(mem))
        || ("Packet51MapChunk".equals(simple) && "yChMax".equals(mem))
        || ("ExtendedBlockStorage".equals(simple) && "getExtBlockID".equals(mem));
  }

  private static boolean isAnvilChunks(String simple, String mem) {
    return "ExtendedBlockStorage".equals(simple) || "NBTTagIntArray".equals(simple)
        || "ThreadedFileIOBase".equals(simple) || "CompressedStreamTools".equals(simple)
        || "Packet51MapChunk".equals(simple) || "ChunkCoordIntPair".equals(simple)
        || ("NetHandler".equals(simple) && "func_48487_a".equals(mem))
        || ("NBTTagCompound".equals(simple)
            && ("func_48182_l".equals(mem) || "func_48183_a".equals(mem)))
        || ("ISaveHandler".equals(simple) && "getSaveDirectoryName".equals(mem))
        || (("ChunkCache".equals(simple) || "IBlockAccess".equals(simple))
            && "func_48452_a".equals(mem))
        || ("Chunk".equals(simple) && ANVIL_CHUNK_MEMBERS.contains(mem));
  }
}
