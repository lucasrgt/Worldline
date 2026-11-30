import java.io.File;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.BiomeGenBase;
import net.minecraft.src.Block;
import net.minecraft.src.Chunk;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityTracker;
import net.minecraft.src.PropertyManager;
import net.minecraft.src.SaveOldDir;
import net.minecraft.src.ServerConfigurationManager;
import net.minecraft.src.WorldInfo;
import net.minecraft.src.WorldManager;
import net.minecraft.src.WorldServer;

/** Mapped-name TerrainGame against the RetroMCP-recompiled Beta 1.7.3 dedicated server. */
final class MappedTerrainGame implements TerrainGame {
  private WorldServer world;

  @Override
  public void create(long seed, int dimension, File directory) {
    MinecraftServer server = new MinecraftServer();
    server.propertyManagerObj = new PropertyManager(new File(directory, "server.properties"));
    server.spawnPeacefulMobs = false;
    server.configManager = new ServerConfigurationManager(server);
    server.entityTracker[0] = new EntityTracker(server, 0);
    server.entityTracker[1] = new EntityTracker(server, -1);
    server.worldMngr = new WorldServer[2];
    SaveOldDir save = new SaveOldDir(directory, "world", true);
    WorldInfo info = new WorldInfo(seed, "world");
    info.setSpawnPosition(0, 64, 0);
    save.func_22094_a(info);
    world = new WorldServer(server, save, "world", dimension, seed);
    server.worldMngr[0] = world;
    server.worldMngr[1] = world;
    world.addWorldAccess(new WorldManager(server, world));
    world.difficultySetting = 0;
    world.setAllowedSpawnTypes(false, false);
    server.configManager.setPlayerManager(server.worldMngr);
  }

  @Override
  public void loadAndLight(int cx, int cz) {
    world.chunkProviderServer.loadChunk(cx, cz);
    while (world.func_6156_d()) {
    }
  }

  @Override
  public ChunkData chunk(int cx, int cz) {
    Chunk c = world.chunkProviderServer.provideChunk(cx, cz);
    return new ChunkData(c.xPosition, c.zPosition, c.blocks, c.data.data,
        c.skylightMap.data, c.blocklightMap.data, c.heightMap, c.isTerrainPopulated);
  }

  @Override
  public String[] biomes(int cx, int cz) {
    BiomeGenBase[] raw = world.getWorldChunkManager()
        .loadBlockGeneratorData(null, cx * 16, cz * 16, 16, 16);
    String[] names = new String[256];
    for (int index = 0; index < 256; index++)
      names[index] = raw[index].biomeName;
    return names;
  }

  @Override
  public Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<>();
    roles.put("net/minecraft/src/World", "world");
    roles.put("net/minecraft/src/Entity", "entity");
    roles.put("net/minecraft/src/BlockChest", "block");
    roles.put("net/minecraft/src/BlockFurnace", "block");
    roles.put("net/minecraft/src/BlockDispenser", "block");
    roles.put("net/minecraft/src/Item", "item");
    roles.put("net/minecraft/src/TileEntityDispenser", "tile");
    roles.put("net/minecraft/src/Explosion", "explosion");
    return roles;
  }

  @Override
  public int entityId(Object entity) {
    return ((Entity) entity).entityId;
  }

  @Override
  public int blockId(Object block) {
    return ((Block) block).blockID;
  }
}
