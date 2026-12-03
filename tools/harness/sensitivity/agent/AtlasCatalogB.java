import java.util.List;
import java.util.Map;

/** Atlas bytecode mutation sites for saves, worldgen, render, protocol and census (b1.7.3 & 1.2.5). */
final class AtlasCatalogB {
  private static final String MC = AtlasOps.MC;
  private static final String WRITE = "(Ljava/io/DataOutputStream;)V";
  private static final String D_OUT = "(Ljava/io/DataOutput;)V";
  private static final String GEN = "(L" + MC + "World;Ljava/util/Random;III)Z";

  static void register(Map<String, List<AtlasOps.Site>> map) {
    // Domain 8: b1.7.3 saves (3 new + 6 legacy = 9)
    add(map, "save-b173-swap-spawn-xz", s(MC + "WorldInfo", "saveNBTTag",
        "(L" + MC + "NBTTagCompound;L" + MC + "NBTTagCompound;)V", "swap-int", "spawnX", "spawnZ", 0));
    add(map, "save-b173-extra-rng", s(MC + "World", "updateWeather", "()V", "extra-rng", "", "", 0));
    add(map, "save-b173-last-played", s(MC + "NBTTagCompound", "setLong", "(Ljava/lang/String;J)V",
        "nbt-long", "LastPlayed", "", 0));

    // Domain 9: 1.2.5 saves (9)
    add(map, "save125-skip-chunk", s(MC + "ChunkProviderServer", "saveChunkData", "(L" + MC + "Chunk;)V",
        "skip-save", "", "", 0));
    add(map, "save125-rounded-nbt", s(MC + "NBTTagFloat", "write", D_OUT, "round-float", "", "", 0));
    add(map, "save125-stack-count", s(MC + "NBTTagCompound", "setByte", "(Ljava/lang/String;B)V",
        "nbt-byte", "Count", "", 0));
    add(map, "save125-time", s(MC + "NBTTagCompound", "setLong", "(Ljava/lang/String;J)V",
        "nbt-long", "Time", "", 0));
    add(map, "save125-key-order", s(MC + "NBTTagCompound", "write", D_OUT, "nbt-keys", "", "", 0));
    add(map, "save125-anvil-biome", s(MC + "NBTTagCompound", "setByteArray", "(Ljava/lang/String;[B)V",
        "nbt-biomes", "", "", 0));
    add(map, "save125-swap-spawn-xz", s(MC + "WorldInfo", "updateTagCompound",
        "(L" + MC + "NBTTagCompound;L" + MC + "NBTTagCompound;)V", "swap-int", "spawnX", "spawnZ", 0));
    add(map, "save125-extra-rng", s(MC + "World", "tickBlocksAndAmbiance", "()V", "extra-rng", "", "", 0));
    add(map, "save125-last-played", s(MC + "NBTTagCompound", "setLong", "(Ljava/lang/String;J)V",
        "nbt-long", "LastPlayed", "", 0));

    // Domain 10: b1.7.3 worldgen (3 new + 6 legacy = 9)
    add(map, "terrain-b173-deco-order", s(MC + "ChunkProviderGenerate", "populate",
        "(L" + MC + "IChunkProvider;II)V", "deco-swap", "WorldGenMinable", "", 0));
    add(map, "terrain-b173-light-order", s(MC + "World", "func_6156_d", "()Z", "light-list", "", "", 0));
    add(map, "terrain-b173-swap-height", s(MC + "Chunk", "func_353_b", "()V", "swap-height", "", "", 0));

    // Domain 11: 1.2.5 worldgen (9)
    add(map, "terrain125-ore-size", s(MC + "WorldGenMinable", "<init>", "(II)V", "arg-int", "", "1", 2));
    add(map, "terrain125-lake-material", s(MC + "WorldGenLakes", "<init>", "(I)V", "arg-int", "", "4", 1));
    add(map, "terrain125-tree-height", s(MC + "WorldGenTrees", "generate", GEN, "call-int", "nextInt", "(I)I", 0));
    add(map, "terrain125-cave-seed", s(MC + "MapGenBase", "generate",
        "(L" + MC + "IChunkProvider;L" + MC + "World;II[B)V", "call-long", "nextLong", "()J", 1));
    add(map, "terrain125-surface", s(MC + "ChunkProviderGenerate", "replaceBlocksForBiome",
        "(II[B[L" + MC + "BiomeGenBase;)V", "get-int", "topBlock", "", 5));
    add(map, "terrain125-decoration-rng", s(MC + "ChunkProviderGenerate", "populate",
        "(L" + MC + "IChunkProvider;II)V", "extra-rng", "", "", 0));
    add(map, "terrain125-deco-order", s(MC + "BiomeDecorator", "generateOres", "()V", "ore-swap-125", "", "", 0));
    add(map, "terrain125-light-order", s(MC + "World", "updateAllLightTypes", "(III)V",
        "light-reverse-125", "", "", 0));
    add(map, "terrain125-worldgen-mobs", s(MC + "SpawnerAnimals", "performWorldGenSpawning",
        "(L" + MC + "World;L" + MC + "BiomeGenBase;IIIILjava/util/Random;)V", "skip-spawn", "", "", 0));

    // Domain 12: b1.7.3 render (9)
    add(map, "render-fov", s(MC + "EntityRenderer", "getFOVModifier", "(F)F", "ret-flt", "", "", 0));
    add(map, "render-fog-color", s(MC + "EntityRenderer", "updateFogColor", "(F)V",
        "swap-flt-exit", "fogColorRed", "fogColorBlue", 0));
    add(map, "render-light-curve", s(MC + "WorldProvider", "generateLightBrightnessTable", "()V",
        "light-table", "", "", 0));
    add(map, "render-ao-shade", s(MC + "RenderBlocks", "renderStandardBlockWithAmbientOcclusion",
        "(L" + MC + "Block;IIIFFF)Z", "arg-flt", "", "2", 5));
    add(map, "render-sky-angle", s(MC + "World", "getCelestialAngle", "(F)F", "ret-flt", "", "", 3));
    add(map, "render-entity-limb", s(MC + "ModelQuadruped", "setRotationAngles", "(FFFFFF)V",
        "arg-flt", "", "1", 1));
    add(map, "render-hud-color", s(MC + "FontRenderer", "drawStringWithShadow", "(Ljava/lang/String;III)V",
        "arg-int", "", "0", 4));
    add(map, "render-extra-rng", s(MC + "RenderGlobal", "renderStars", "()V", "extra-rng", "", "", 0));
    add(map, "render-options-fancy", s(MC + "GameSettings", "saveOptions", "()V",
        "get-bool", "fancyGraphics", "", 0));

    // Domain 13: b1.7.3 protocol (8)
    add(map, "proto-b173-drop-block-meta", s(MC + "Packet53BlockChange", "writePacketData", WRITE,
        "get-int-nz", "metadata", "", 2));
    add(map, "proto-b173-swap-block-xz", s(MC + "Packet53BlockChange", "writePacketData", WRITE,
        "swap-int", "xPosition", "zPosition", 0));
    add(map, "proto-b173-health-field", s(MC + "Packet8UpdateHealth", "writePacketData", WRITE,
        "get-int", "healthMP", "", 1));
    add(map, "proto-b173-chunk-nibble", s(MC + "Packet51MapChunk", "<init>", "(IIIIIIL" + MC + "World;)V",
        "chunk-nibble", "", "", 0));
    add(map, "proto-b173-slot-count", s(MC + "Packet103SetSlot", "writePacketData", WRITE,
        "get-stack", "myItemStack", "", 0));
    add(map, "proto-b173-tick-delay", s(MC + "World", "scheduleUpdateTick", "(IIIII)V", "arg-int", "", "0", 5));
    add(map, "proto-b173-extra-rng", s(MC + "World", "updateWeather", "()V", "extra-rng", "", "", 0));
    add(map, "proto-b173-light-order", s(MC + "World", "func_6156_d", "()Z", "light-list", "", "", 0));

    // Domain 14: 1.2.5 protocol (9)
    add(map, "proto125-ping-swap", s(MC + "NetLoginHandler", "handleServerPing",
        "(L" + MC + "Packet254ServerPing;)V", "call-int", "playersOnline", "()I", 0));
    add(map, "proto125-login-mode", s(MC + "Packet1Login", "writePacketData", WRITE,
        "get-int", "maxPlayers", "", 1));
    add(map, "proto125-payload-len", s(MC + "Packet250CustomPayload", "readPacketData",
        "(Ljava/io/DataInputStream;)V", "put-int", "length", "", 1));
    add(map, "proto125-mob-meta", s(MC + "Packet24MobSpawn", "writePacketData", WRITE, "get-int", "type", "", 0));
    add(map, "proto125-slot-nbt", s(MC + "Packet", "writeNBTTagCompound",
        "(L" + MC + "NBTTagCompound;Ljava/io/DataOutputStream;)V", "nbt-packet", "", "", 0));
    add(map, "proto125-furnace-bar", s(MC + "Packet105UpdateProgressbar", "writePacketData", WRITE,
        "get-int", "progressBarValue", "", 0));
    add(map, "proto125-spawner-param", s(MC + "Packet132TileEntityData", "writePacketData", WRITE,
        "get-int", "customParam1", "", 0));
    add(map, "proto125-sign-line", s(MC + "Packet130UpdateSign", "writePacketData", WRITE,
        "get-sign", "signLines", "", 0));
    add(map, "proto125-extra-rng", s(MC + "World", "tickBlocksAndAmbiance", "()V", "extra-rng", "", "", 0));

    // Domain 15: b1.7.3 census (9)
    add(map, "census-entity-health", s(MC + "EntityLiving", "<init>", "(L" + MC + "World;)V",
        "put-int", "health", "", 0));
    add(map, "census-swap-dims", s(MC + "Entity", "setSize", "(FF)V", "swap-flt-exit", "width", "height", 0));
    add(map, "census-drop-rng", s(MC + "EntityLiving", "dropFewItems", "()V", "extra-rng", "", "", 0));
    add(map, "census-combat-dmg", s(MC + "EntityLiving", "attackEntityFrom", "(L" + MC + "Entity;I)Z",
        "arg-int-nz", "", "0", 2));
    add(map, "census-knockback", s(MC + "EntityLiving", "knockBack", "(L" + MC + "Entity;IDD)V",
        "arg-dbl", "", "0", 3));
    add(map, "census-tool-speed", s(MC + "ItemTool", "getStrVsBlock", "(L" + MC + "ItemStack;L" + MC + "Block;)F",
        "ret-flt", "", "", 1));
    add(map, "census-craft-count", s(MC + "CraftingManager", "findMatchingRecipe",
        "(L" + MC + "InventoryCrafting;)L" + MC + "ItemStack;", "ret-stack", "", "", 0));
    add(map, "census-burn-tick", s(MC + "TileEntityFurnace", "getItemBurnTime", "(L" + MC + "ItemStack;)I",
        "ret-int", "", "", 0));
    add(map, "census-sound-pitch", s(MC + "World", "playSoundAtEntity",
        "(L" + MC + "Entity;Ljava/lang/String;FF)V", "arg-flt", "", "2", 4));
  }

  private static void add(Map<String, List<AtlasOps.Site>> map, String key, AtlasOps.Site site) {
    AtlasCatalogA.add(map, key, site);
  }

  private static AtlasOps.Site s(String o, String m, String d, String k, String mem, String aux, int p) {
    return AtlasCatalogA.s(o, m, d, k, mem, aux, p);
  }

  private AtlasCatalogB() {}
}
