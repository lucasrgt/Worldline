import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.AnvilSaveHandler;
import net.minecraft.src.BiomeGenBase;
import net.minecraft.src.Block;
import net.minecraft.src.Chunk;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.ChunkProviderServer;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityList;
import net.minecraft.src.EntityTracker;
import net.minecraft.src.ExtendedBlockStorage;
import net.minecraft.src.NibbleArray;
import net.minecraft.src.PropertyManager;
import net.minecraft.src.ServerConfigurationManager;
import net.minecraft.src.StatList;
import net.minecraft.src.ThreadedFileIOBase;
import net.minecraft.src.WorldInfo;
import net.minecraft.src.WorldManager;
import net.minecraft.src.WorldServer;
import net.minecraft.src.WorldServerMulti;
import net.minecraft.src.WorldSettings;
import net.minecraft.src.WorldType;

/** Mapped-name TerrainGame against the RetroMCP-recompiled Minecraft 1.2.5 dedicated server. */
final class MappedTerrain125Game implements TerrainGame {
  private WorldServer world;
  private WorldServer[] worlds;

  @Override
  public String gameId() {
    return "1.2.5";
  }

  @Override
  public void create(long seed, int dimension, String worldType, File directory) {
    StatList.func_27092_a(); // MinecraftServer.main offset 0, which runs Block and Item <clinit>
    MinecraftServer server = new MinecraftServer();
    server.propertyManagerObj = new PropertyManager(new File(directory, "server.properties"));
    server.spawnPeacefulMobs = false;
    server.field_44002_p = false;
    server.buildLimit = 256;
    server.configManager = new ServerConfigurationManager(server);
    server.entityTracker[0] = new EntityTracker(server, 0);
    server.entityTracker[1] = new EntityTracker(server, -1);
    server.entityTracker[2] = new EntityTracker(server, 1);
    server.worldMngr = new WorldServer[3];
    server.field_40028_g = new long[3][100];
    WorldType type = resolveWorldType(worldType);
    WorldSettings settings = new WorldSettings(seed, 0, true, false, type);
    AnvilSaveHandler save = new AnvilSaveHandler(directory, "world", true);
    WorldInfo info = new WorldInfo(settings, "world");
    info.setSpawnPosition(0, 64, 0);
    info.setSaveVersion(19133);
    save.saveWorldInfo(info);
    world = new WorldServer(server, save, "world", dimension, settings);
    server.worldMngr[0] = world;
    server.worldMngr[1] = world;
    server.worldMngr[2] = world;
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
    server.field_44002_p = server.propertyManagerObj.getBooleanProperty("spawn-npcs", true);
    server.buildLimit = 256;
    server.configManager = new ServerConfigurationManager(server);
    server.entityTracker[0] = new EntityTracker(server, 0);
    server.entityTracker[1] = new EntityTracker(server, -1);
    server.entityTracker[2] = new EntityTracker(server, 1);
    server.worldMngr = new WorldServer[3];
    server.field_40028_g = new long[3][100];
    int gameType = WorldSettings.validGameType(
        server.propertyManagerObj.getIntProperty("gamemode", 0));
    boolean structures = server.propertyManagerObj.getBooleanProperty("generate-structures", true);
    WorldSettings settings = new WorldSettings(seed, gameType, structures, false,
        WorldType.DEFAULT);
    AnvilSaveHandler save = new AnvilSaveHandler(directory, "world", true);
    int difficulty = server.propertyManagerObj.getIntProperty("difficulty", 1);
    boolean monsters = server.propertyManagerObj.getBooleanProperty("spawn-monsters", true);
    for (int i = 0; i < 3; i++) {
      int dim = i == 1 ? -1 : i == 2 ? 1 : 0;
      server.worldMngr[i] = i == 0
          ? new WorldServer(server, save, "world", dim, settings)
          : new WorldServerMulti(server, save, "world", dim, settings, server.worldMngr[0]);
      server.worldMngr[i].addWorldAccess(new WorldManager(server, server.worldMngr[i]));
      server.worldMngr[i].difficultySetting = difficulty;
      server.worldMngr[i].setAllowedSpawnTypes(monsters, server.spawnPeacefulMobs);
      server.worldMngr[i].getWorldInfo().setGameType(gameType);
      server.configManager.setPlayerManager(server.worldMngr);
    }
    worlds = server.worldMngr;
    world = worlds[0];
  }

