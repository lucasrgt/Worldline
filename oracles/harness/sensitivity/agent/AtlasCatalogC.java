import java.util.List;
import java.util.Map;

/**
 * Optimizer-model Atlas sites ("lz" family): what a translator such as Lazuli could change without
 * touching game logic. Each family resolves to the mapped class, method and rewrite for one game and
 * side; a mutant name is DOMAIN-lz-FAMILY and installs that family's sites.
 */
final class AtlasCatalogC {
  private static final String MC = AtlasOps.MC;
  private static final String D_OUT = "(Ljava/io/DataOutput;)V";
  private static final String CORE = " tick-tie entity-order fma widen overflow clinit gc-ref";
  private static final String[][] DOMAINS = {
      // prefix, game, side, families
      {"srv-b173", "b1.7.3", "server", "hash-iter tracker-iter resize" + CORE
          + " fma-push fma-ray string-hash exc-text"},
      {"srv125", "1.2.5", "server", "hash-iter tracker-iter resize identity-hash" + CORE
          + " fma-push fma-ray string-hash exc-text"},
      {"light", "b1.7.3", "server", "hash-iter" + CORE + " string-hash"},
      {"cli-b173", "b1.7.3", "client", "hash-iter resize identity-hash" + CORE
          + " fma-push fma-ray string-hash exc-text"},
      {"cli125", "1.2.5", "client", "hash-iter resize identity-hash" + CORE
          + " fma-push fma-ray string-hash exc-text"},
      {"seams-b173", "b1.7.3", "client", "hash-iter identity-hash entity-order fma widen overflow clinit crash-text"},
      {"seams125", "1.2.5", "client", "hash-iter identity-hash entity-order fma widen overflow clinit crash-text"},
      {"wire-b173", "b1.7.3", "server", "tracker-iter resize" + CORE + " exc-text"},
      {"wire125", "1.2.5", "server", "tracker-iter resize identity-hash" + CORE + " exc-text"},
      {"save-b173", "b1.7.3", "server", "hash-iter resize" + CORE + " string-hash"},
      {"save125", "1.2.5", "server", "hash-iter resize identity-hash" + CORE + " string-hash"},
      {"terrain-b173", "b1.7.3", "terrain", "fma widen overflow clinit"},
      {"terrain125", "1.2.5", "terrain", "hash-iter fma widen overflow clinit"},
      {"render", "b1.7.3", "render", "hash-iter identity-hash entity-order fma widen overflow clinit"},
      {"proto-b173", "b1.7.3", "server", "tracker-iter resize tick-tie entity-order fma overflow clinit gc-ref"
          + " exc-text"},
      {"proto125", "1.2.5", "server", "tracker-iter resize identity-hash tick-tie entity-order fma overflow clinit"
          + " gc-ref string-hash exc-text"},
      {"census", "b1.7.3", "census", "fma widen clinit string-hash"},
  };


  /** Classic client defects reused on the client seam cases under seam names (name, existing mutant). */
  private static final String[][] ALIASES = {
      {"seams-b173-late-sound", "late-sound"}, {"seams-b173-pitch", "client-pitch"},
      {"seams-b173-extra-rng", "cli-b173-extra-rng"}, {"seams-b173-swap-motion", "cli-b173-swap-motion"},
      {"seams125-late-sound", "cli125-late-sound"}, {"seams125-pitch", "cli125-pitch"},
      {"seams125-extra-rng", "cli125-extra-rng"}, {"seams125-swap-motion", "cli125-swap-motion"},
  };

  static String alias(String name) {
    for (String[] pair : ALIASES) if (pair[0].equals(name)) return pair[1];
    return name;
  }

  static void register(Map<String, List<AtlasOps.Site>> map) {
    for (String[] d : DOMAINS)
      for (String family : d[3].split(" "))
        sites(map, d[0] + "-lz-" + family, d[1].equals("1.2.5"), d[2], family);
  }

