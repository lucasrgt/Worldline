import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Static domain class sets mirroring coverage runners without invoking ASM or local JARs. */
final class DocValueClassSets {
    private DocValueClassSets() { }

    static final Set<String> B173_SAVES = Set.of(
            "ChunkFile", "ChunkFilePattern", "ChunkFolderPattern", "ChunkLoader",
            "CompressedStreamTools", "McRegionChunkLoader", "MinecraftException", "PlayerNBTManager",
            "RegionFile", "RegionFileCache", "RegionFileChunkBuffer", "SaveConverterMcRegion",
            "SaveFormatOld", "SaveOldDir", "WorldInfo", "MapCoord", "MapData", "MapDataBase",
            "MapInfo", "MapStorage", "NBTBase", "NBTTagByte", "NBTTagByteArray", "NBTTagCompound",
            "NBTTagDouble", "NBTTagEnd", "NBTTagFloat", "NBTTagInt", "NBTTagList", "NBTTagLong",
            "NBTTagShort", "NBTTagString");

    static final Set<String> MC125_SAVES = Set.of(
            "AnvilChunkLoader", "AnvilChunkLoaderPending", "AnvilConverterData",
            "AnvilSaveConverter", "AnvilSaveConverterFileFilter", "AnvilSaveHandler",
            "ChunkLoader", "CompressedStreamTools", "NibbleArrayReader", "RegionFile",
            "RegionFileCache", "RegionFileChunkBuffer", "SaveFormatOld", "SaveHandler",
            "ThreadedFileIOBase", "WorldInfo", "MapCoord", "MapData", "MapInfo", "MapStorage",
            "WorldSavedData", "NBTBase", "NBTTagByte", "NBTTagByteArray", "NBTTagCompound",
            "NBTTagDouble", "NBTTagEnd", "NBTTagFloat", "NBTTagInt", "NBTTagIntArray",
            "NBTTagList", "NBTTagLong", "NBTTagShort", "NBTTagString");

    static final Set<String> B173_WORLDGEN = Set.of(
            "ChunkProviderGenerate", "ChunkProviderHell", "ChunkProviderSky", "WorldGenerator",
            "WorldGenBigTree", "WorldGenCactus", "WorldGenClay", "WorldGenDeadBush",
            "WorldGenDungeons", "WorldGenFire", "WorldGenFlowers", "WorldGenForest",
            "WorldGenGlowStone1", "WorldGenGlowStone2", "WorldGenHellLava", "WorldGenLakes",
            "WorldGenLiquids", "WorldGenMinable", "WorldGenPumpkin", "WorldGenReed",
            "WorldGenTaiga1", "WorldGenTaiga2", "WorldGenTallGrass", "WorldGenTrees", "MapGenBase",
            "MapGenCaves", "MapGenCavesHell", "NoiseGenerator", "NoiseGenerator2",
            "NoiseGeneratorOctaves", "NoiseGeneratorOctaves2", "NoiseGeneratorPerlin",
            "WorldChunkManager", "WorldChunkManagerHell", "BiomeGenBase", "BiomeGenDesert",
            "BiomeGenForest", "BiomeGenHell", "BiomeGenRainforest", "BiomeGenSky",
            "BiomeGenSwamp", "BiomeGenTaiga");

