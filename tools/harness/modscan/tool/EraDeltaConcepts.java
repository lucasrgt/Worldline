import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Deterministic 16-category concept taxonomy for Minecraft 1.2.5 vs Beta 1.7.3 era-delta
 * classification across vanilla, Forge, FML, and ModLoader surfaces.
 */
final class EraDeltaConcepts {
  static final List<String> ALL_CONCEPTS = List.of(
      "world-height-256",
      "anvil-vs-mcregion",
      "extended-block-ids",
      "item-nbt",
      "enchantments",
      "hunger",
      "experience",
      "potions",
      "villagers",
      "forge-ore-dict",
      "forge-liquids",
      "inventory-gui",
      "networking-250",
      "rendering-hooks",
      "entity-data-watchers",
      "core-world-block-item-entity");

  private static final Set<String> HEIGHT_MEMBERS = Set.of(
      "getHeight", "getActualHeight", "getTopFilledSegment", "getHeightValue",
      "getTopSolidOrLiquidBlock", "getPrecipitationHeight", "canBlockSeeTheSky",
      "heightMap", "precipitationHeightMap", "worldYMax", "worldYBits");

  private static final Set<String> BLOCK_4096_FIELDS = Set.of(
      "blocksList", "opaqueCubeLookup", "lightOpacity", "canBlockGrass",
      "lightValue", "requiresSelfNotify", "useNeighborBrightness");

  private static final Set<String> ITEM_NBT_MEMBERS = Set.of(
      "stackTagCompound", "getTagCompound", "setTagCompound", "hasTagCompound",
      "loadItemStackFromNBT", "readItemStack", "writeItemStack", "func_46154_a",
      "func_46124_a");

  private static final Set<String> POTION_ITEMS = Set.of(
      "potion", "glassBottle", "blazePowder", "blazeRod", "fermentedSpiderEye",
      "magmaCream", "ghastTear", "speckledMelon", "netherStalkSeeds", "cauldron");

  private EraDeltaConcepts() {
  }

  static String classify(
      String namedClass, String member, String desc, String semanticDetail) {
    String simple = simpleName(namedClass);
    String d = desc == null ? "" : desc;
    String m = member == null ? "" : member;
    String sem = semanticDetail == null ? "" : semanticDetail;

    if (isOreDict(namedClass, m)) return "forge-ore-dict";
    if (isForgeLiquids(namedClass, m)) return "forge-liquids";
    if (isEnchantment(simple, m, d)) return "enchantments";
    if (isPotion(simple, m, d)) return "potions";
    if (isHunger(simple, m, d)) return "hunger";
    if (isExperience(simple, m, d)) return "experience";
    if (isVillager(simple, m, d)) return "villagers";
    if (isDataWatcher(simple, m, d)) return "entity-data-watchers";
    if (isNetworking(simple, namedClass, m, d)) return "networking-250";
    if (isWorldHeight(simple, m, sem)) return "world-height-256";
    if (isExtendedBlockIds(simple, m, sem)) return "extended-block-ids";
    if (isItemNbt(simple, m, d, sem)) return "item-nbt";
    if (isAnvil(simple, namedClass, m, sem)) return "anvil-vs-mcregion";
    if (isRendering(simple, namedClass, m)) return "rendering-hooks";
    if (isInventoryGui(simple, namedClass, m)) return "inventory-gui";
    return "core-world-block-item-entity";
  }

  private static boolean isOreDict(String cls, String m) {
    return cls.startsWith("forge/oredict/")
        || cls.startsWith("net/minecraftforge/oredict/")
        || cls.equals("forge/IOreHandler")
        || (cls.equals("forge/MinecraftForge")
            && (m.contains("Ore") || m.equals("registerOreHandler")));
  }

  private static boolean isForgeLiquids(String cls, String m) {
    return cls.startsWith("forge/liquids/")
        || cls.startsWith("net/minecraftforge/liquids/")
        || cls.equals("forge/IBucketHandler")
        || (cls.equals("forge/MinecraftForge")
            && (m.contains("Liquid") || m.contains("Bucket")));
  }