  private static void sites(Map<String, List<AtlasOps.Site>> map, String key, boolean v125, String side, String f) {
    boolean client = side.equals("client") || side.equals("render");
    String world = MC + "World", tick = v125 ? "tickBlocksAndAmbiance" : client ? "updateBlocksAndPlayCaveSounds"
        : "doRandomUpdateTicks";
    if (f.equals("hash-iter")) {
      if (side.equals("terrain")) add(map, key, MC + "MapGenStructure", "generateStructuresInChunk",
          "(L" + MC + "World;Ljava/util/Random;II)Z", "lz-iter", "", "0", -1);
      else add(map, key, world, tick, "()V", "lz-iter", "", "0", -1);
    } else if (f.equals("tracker-iter")) {
      add(map, key, MC + "EntityTracker", "updateTrackedEntities", "()V", "lz-iter", "", "0", -1);
    } else if (f.equals("resize")) {
      add(map, key, MC + "SpawnerAnimals", "performSpawning", "(L" + MC + "World;ZZ)I", "lz-iter", "", "1", -1);
    } else if (f.equals("identity-hash")) {
      if (side.equals("render")) add(map, key, MC + "RenderManager", "<init>", "()V", "lz-iter", "", "0", -1);
      else if (client) add(map, key, MC + "StatFileWriter", "func_27185_a",
          "(Ljava/lang/String;Ljava/lang/String;Ljava/util/Map;)Ljava/lang/String;", "lz-iter", "", "0", -1);
      if (v125 && !side.equals("render")) add(map, key, world, "getPendingBlockUpdates",
          "(L" + MC + "Chunk;Z)Ljava/util/List;", "lz-iter", "", "2", -1);
    } else if (f.equals("tick-tie")) {
      add(map, key, MC + "NextTickListEntry", "comparer", "(L" + MC + "NextTickListEntry;)I", "lz-tie", "", "", -1);
    } else if (f.equals("entity-order")) {
      add(map, key, world, "updateEntities", "()V", "lz-swap-list", "loadedEntityList", "", 0);
    } else if (f.equals("fma")) {
      if (side.equals("terrain")) add(map, key, MC + "NoiseGeneratorPerlin", "lerp", "(DDD)D", "lz-fma", "", "", -1);
      else if (side.equals("census")) add(map, key, MC + "EntityLiving", "knockBack",
          "(L" + MC + "Entity;IDD)V", "lz-fma", "", "", -1);
      else if (side.equals("render"))
        add(map, key, MC + "RenderGlobal", "renderStars", "()V", "lz-fma", "", "", -1);
      else add(map, key, MC + "Entity", "moveEntity", "(DDD)V", "lz-fma", "", "", -1);
    } else if (f.equals("fma-push")) {
      add(map, key, MC + "Explosion", v125 || client ? "doExplosionA" : "doExplosion", "()V", "lz-fma", "", "", -1);
    } else if (f.equals("fma-ray")) {
      String walk = v125 ? "rayTraceBlocks_do_do" : client ? "func_28105_a" : "func_28099_a";
      add(map, key, world, walk, "(L" + MC + "Vec3D;L" + MC + "Vec3D;ZZ)L" + MC + "MovingObjectPosition;",
          "lz-fma", "", "", -1);
    } else if (f.equals("widen")) {
      if (side.equals("terrain")) add(map, key, MC + "MapGenCaves", v125 ? "generateCaveNode" : "releaseEntitySkin",
          "(" + (v125 ? "J" : "") + "II[BDDDFFFIID)V", "lz-widen", "", "", -1);
      else if (side.equals("render")) add(map, key, world, "func_4079_a",
          "(L" + MC + "Entity;F)L" + MC + "Vec3D;", "lz-widen", "", "", -1);
      else add(map, key, MC + "Entity", "moveFlying", "(FFF)V", "lz-widen", "", "", -1);
    } else if (f.equals("overflow")) {
      if (side.equals("terrain")) add(map, key, MC + "ChunkProviderGenerate", "populate",
          "(L" + MC + "IChunkProvider;II)V", "lz-lmul", "", "", -1);
      else if (side.equals("render"))
        add(map, key, MC + "EntityRenderer", "renderRainSnow", "(F)V", "lz-mul", "", "", -1);
      else add(map, key, world, tick, "()V", "lz-mul", "", "", -1);
    } else if (f.equals("clinit")) {
      if (!v125 && (side.equals("server") || side.equals("client"))) {
        String blockMap = "net.minecraft.src.ChunkBlockMap";
        add(map, key, MC + "Block", "<clinit>", "()V", "lz-eager", blockMap, "blocksList", 0);
        add(map, key, MC + "Chunk", client ? "func_25124_i" : "func_25083_h", "()V", "lz-eager-use", "", "", 0);
      } else {
        add(map, key, MC + "MathHelper", "sin", "(F)F", "lz-stale", "", "", -1);
      }
    } else if (f.equals("gc-ref")) {
      String method = v125 ? "createOrLoadRegionFile" : client ? "func_22193_a" : "func_22123_a";
      String desc = "(Ljava/io/File;II)L" + MC + "RegionFile;";
      add(map, key, MC + "RegionFileCache", method, desc, "lz-cleared", "", "", 0);
    } else if (f.equals("string-hash")) {
      String method = v125 ? "write" : "writeTagContents";
      add(map, key, MC + "NBTTagCompound", method, D_OUT, "lz-strhash", "tagMap", "", -1);
    } else if (f.equals("exc-text")) {
      add(map, key, MC + "NetworkManager", "onNetworkError", "(Ljava/lang/Exception;)V", "lz-text", "", "", -1);
    } else if (f.equals("crash-text")) {
      add(map, key, MC + "PanelCrashReport", "<init>", "(L" + MC + "UnexpectedThrowable;)V", "lz-text", "", "", -1);
    } else {
      throw new IllegalArgumentException("unknown optimizer-model family " + f);
    }
  }

  private static void add(Map<String, List<AtlasOps.Site>> map, String key, String owner, String method, String desc,
      String kind, String member, String aux, int param) {
    AtlasCatalogA.add(map, key, AtlasCatalogA.s(owner, method, desc, kind, member, aux, param));
  }

  private AtlasCatalogC() {}
}
