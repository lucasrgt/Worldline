import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.MinecraftServer;

/**
 * Official-name twin of MappedTerrainGame against the untouched Beta 1.7.3 server JAR.
 * Every obfuscated symbol matches RetroMCP {@code conf/mappings.tiny} and verified JAR bytecode.
 */
final class OfficialTerrainGame implements TerrainGame {
  private dp world; // WorldServer
  private dp[] worlds;

  @Override
  public String gameId() {
    return "b1.7.3";
  }

  @Override
  public void create(long seed, int dimension, String worldType, File directory) {
    TerrainConfig.require("DEFAULT".equalsIgnoreCase(worldType),
        "Beta 1.7.3 supports only DEFAULT world type: " + worldType);
    gg.a(); // StatList.func_27092_a: MinecraftServer.main offset 0 (Block, Item <clinit>)
    MinecraftServer server = new MinecraftServer();
    server.d = new ky(new File(directory, "server.properties")); // propertyManagerObj
    server.m = false; // spawnPeacefulMobs
    server.f = new fc(server); // configManager
    server.k[0] = new nl(server, 0); // entityTracker
    server.k[1] = new nl(server, -1);
    server.e = new dp[2]; // worldMngr
    ie save = new ie(directory, "world", true); // SaveOldDir
    ct info = new ct(seed, "world"); // WorldInfo
    info.a(0, 64, 0); // setSpawnPosition
    save.a(info); // func_22094_a (saveWorldInfo)
    world = new dp(server, save, "world", dimension, seed);
    server.e[0] = world;
    server.e[1] = world;
    world.a(new dm(server, world)); // addWorldAccess(WorldManager)
    world.q = 0; // difficultySetting
    world.a(false, false); // setAllowedSpawnTypes
    server.f.a(server.e); // setPlayerManager
    worlds = new dp[] {world};
  }

  @Override
  public void createRealStart(long seed, File directory) {
    gg.a(); // StatList.func_27092_a: MinecraftServer.main offset 0 (Block, Item <clinit>)
    MinecraftServer server = new MinecraftServer();
    server.d = new ky(new File(directory, "server.properties")); // propertyManagerObj
    server.m = server.d.a("spawn-animals", true); // spawnPeacefulMobs
    server.f = new fc(server); // configManager
    server.k[0] = new nl(server, 0); // entityTracker
    server.k[1] = new nl(server, -1);
    server.e = new dp[2]; // worldMngr
    ie save = new ie(directory, "world", true); // SaveOldDir
    for (int i = 0; i < server.e.length; i++) {
      if (i == 0) {
        server.e[i] = new dp(server, save, "world", 0, seed);
      } else {
        server.e[i] = new eg(server, save, "world", -1, seed, server.e[0]); // WorldServerMulti
      }
      server.e[i].a(new dm(server, server.e[i])); // addWorldAccess(WorldManager)
      boolean monsters = server.d.a("spawn-monsters", true);
      server.e[i].q = monsters ? 1 : 0; // difficultySetting
      server.e[i].a(monsters, server.m); // setAllowedSpawnTypes
      server.f.a(server.e); // setPlayerManager
    }
    worlds = server.e;
    world = worlds[0];
  }

  @Override
  public int[] realStartDims() {
    return new int[] {0, -1};
  }

  @Override
  public void loadAndLight(int cx, int cz) {
    loadAndLightWorld(world, cx, cz);
  }

  @Override
  public void loadAndLight(int dimIndex, int cx, int cz) {
    loadAndLightWorld(worlds[dimIndex], cx, cz);
  }

  private static void loadAndLightWorld(dp target, int cx, int cz) {
    target.C.c(cx, cz); // chunkProviderServer.loadChunk
    while (target.f()) { // func_6156_d
    }
  }

  @Override
  public ChunkData chunk(int cx, int cz) {
    return toChunkData(world.C.b(cx, cz)); // chunkProviderServer.provideChunk
  }

  @Override
  public int[] spawnPoint(int dimIndex) {
    ay spawn = worlds[dimIndex].n(); // getSpawnPoint
    return new int[] {spawn.a, spawn.b, spawn.c};
  }

  @Override
  public List<ChunkData> loadedChunks(int dimIndex) {
    List<?> raw = (List<?>) TerrainReflect.readField(worlds[dimIndex].C, he.class, "g");
    List<ChunkData> result = new ArrayList<ChunkData>(raw.size());
    for (Object entry : raw)
      result.add(toChunkData((hi) entry));
    return result;
  }

  private static ChunkData toChunkData(hi c) {
    return new ChunkData(c.j, c.k, c.b, c.e.a, c.f.a, c.g.a, c.h, c.n);
  }

  @Override
  public String[] biomes(int cx, int cz) {
    return biomesWorld(world, cx, cz);
  }

  @Override
  public String[] biomes(int dimIndex, int cx, int cz) {
    return biomesWorld(worlds[dimIndex], cx, cz);
  }

  private static String[] biomesWorld(dp target, int cx, int cz) {
    gs[] raw = target.a().a((gs[]) null, cx * 16, cz * 16, 16, 16); // getWorldChunkManager
    String[] names = new String[256];
    for (int index = 0; index < 256; index++)
      names[index] = raw[index].n; // BiomeGenBase.biomeName
    return names;
  }

  @Override
  public byte[] biomeIds(int dimIndex, int cx, int cz) {
    throw new UnsupportedOperationException("b1.7.3 uses string biomes");
  }

  @Override
  public String biomeNameForId(int id) {
    throw new UnsupportedOperationException("b1.7.3 uses string biomes");
  }

  @Override
  public void drainIo() {
  }

  @Override
  public Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<String, String>();
    roles.put("dj", "world"); // World
    roles.put("lq", "entity"); // Entity
    roles.put("e", "block"); // BlockChest
    roles.put("lz", "block"); // BlockFurnace
    roles.put("pa", "block"); // BlockDispenser
    roles.put("ej", "item"); // Item
    roles.put("ak", "tile"); // TileEntityDispenser
    roles.put("kh", "explosion"); // Explosion
    return roles;
  }

  @Override
  public int entityId(Object entity) {
    return ((lq) entity).aG;
  }

  @Override
  public int blockId(Object block) {
    return ((na) block).bn; // Block.blockID
  }
}
