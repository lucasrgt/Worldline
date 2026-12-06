import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.MinecraftServer;

/**
 * Official-name twin of MappedTerrain125Game against the untouched Minecraft 1.2.5 server JAR.
 * Every obfuscated symbol matches RetroMCP 1.2.5 {@code conf/mappings.tiny}.
 */
final class OfficialTerrain125Game implements TerrainGame {
  private gp world; // WorldServer
  private gp[] worlds;

  @Override
  public String gameId() {
    return "1.2.5";
  }

  @Override
  public void create(long seed, int dimension, String worldType, File directory) {
    ky.a(); // StatList.func_27092_a: MinecraftServer.main offset 0 (Block, Item <clinit>)
    MinecraftServer server = new MinecraftServer();
    server.d = new sv(new File(directory, "server.properties")); // propertyManagerObj
    server.o = false; // spawnPeacefulMobs
    server.p = false; // spawn-npcs
    server.t = 256; // buildLimit
    server.h = new jg(server); // configManager
    server.m[0] = new xa(server, 0); // entityTracker
    server.m[1] = new xa(server, -1);
    server.m[2] = new xa(server, 1);
    server.e = new gp[3]; // worldMngr
    server.g = new long[3][100];
    ej type = resolveWorldType(worldType);
    ip settings = new ip(seed, 0, true, false, type); // WorldSettings
    ux save = new ux(directory, "world", true); // AnvilSaveHandler
    fj info = new fj(settings, "world"); // WorldInfo
    info.a(0, 64, 0); // setSpawnPosition
    info.a(19133); // setSaveVersion
    save.a(info); // saveWorldInfo
    world = new gp(server, save, "world", dimension, settings);
    server.e[0] = world;
    server.e[1] = world;
    server.e[2] = world;
    world.a(new gk(server, world)); // addWorldAccess(WorldManager)
    world.q = 0; // difficultySetting
    world.a(false, false); // setAllowedSpawnTypes
    server.h.a(server.e); // setPlayerManager
    worlds = new gp[] {world};
  }

  @Override
  public void createRealStart(long seed, File directory) {
    ky.a(); // StatList.func_27092_a: MinecraftServer.main offset 0 (Block, Item <clinit>)
    MinecraftServer server = new MinecraftServer();
    server.d = new sv(new File(directory, "server.properties"));
    server.o = server.d.a("spawn-animals", true);
    server.p = server.d.a("spawn-npcs", true);
    server.t = 256;
    server.h = new jg(server);
    server.m[0] = new xa(server, 0);
    server.m[1] = new xa(server, -1);
    server.m[2] = new xa(server, 1);
    server.e = new gp[3];
    server.g = new long[3][100];
    int gameType = ip.a(server.d.a("gamemode", 0)); // WorldSettings.validGameType
    boolean structures = server.d.a("generate-structures", true);
    ip settings = new ip(seed, gameType, structures, false, ej.b); // WorldType.DEFAULT
    ux save = new ux(directory, "world", true);
    int difficulty = server.d.a("difficulty", 1);
    boolean monsters = server.d.a("spawn-monsters", true);
    for (int i = 0; i < 3; i++) {
      int dim = i == 1 ? -1 : i == 2 ? 1 : 0;
      server.e[i] = i == 0
          ? new gp(server, save, "world", dim, settings)
          : new hy(server, save, "world", dim, settings, server.e[0]); // WorldServerMulti
      server.e[i].a(new gk(server, server.e[i]));
      server.e[i].q = difficulty;
      server.e[i].a(monsters, server.o);
      server.e[i].s().d(gameType); // getWorldInfo().setGameType
      server.h.a(server.e);
    }
    worlds = server.e;
    world = worlds[0];
  }

  private static ej resolveWorldType(String name) {
    ej type = ej.a(name); // WorldType.parseWorldType
    TerrainConfig.require(type != null, "unknown 1.2.5 WorldType: " + name);
    return type;
  }

  @Override
  public int[] realStartDims() {
    return new int[] {0};
  }

  @Override
  public void loadAndLight(int cx, int cz) {
    loadAndLightWorld(world, cx, cz);
  }

  @Override
  public void loadAndLight(int dimIndex, int cx, int cz) {
    loadAndLightWorld(worlds[dimIndex], cx, cz);
  }

  private static void loadAndLightWorld(gp target, int cx, int cz) {
    target.G.c(cx, cz); // chunkProviderServer.loadChunk
    while (target.z()) { // updatingLighting
    }
  }

  @Override
  public ChunkData chunk(int cx, int cz) {
    return toChunkData(world.G.b(cx, cz)); // chunkProviderServer.provideChunk
  }

  @Override
  public int[] spawnPoint(int dimIndex) {
    cf spawn = worlds[dimIndex].p(); // getSpawnPoint
    return new int[] {spawn.a, spawn.b, spawn.c};
  }

