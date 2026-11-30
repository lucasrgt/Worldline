import java.io.File;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;

/**
 * Official-name twin of MappedTerrainGame against the untouched Beta 1.7.3 server JAR.
 * Every obfuscated symbol matches RetroMCP {@code conf/mappings.tiny} and verified JAR bytecode.
 */
final class OfficialTerrainGame implements TerrainGame {
  private dp world; // WorldServer

  @Override
  public void create(long seed, int dimension, File directory) {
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
  }

  @Override
  public void loadAndLight(int cx, int cz) {
    world.C.c(cx, cz); // chunkProviderServer.loadChunk
    while (world.f()) { // func_6156_d
    }
  }

  @Override
  public ChunkData chunk(int cx, int cz) {
    hi c = world.C.b(cx, cz); // chunkProviderServer.provideChunk
    return new ChunkData(c.j, c.k, c.b, c.e.a, c.f.a, c.g.a, c.h, c.n);
  }

  @Override
  public String[] biomes(int cx, int cz) {
    gs[] raw = world.a().a((gs[]) null, cx * 16, cz * 16, 16, 16); // getWorldChunkManager
    String[] names = new String[256];
    for (int index = 0; index < 256; index++)
      names[index] = raw[index].n; // BiomeGenBase.biomeName
    return names;
  }

  @Override
  public Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<>();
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