  private static boolean isEnchantment(String simple, String m, String d) {
    if (simple.contains("Enchantment") || simple.equals("BlockEnchantmentTable")) return true;
    if (d.contains("Enchantment") || m.contains("Enchant") || m.equals("hasEffect")) return true;
    return simple.equals("Packet108EnchantItem")
        || (simple.equals("Block") && (m.equals("quantityDroppedWithBonus")
            || m.equals("dropBlockAsItem") || m.equals("dropBlockAsItemWithChance")
            || m.equals("idDropped")));
  }

  private static boolean isPotion(String simple, String m, String d) {
    if (simple.contains("Potion") || simple.contains("BrewingStand")
        || simple.equals("BlockCauldron") || simple.equals("BlockNetherStalk")
        || simple.equals("ItemGlassBottle")) {
      return true;
    }
    if (simple.equals("Packet41EntityEffect") || simple.equals("Packet42RemoveEntityEffect")) {
      return true;
    }
    if (m.contains("Potion") || d.contains("Potion")) return true;
    return (simple.equals("Item") || simple.equals("Block")) && POTION_ITEMS.contains(m);
  }

  private static boolean isHunger(String simple, String m, String d) {
    return simple.equals("FoodStats") || simple.equals("ItemFood")
        || simple.equals("ItemAppleGold") || simple.equals("Packet8UpdateHealth")
        || m.contains("Food") || m.contains("food") || m.equals("addExhaustion")
        || m.equals("canEat") || m.equals("shouldHeal") || d.contains("FoodStats");
  }

  private static boolean isExperience(String simple, String m, String d) {
    return simple.contains("XPOrb") || simple.contains("ExpBottle")
        || simple.equals("Packet26EntityExpOrb") || simple.equals("Packet43Experience")
        || m.startsWith("experience") || m.equals("addExperience")
        || m.equals("removeExperience") || m.equals("xpBarCap")
        || m.equals("experienceValue") || d.contains("EntityXPOrb");
  }

  private static boolean isVillager(String simple, String m, String d) {
    return simple.contains("Villag") || simple.equals("INpc")
        || simple.contains("IronGolem") || simple.contains("FollowGolem")
        || d.contains("Villager");
  }

  private static boolean isDataWatcher(String simple, String m, String d) {
    return simple.equals("DataWatcher") || simple.equals("WatchableObject")
        || simple.equals("Packet40EntityMetadata") || simple.equals("Packet24MobSpawn")
        || m.equals("dataWatcher") || m.equals("getDataWatcher")
        || d.contains("DataWatcher");
  }

  private static boolean isNetworking(String simple, String cls, String m, String d) {
    if (simple.equals("Packet250CustomPayload") || cls.equals("forge/NetworkMod")
        || cls.equals("forge/IPacketHandler") || cls.equals("forge/IConnectionHandler")
        || cls.equals("forge/MessageManager") || cls.equals("forge/ISpawnHandler")) {
      return true;
    }
    if (simple.startsWith("Packet") || simple.startsWith("Net")
        || simple.equals("NetworkManager")) {
      return !simple.equals("Packet51MapChunk") && !simple.equals("Packet52MultiBlockChange")
          && !simple.equals("Packet61DoorChange")
          && !simple.startsWith("Packet10");
    }
    return m.equals("registerPacketChannel") || m.equals("onPacket250Received")
        || m.equals("receiveCustomPacket") || m.equals("getDescriptionPacket")
        || m.equals("onDataPacket") || d.contains("Packet250CustomPayload");
  }

  private static boolean isWorldHeight(String simple, String m, String sem) {
    return sem.contains("height-256-vs-128") || simple.equals("Packet61DoorChange")
        || HEIGHT_MEMBERS.contains(m);
  }

  private static boolean isExtendedBlockIds(String simple, String m, String sem) {
    return sem.contains("block-ids-4096-vs-256")
        || (simple.equals("Block") && BLOCK_4096_FIELDS.contains(m))
        || simple.equals("Packet52MultiBlockChange")
        || (simple.equals("ExtendedBlockStorage") && m.contains("MSB"))
        || (simple.equals("Configuration") && m.equals("getOrCreateBlockIdProperty"));
  }

  private static boolean isItemNbt(String simple, String m, String d, String sem) {
    return sem.contains("item-nbt-semantics") || ITEM_NBT_MEMBERS.contains(m)
        || (simple.equals("ItemStack") && (m.contains("Tag") || d.contains("NBTTag")))
        || (simple.equals("Entity") && m.equals("getEntityData"));
  }