  private static WorldType resolveWorldType(String name) {
    WorldType type = WorldType.parseWorldType(name);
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

  private static void loadAndLightWorld(WorldServer target, int cx, int cz) {
    target.chunkProviderServer.loadChunk(cx, cz);
    while (target.updatingLighting()) {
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
    ExtendedBlockStorage[] sections = c.getBlockStorageArray();
    int mask = 0;
    byte[] blocks = new byte[65536];
    byte[] add = null;
    byte[] meta = new byte[32768];
    byte[] sky = new byte[32768];
    byte[] blockLight = new byte[32768];
    for (int s = 0; s < 16; s++) {
      ExtendedBlockStorage ebs = sections[s];
      if (ebs == null)
        continue;
      mask |= 1 << s;
      System.arraycopy(ebs.func_48590_g(), 0, blocks, s * 4096, 4096);
      NibbleArray msb = ebs.getBlockMSBArray();
      if (msb != null) {
        if (add == null)
          add = new byte[32768];
        System.arraycopy(msb.data, 0, add, s * 2048, 2048);
      }
      System.arraycopy(ebs.func_48594_i().data, 0, meta, s * 2048, 2048);
      if (ebs.getSkylightArray() != null)
        System.arraycopy(ebs.getSkylightArray().data, 0, sky, s * 2048, 2048);
      if (ebs.getBlocklightArray() != null)
        System.arraycopy(ebs.getBlocklightArray().data, 0, blockLight, s * 2048, 2048);
    }
    ByteBuffer heightBuf = ByteBuffer.allocate(1024);
    for (int i = 0; i < 256; i++)
      heightBuf.putInt(c.heightMap[i]);
    byte[] biomes = c.getBiomeArray().clone();
    return new ChunkData(c.xPosition, c.zPosition, mask, blocks, add, meta, sky, blockLight,
        heightBuf.array(), biomes, c.isTerrainPopulated);
  }

  @Override
  public String[] biomes(int cx, int cz) {
    return biomes(0, cx, cz);
  }

  @Override
  public String[] biomes(int dimIndex, int cx, int cz) {
    BiomeGenBase[] raw = worlds[dimIndex].getWorldChunkManager()
        .loadBlockGeneratorData(null, cx * 16, cz * 16, 16, 16);
    String[] names = new String[256];
    for (int i = 0; i < 256; i++)
      names[i] = raw[i].biomeName;
    return names;
  }

  @Override
  public byte[] biomeIds(int dimIndex, int cx, int cz) {
    BiomeGenBase[] raw = worlds[dimIndex].getWorldChunkManager()
        .loadBlockGeneratorData(null, cx * 16, cz * 16, 16, 16);
    byte[] ids = new byte[256];
    for (int i = 0; i < 256; i++) {
      TerrainConfig.require(raw[i] != null && raw[i].biomeName != null,
          "null biome in WorldChunkManager at " + cx + "," + cz);
      ids[i] = (byte) raw[i].biomeID;
    }
    return ids;
  }

  @Override
  public String biomeNameForId(int id) {
    BiomeGenBase b = BiomeGenBase.biomeList[id];
    TerrainConfig.require(b != null && b.biomeName != null, "unknown 1.2.5 biome id: " + id);
    return b.biomeName;
  }

  @Override
  public void drainIo() {
    try {
      ThreadedFileIOBase.threadedIOInstance.waitForFinish();
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrupted draining ThreadedFileIOBase", error);
    }
  }

  @Override
  public Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<String, String>();
    roles.put("net/minecraft/src/World", "world");
    roles.put("net/minecraft/src/Entity", "entity");
    roles.put("net/minecraft/src/BlockChest", "block");
    roles.put("net/minecraft/src/BlockFurnace", "block");
    roles.put("net/minecraft/src/BlockDispenser", "block");
    roles.put("net/minecraft/src/BlockBrewingStand", "block");
    roles.put("net/minecraft/src/Item", "item");
    roles.put("net/minecraft/src/TileEntityDispenser", "tile");
    roles.put("net/minecraft/src/TileEntityEnchantmentTable", "tile");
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

  @Override
  public String chunkEntities(int dimIndex, int cx, int cz) throws Exception {
    Chunk c = worlds[dimIndex].chunkProviderServer.provideChunk(cx, cz);
    StringBuilder sb = new StringBuilder();
    int count = 0;
    for (int s = 0; s < c.entityLists.length; s++) {
      for (Object obj : c.entityLists[s]) {
        Entity e = (Entity) obj;
        String name = EntityList.getEntityString(e);
        sb.append(name == null ? "unknown" : name).append('@')
            .append(Long.toHexString(Double.doubleToRawLongBits(e.posX))).append(',')
            .append(Long.toHexString(Double.doubleToRawLongBits(e.posY))).append(',')
            .append(Long.toHexString(Double.doubleToRawLongBits(e.posZ))).append('\n');
        count++;
      }
    }
    return count == 0 ? "0" : count + "/"
        + HexDigest.sha256Hex(sb.toString().getBytes(StandardCharsets.UTF_8)).substring(0, 16);
  }
}
