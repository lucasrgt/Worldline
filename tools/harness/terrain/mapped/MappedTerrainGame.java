import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.BiomeGenBase;
import net.minecraft.src.Block;
import net.minecraft.src.Chunk;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.ChunkProviderServer;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityTracker;
import net.minecraft.src.PropertyManager;
import net.minecraft.src.SaveOldDir;
import net.minecraft.src.ServerConfigurationManager;
import net.minecraft.src.StatList;
import net.minecraft.src.WorldInfo;
import net.minecraft.src.WorldManager;
import net.minecraft.src.WorldServer;
import net.minecraft.src.WorldServerMulti;

/** Mapped-name TerrainGame against the RetroMCP-recompiled Beta 1.7.3 dedicated server. */
final class MappedTerrainGame implements TerrainGame {
  private WorldServer world;
  private WorldServer[] worlds;

  @Override
  public String gameId() {
    return "b1.7.3";
  }

  @Override
  public void create(long seed, int dimension, String worldType, File directory) {
    TerrainConfig.require("DEFAULT".equalsIgnoreCase(worldType),
        "Beta 1.7.3 supports only DEFAULT world type: " + worldType);
    StatList.func_27092_a(); // MinecraftServer.main offset 0, which runs Block and Item <clinit>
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
    worlds = new WorldServer[] {world};
  }

  @Override
  public void createRealStart(long seed, File directory) {
    StatList.func_27092_a(); // MinecraftServer.main offset 0, which runs Block and Item <clinit>
    MinecraftServer server = new MinecraftServer();
    server.propertyManagerObj = new PropertyManager(new File(directory, "server.properties"));
    server.spawnPeacefulMobs = server.propertyManagerObj.getBooleanProperty("spawn-animals", true);
    server.configManager = new ServerConfigurationManager(server);
    server.entityTracker[0] = new EntityTracker(server, 0);
    server.entityTracker[1] = new EntityTracker(server, -1);
    server.worldMngr = new WorldServer[2];
    SaveOldDir save = new SaveOldDir(directory, "world", true);
    for (int i = 0; i < server.worldMngr.length; i++) {
      if (i == 0) {
        server.worldMngr[i] = new WorldServer(server, save, "world", 0, seed);
      } else {
        server.worldMngr[i] = new WorldServerMulti(
            server, save, "world", -1, seed, server.worldMngr[0]);
      }
      server.worldMngr[i].addWorldAccess(new WorldManager(server, server.worldMngr[i]));
      boolean monsters = server.propertyManagerObj.getBooleanProperty("spawn-monsters", true);
      server.worldMngr[i].difficultySetting = monsters ? 1 : 0;
      server.worldMngr[i].setAllowedSpawnTypes(monsters, server.spawnPeacefulMobs);
      server.configManager.setPlayerManager(server.worldMngr);
    }
    worlds = server.worldMngr;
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

  private static void loadAndLightWorld(WorldServer target, int cx, int cz) {
    target.chunkProviderServer.loadChunk(cx, cz);
    while (target.func_6156_d()) {
    }
  }

  @Override
  public ChunkData chunk(int cx, int cz) {
    return toChunkData(world.chunkProviderServer.provideChunk(cx, cz));
  }

  @Override
  public int[] spawnPoint(int dimIndex) {
    ChunkCoordinates spawn = worlds[dimIndex].getSpawnPoint();
    return new int[] {spawn.posX, spawn.posY, spawn.posZ};
  }

  @Override
  public List<ChunkData> loadedChunks(int dimIndex) {
    List<?> raw = (List<?>) TerrainReflect.readField(
        worlds[dimIndex].chunkProviderServer, ChunkProviderServer.class, "field_727_f");
    List<ChunkData> result = new ArrayList<ChunkData>(raw.size());
    for (Object entry : raw)
      result.add(toChunkData((Chunk) entry));
    return result;
  }

  private static ChunkData toChunkData(Chunk c) {
    return new ChunkData(c.xPosition, c.zPosition, c.blocks, c.data.data,
        c.skylightMap.data, c.blocklightMap.data, c.heightMap, c.isTerrainPopulated);
  }

  @Override
  public String[] biomes(int cx, int cz) {
    return biomesWorld(world, cx, cz);
  }

  @Override
  public String[] biomes(int dimIndex, int cx, int cz) {
    return biomesWorld(worlds[dimIndex], cx, cz);
  }

  private static String[] biomesWorld(WorldServer target, int cx, int cz) {
    BiomeGenBase[] raw = target.getWorldChunkManager()
        .loadBlockGeneratorData(null, cx * 16, cz * 16, 16, 16);
    String[] names = new String[256];
    for (int index = 0; index < 256; index++)
      names[index] = raw[index].biomeName;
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