  @Override
  public List<ChunkData> loadedChunks(int dimIndex) {
    List<?> raw = (List<?>) TerrainReflect.readField(worlds[dimIndex].G, mp.class, "g");
    List<ChunkData> result = new ArrayList<ChunkData>(raw.size());
    for (Object entry : raw)
      result.add(toChunkData((my) entry));
    return result;
  }

  private static ChunkData toChunkData(my c) {
    ix[] sections = c.h(); // getBlockStorageArray
    int mask = 0;
    byte[] blocks = new byte[65536];
    byte[] add = null;
    byte[] meta = new byte[32768];
    byte[] sky = new byte[32768];
    byte[] blockLight = new byte[32768];
    for (int s = 0; s < 16; s++) {
      ix ebs = sections[s];
      if (ebs == null)
        continue;
      mask |= 1 << s;
      System.arraycopy(ebs.g(), 0, blocks, s * 4096, 4096); // blockLSBArray
      ym msb = ebs.h(); // getBlockMSBArray
      if (msb != null) {
        if (add == null)
          add = new byte[32768];
        System.arraycopy(msb.a, 0, add, s * 2048, 2048);
      }
      System.arraycopy(ebs.i().a, 0, meta, s * 2048, 2048); // blockMetadataArray
      if (ebs.k() != null) // getSkylightArray
        System.arraycopy(ebs.k().a, 0, sky, s * 2048, 2048);
      if (ebs.j() != null) // getBlocklightArray
        System.arraycopy(ebs.j().a, 0, blockLight, s * 2048, 2048);
    }
    ByteBuffer heightBuf = ByteBuffer.allocate(1024);
    for (int i = 0; i < 256; i++)
      heightBuf.putInt(c.f[i]); // heightMap
    byte[] biomes = c.l().clone(); // getBiomeArray
    return new ChunkData(c.g, c.h, mask, blocks, add, meta, sky, blockLight,
        heightBuf.array(), biomes, c.k);
  }

  @Override
  public String[] biomes(int cx, int cz) {
    return biomes(0, cx, cz);
  }

  @Override
  public String[] biomes(int dimIndex, int cx, int cz) {
    lt[] raw = worlds[dimIndex].a().b((lt[]) null, cx * 16, cz * 16, 16, 16);
    String[] names = new String[256];
    for (int i = 0; i < 256; i++)
      names[i] = raw[i].y; // BiomeGenBase.biomeName
    return names;
  }

  @Override
  public byte[] biomeIds(int dimIndex, int cx, int cz) {
    lt[] raw = worlds[dimIndex].a().b((lt[]) null, cx * 16, cz * 16, 16, 16);
    byte[] ids = new byte[256];
    for (int i = 0; i < 256; i++) {
      TerrainConfig.require(raw[i] != null && raw[i].y != null,
          "null biome in WorldChunkManager at " + cx + "," + cz);
      ids[i] = (byte) raw[i].M; // BiomeGenBase.biomeID
    }
    return ids;
  }

  @Override
  public String biomeNameForId(int id) {
    lt b = lt.a[id]; // BiomeGenBase.biomeList
    TerrainConfig.require(b != null && b.y != null, "unknown 1.2.5 biome id: " + id);
    return b.y;
  }

  @Override
  public void drainIo() {
    dk.a.a(); // ThreadedFileIOBase.threadedIOInstance.waitForFinish()
  }

  @Override
  public Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<String, String>();
    roles.put("ge", "world"); // World
    roles.put("tv", "entity"); // Entity
    roles.put("f", "block"); // BlockChest
    roles.put("uf", "block"); // BlockFurnace
    roles.put("zz", "block"); // BlockDispenser
    roles.put("gd", "block"); // BlockBrewingStand
    roles.put("id", "item"); // Item
    roles.put("bm", "tile"); // TileEntityDispenser
    roles.put("db", "tile"); // TileEntityEnchantmentTable
    roles.put("sb", "explosion"); // Explosion
    return roles;
  }

  @Override
  public int entityId(Object entity) {
    return ((tv) entity).bd; // Entity.entityId
  }

  @Override
  public int blockId(Object block) {
    return ((vz) block).bO; // Block.blockID
  }

  @Override
  public String chunkEntities(int dimIndex, int cx, int cz) throws Exception {
    my c = worlds[dimIndex].G.b(cx, cz); // chunkProviderServer.provideChunk
    StringBuilder sb = new StringBuilder();
    int count = 0;
    for (int s = 0; s < c.j.length; s++) { // Chunk.entityLists
      for (Object obj : c.j[s]) {
        tv e = (tv) obj; // Entity
        String name = kr.b(e); // EntityList.getEntityString
        sb.append(name == null ? "unknown" : name).append('@')
            .append(Long.toHexString(Double.doubleToRawLongBits(e.bm))).append(',')
            .append(Long.toHexString(Double.doubleToRawLongBits(e.bn))).append(',')
            .append(Long.toHexString(Double.doubleToRawLongBits(e.bo))).append('\n');
        count++;
      }
    }
    return count == 0 ? "0" : count + "/"
        + HexDigest.sha256Hex(sb.toString().getBytes(StandardCharsets.UTF_8)).substring(0, 16);
  }
}