  private static boolean isAnvil(String simple, String cls, String m, String sem) {
    if (sem.contains("anvil-vs-mcregion")) return true;
    if (simple.startsWith("Anvil") || simple.equals("ExtendedBlockStorage")
        || simple.equals("RegionFile") || simple.equals("RegionFileCache")
        || simple.equals("ThreadedFileIOBase") || simple.equals("IThreadedFileIO")
        || simple.equals("NBTTagIntArray") || simple.equals("NibbleArrayReader")
        || simple.equals("Packet51MapChunk") || simple.startsWith("GenLayer")
        || simple.startsWith("BiomeCache") || simple.equals("WorldType")
        || simple.equals("WorldSettings") || simple.equals("WorldChunkManager")
        || simple.equals("WorldChunkManagerHell")) {
      return true;
    }
    if (simple.equals("Chunk") || simple.startsWith("ChunkProvider")
        || simple.equals("IChunkLoader") || simple.equals("IChunkProvider")
        || simple.startsWith("SaveFormat") || simple.startsWith("SaveHandler")
        || simple.equals("ISaveFormat") || simple.equals("ISaveHandler")) {
      return true;
    }
    if (simple.startsWith("BiomeGen") && (m.equals("biomeID") || m.equals("<class>"))) return true;
    return cls.equals("forge/IChunkLoadHandler") || cls.equals("forge/ISaveEventHandler")
        || cls.equals("forge/DimensionManager") || m.equals("getSaveFolder");
  }

  private static boolean isRendering(String simple, String cls, String m) {
    if (simple.equals("Tessellator") || simple.equals("OpenGlHelper")
        || simple.equals("ActiveRenderInfo") || simple.equals("FontRenderer")
        || simple.equals("ScaledResolution") || simple.equals("Frustrum")
        || simple.equals("ChestItemRenderHelper") || simple.startsWith("Render")
        || simple.startsWith("Model") || simple.startsWith("Texture")
        || simple.startsWith("TileEntitySpecialRenderer")
        || simple.startsWith("TileEntityChestRenderer")
        || simple.startsWith("TileEntitySignRenderer")
        || simple.startsWith("TileEntityMobSpawnerRenderer")
        || simple.startsWith("ClippingHelper")) {
      return true;
    }
    if (cls.equals("forge/ITextureProvider") || cls.equals("forge/IArmorTextureProvider")
        || cls.startsWith("forge/IItemRenderer") || cls.equals("forge/IMultipassRender")
        || cls.equals("forge/MinecraftForgeClient") || cls.equals("forge/ForgeHooksClient")
        || cls.equals("cpw/mods/fml/client/FMLTextureFX")) {
      return true;
    }
    String lower = m.toLowerCase(Locale.ROOT);
    return m.equals("getTextureFile") || m.equals("getArmorTextureFile")
        || m.equals("getRenderPasses") || m.equals("getMixedBrightnessForBlock")
        || m.equals("getColorFromDamage") || m.equals("getIconIndex")
        || m.equals("getUniqueBlockModelID") || m.equals("addRenderer")
        || m.equals("registerAnimation") || lower.startsWith("render");
  }

  private static boolean isInventoryGui(String simple, String cls, String m) {
    if (simple.startsWith("Container") || simple.startsWith("Gui")
        || simple.startsWith("Slot") || simple.equals("IInventory")
        || simple.startsWith("Inventory") || simple.equals("ICrafting")
        || simple.equals("PlayerCapabilities") || simple.equals("PlayerControllerCreative")
        || simple.equals("EnumRarity") || simple.startsWith("Packet10")) {
      return true;
    }
    if (cls.equals("forge/ISidedInventory") || cls.equals("forge/IGuiHandler")
        || cls.equals("forge/ICraftingHandler")) {
      return true;
    }
    return m.equals("openGui") || m.equals("openGUI") || m.equals("addCreativeItems")
        || m.equals("getItemNameandInformation") || m.equals("getRarity")
        || m.equals("capabilities") || m.startsWith("displayGUI");
  }

  static String simpleName(String internal) {
    int slash = internal.lastIndexOf('/');
    return slash >= 0 ? internal.substring(slash + 1) : internal;
  }
}