    static final Set<String> MC125_WORLDGEN = Set.of(
            "ChunkProviderGenerate", "ChunkProviderFlat", "ChunkProviderHell", "ChunkProviderEnd",
            "WorldType", "IntCache", "WorldChunkManager", "WorldChunkManagerHell", "BiomeCache",
            "BiomeCacheBlock", "BiomeDecorator", "BiomeEndDecorator", "BiomeGenBase",
            "BiomeGenBeach", "BiomeGenDesert", "BiomeGenEnd", "BiomeGenForest", "BiomeGenHell",
            "BiomeGenHills", "BiomeGenJungle", "BiomeGenMushroomIsland", "BiomeGenOcean",
            "BiomeGenPlains", "BiomeGenRiver", "BiomeGenSnow", "BiomeGenSwamp", "BiomeGenTaiga",
            "GenLayer", "GenLayerAddIsland", "GenLayerAddMushroomIsland", "GenLayerAddSnow",
            "GenLayerBiome", "GenLayerFuzzyZoom", "GenLayerHills", "GenLayerIsland",
            "GenLayerRiver", "GenLayerRiverInit", "GenLayerRiverMix", "GenLayerShore",
            "GenLayerSmooth", "GenLayerSwampRivers", "GenLayerVoronoiZoom", "GenLayerZoom",
            "NoiseGenerator", "NoiseGeneratorOctaves", "NoiseGeneratorPerlin", "MapGenBase",
            "MapGenCaves", "MapGenCavesHell", "MapGenRavine", "MapGenStructure",
            "MapGenMineshaft", "MapGenNetherBridge", "MapGenStronghold", "MapGenVillage",
            "StructureBoundingBox", "StructureComponent", "StructurePieceBlockSelector",
            "StructurePieceTreasure", "StructureStart", "StructureMineshaftPieces",
            "StructureMineshaftStart", "ComponentMineshaftCorridor", "ComponentMineshaftCross",
            "ComponentMineshaftRoom", "ComponentMineshaftStairs", "StructureNetherBridgePieces",
            "StructureNetherBridgePieceWeight", "StructureNetherBridgeStart",
            "ComponentNetherBridgeCorridor", "ComponentNetherBridgeCorridor2",
            "ComponentNetherBridgeCorridor3", "ComponentNetherBridgeCorridor4",
            "ComponentNetherBridgeCorridor5", "ComponentNetherBridgeCrossing",
            "ComponentNetherBridgeCrossing2", "ComponentNetherBridgeCrossing3",
            "ComponentNetherBridgeEnd", "ComponentNetherBridgeEntrance",
            "ComponentNetherBridgeNetherStalkRoom", "ComponentNetherBridgePiece",
            "ComponentNetherBridgeStairs", "ComponentNetherBridgeStartPiece",
            "ComponentNetherBridgeStraight", "ComponentNetherBridgeThrone",
            "StructureStrongholdPieces", "StructureStrongholdPieceWeight",
            "StructureStrongholdPieceWeight2", "StructureStrongholdPieceWeight3",
            "StructureStrongholdStart", "StructureStrongholdStones", "ComponentStronghold",
            "ComponentStrongholdChestCorridor", "ComponentStrongholdCorridor",
            "ComponentStrongholdCrossing", "ComponentStrongholdLeftTurn",
            "ComponentStrongholdLibrary", "ComponentStrongholdPortalRoom",
            "ComponentStrongholdPrison", "ComponentStrongholdRightTurn",
            "ComponentStrongholdRoomCrossing", "ComponentStrongholdStairs",
            "ComponentStrongholdStairs2", "ComponentStrongholdStairsStraight",
            "ComponentStrongholdStraight", "StructureVillagePieces",
            "StructureVillagePieceWeight", "StructureVillageStart", "ComponentVillage",
            "ComponentVillageChurch", "ComponentVillageField", "ComponentVillageField2",
            "ComponentVillageHall", "ComponentVillageHouse1", "ComponentVillageHouse2",
            "ComponentVillageHouse3", "ComponentVillageHouse4_Garden", "ComponentVillagePathGen",
            "ComponentVillageRoadPiece", "ComponentVillageStartPiece", "ComponentVillageTorch",
            "ComponentVillageWell", "ComponentVillageWoodHut", "WorldGenerator",
            "WorldGenBigMushroom", "WorldGenBigTree", "WorldGenCactus", "WorldGenClay",
            "WorldGenDeadBush", "WorldGenDesertWells", "WorldGenDungeons", "WorldGenFire",
            "WorldGenFlowers", "WorldGenForest", "WorldGenGlowStone1", "WorldGenGlowStone2",
            "WorldGenHellLava", "WorldGenHugeTrees", "WorldGenLakes", "WorldGenLiquids",
            "WorldGenMinable", "WorldGenPumpkin", "WorldGenReed", "WorldGenSand",
            "WorldGenShrub", "WorldGenSpikes", "WorldGenSwamp", "WorldGenTaiga1",
            "WorldGenTaiga2", "WorldGenTallGrass", "WorldGenTrees", "WorldGenVines",
            "WorldGenWaterlily");

    static final Map<String, Set<String>> B173_RENDER = Map.of(
            "core-render", Set.of("ClippingHelper", "ClippingHelperImpl", "ColorizerFoliage",
                    "ColorizerGrass", "ColorizerWater", "EffectRenderer", "EntityRenderer",
                    "EntitySorter", "FontRenderer", "Frustrum", "GLAllocation", "ItemRenderer",
                    "LoadingScreenRenderer", "MapItemRenderer", "OpenGlCapsChecker", "RenderBlocks",
                    "RenderEngine", "RenderGlobal", "RenderHelper", "RenderList", "RenderManager",
                    "RenderSorter", "ScaledResolution", "Tessellator", "WorldRenderer"),
            "entity-render", Set.of("Render", "RenderArrow", "RenderBiped", "RenderBoat",
                    "RenderChicken", "RenderCow", "RenderCreeper", "RenderEntity",
                    "RenderFallingSand", "RenderFireball", "RenderFish", "RenderGhast",
                    "RenderGiantZombie", "RenderItem", "RenderLightningBolt", "RenderLiving",
                    "RenderMinecart", "RenderPainting", "RenderPig", "RenderPlayer",
                    "RenderSheep", "RenderSlime", "RenderSnowball", "RenderSpider",
                    "RenderSquid", "RenderTNTPrimed", "RenderWolf"),
            "tile-render", Set.of("TileEntityMobSpawnerRenderer", "TileEntityRenderer",
                    "TileEntityRendererPiston", "TileEntitySignRenderer",
                    "TileEntitySpecialRenderer"),
            "models", Set.of("ModelBase", "ModelBed", "ModelBiped", "ModelBoat", "ModelChicken",
                    "ModelCow", "ModelCreeper", "ModelGhast", "ModelMinecart", "ModelPig",
                    "ModelQuadruped", "ModelRenderer", "ModelSheep1", "ModelSheep2",
                    "ModelSkeleton", "ModelSlime", "ModelSpider", "ModelSquid", "ModelWolf",
                    "ModelZombie", "PositionTextureVertex", "SignModel", "TexturedQuad"),
            "textures", Set.of("TextureCompassFX", "TextureFX", "TextureFlamesFX",
                    "TextureLavaFX", "TextureLavaFlowFX", "TexturePackBase", "TexturePackCustom",
                    "TexturePackDefault", "TexturePackList", "TexturePortalFX", "TextureWatchFX",
                    "TextureWaterFX", "TextureWaterFlowFX"),
            "gui-screens", Set.of("GuiAchievements", "GuiChat", "GuiChest", "GuiConflictWarning",
                    "GuiConnectFailed", "GuiConnecting", "GuiContainer", "GuiControls",
                    "GuiCrafting", "GuiCreateWorld", "GuiDispenser", "GuiDownloadTerrain",
                    "GuiEditSign", "GuiErrorScreen", "GuiFurnace", "GuiGameOver",
                    "GuiIngameMenu", "GuiInventory", "GuiMainMenu", "GuiMultiplayer", "GuiOptions",
                    "GuiRenameWorld", "GuiScreen", "GuiSelectWorld", "GuiSleepMP", "GuiStats",
                    "GuiTexturePacks", "GuiUnused", "GuiVideoSettings", "GuiYesNo"),
            "hud-widgets", Set.of("ChatLine", "Gui", "GuiAchievement", "GuiButton", "GuiIngame",
                    "GuiParticle", "GuiSlider", "GuiSlot", "GuiSlotStats", "GuiSlotStatsBlock",
                    "GuiSlotStatsGeneral", "GuiSlotStatsItem", "GuiSmallButton", "GuiTextField",
                    "GuiTexturePackSlot", "GuiWorldSlot"),
            "settings", Set.of("EnumOptions", "EnumOptionsMappingHelper", "GameSettings",
                    "KeyBinding"));

    private static final String[][] CLIENT_RULES = {
            {"render", "Render"}, {"render", "Model"}, {"render", "Tessellator"},
            {"render", "WorldRenderer"}, {"render", "ItemRenderer"}, {"render", "MapItemRenderer"},
            {"render", "FontRenderer"}, {"render", "Frustrum"}, {"render", "ClippingHelper"},
            {"render", "TileEntitySpecialRenderer"}, {"render", "TileEntityRenderer"},
            {"render", "TileEntityChestRenderer"}, {"render", "TileEntitySignRenderer"},
            {"render", "TileEntityMobSpawnerRenderer"}, {"render", "TileEntityPistonRenderer"},
            {"render", "TileEntityEnchantmentTableRenderer"}, {"render", "ActiveRenderInfo"},
            {"render", "ChestItemRenderHelper"}, {"render", "Colorizer"}, {"render", "Texture"},
            {"render", "ImageBuffer"}, {"render", "ThreadDownloadImage"},
            {"render", "EffectRenderer"}, {"render", "ScreenShotHelper"},
            {"render", "ScaledResolution"}, {"render", "PlayerControllerTest"},
            {"gl", "GLAllocation"}, {"gl", "OpenGlCapsChecker"}, {"gl", "OpenGlHelper"},
            {"gl", "GameWindowListener"}, {"gl", "CanvasMinecraftApplet"},
            {"gl", "CanvasIsomPreview"}, {"gl", "IsoImageBuffer"}, {"gl", "CanvasCrashReport"},
            {"gl", "PanelCrashReport"}, {"gl", "MinecraftApplet"},
            {"gl", "MinecraftAppletImpl"}, {"gl", "MinecraftImpl"}, {"gl", "ThreadSleepForever"},
            {"gl", "ThreadDownloadResources"}, {"gl", "ThreadCheckHasPaid"},
            {"gl", "ThreadRunIsoClient"}, {"gl", "MouseHelper"}, {"gl", "GuiParticle"},
            {"gl", "Particle"}, {"gl", "PlayerUsageSnooper"}, {"gl", "PostHttp"},
            {"sound", "Sound"}, {"sound", "CodecMus"}, {"sound", "MusInputStream"},
            {"network", "Packet"}, {"network", "NetHandler"}, {"network", "NetClientHandler"},
            {"network", "NetworkManager"}, {"network", "NetworkReader"},
            {"network", "NetworkWriter"}, {"network", "NetworkMasterThread"},
            {"network", "ThreadConnect"}, {"network", "ThreadCloseConnection"},
            {"network", "ThreadMonitorConnection"}, {"network", "WorldClient"},
            {"network", "EntityClientPlayerMP"}, {"network", "EntityOtherPlayerMP"},
            {"network", "PlayerControllerMP"}, {"network", "GuiConnecting"},
            {"network", "GuiDownloadTerrain"}, {"network", "GuiMultiplayer"},
            {"network", "GuiConnectFailed"}, {"network", "GuiSleepMP"},
            {"network", "NetClientHandlerEntity"}, {"network", "StatsSyncher"},
            {"network", "ThreadStatSyncher"}};

    static String clientCategory(String named) {
        int hash = named.indexOf('#');
        String cls = hash >= 0 ? named.substring(0, hash) : named;
        if (cls.startsWith("com/jcraft/") || cls.startsWith("paulscode/")) {
            return "sound";
        }
        String simple = cls.substring(cls.lastIndexOf('/') + 1);
        if (simple.startsWith("J_") || cls.startsWith("argo/")) {
            return "library";
        }
        if (simple.startsWith("Entity") && simple.endsWith("FX")) {
            return "render";
        }
        for (String[] rule : CLIENT_RULES) {
            if (simple.startsWith(rule[1])) {
                return rule[0];
            }
        }
        return "logic";
    }

    static String simpleClass(String mappedTarget) {
        int hash = mappedTarget.indexOf('#');
        String cls = hash >= 0 ? mappedTarget.substring(0, hash) : mappedTarget;
        int slash = cls.lastIndexOf('/');
        return slash >= 0 ? cls.substring(slash + 1) : cls;
    }

    static String renderCategory(String mappedTarget) {
        String simple = simpleClass(mappedTarget);
        for (Map.Entry<String, Set<String>> e : B173_RENDER.entrySet()) {
            if (e.getValue().contains(simple)) {
                return e.getKey();
            }
        }
        return null;
    }

    static Map<String, Integer> renderCategoryCounts() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        B173_RENDER.forEach((k, v) -> counts.put(k, Integer.valueOf(v.size())));
        return counts;
    }
}
