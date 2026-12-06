import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.AxisAlignedBB;
import net.minecraft.src.Block;
import net.minecraft.src.Chunk;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.EntityTracker;
import net.minecraft.src.Item;
import net.minecraft.src.ItemInWorldManager;
import net.minecraft.src.ItemStack;
import net.minecraft.src.PropertyManager;
import net.minecraft.src.SaveOldDir;
import net.minecraft.src.ServerConfigurationManager;
import net.minecraft.src.StatList;
import net.minecraft.src.Vec3D;
import net.minecraft.src.World;
import net.minecraft.src.WorldInfo;
import net.minecraft.src.WorldManager;
import net.minecraft.src.WorldServer;

/** Manages the headless RetroMCP WorldServer, arenas, chunks, and fresh test players. */
final class MappedCensusWorld {
  MinecraftServer server;
  WorldServer world;
  int slimeChunkX;
  int nonSlimeChunkX;

  void create(long seed, File workDir) {
    StatList.func_27092_a(); // MinecraftServer.main offset 0, which runs Block and Item <clinit>
    server = new MinecraftServer();
    server.propertyManagerObj = new PropertyManager(new File(workDir, "server.properties"));
    server.spawnPeacefulMobs = false;
    server.pvpOn = true;
    server.configManager = new ServerConfigurationManager(server);
    server.entityTracker[0] = new EntityTracker(server, 0);
    server.entityTracker[1] = new EntityTracker(server, -1);
    server.worldMngr = new WorldServer[2];
    SaveOldDir save = new SaveOldDir(workDir, "world", true);
    WorldInfo info = new WorldInfo(seed, "world");
    info.setSpawnPosition(-22, 64, -22);
    save.func_22094_a(info);
    world = new WorldServer(server, save, "world", 0, seed);
    server.worldMngr[0] = world;
    server.worldMngr[1] = world;
    world.addWorldAccess(new WorldManager(server, world));
    world.difficultySetting = 2;
    world.setAllowedSpawnTypes(false, false);
    server.configManager.setPlayerManager(server.worldMngr);
    for (int cx = -2; cx <= 2; cx++) {
      for (int cz = -2; cz <= 2; cz++) {
        loadChunk(cx, cz);
      }
    }
    loadChunk(8, 0);
    slimeChunkX = findChunk(true);
    nonSlimeChunkX = findChunk(false);
    preloadNeighbors(slimeChunkX, 0);
    preloadNeighbors(nonSlimeChunkX, 0);
  }

  private void preloadNeighbors(int cx, int cz) {
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        loadChunk(cx + dx, cz + dz);
      }
    }
  }

  void loadChunk(int cx, int cz) {
    world.chunkProviderServer.loadChunk(cx, cz);
    drainLighting();
  }

  private int findChunk(boolean wantSlime) {
    for (int cx = 3; cx <= 40; cx++) {
      Chunk chunk = world.chunkProviderServer.loadChunk(cx, 0);
      boolean isSlime = chunk.func_334_a(987234911L).nextInt(10) == 0;
      if (isSlime == wantSlime) {
        return cx;
      }
    }
    throw new IllegalStateException("no chunk found for wantSlime=" + wantSlime);
  }

  void drainLighting() {
    while (world.func_6156_d()) {
    }
  }

  void clearEntities() {
    List<Object> copy = new ArrayList<>();
    for (Object e : world.loadedEntityList) {
      copy.add(e);
    }
    for (Object obj : copy) {
      Entity entity = (Entity) obj;
      world.removePlayer(entity);
    }
    world.loadedEntityList.clear();
    world.playerEntities.clear();
    AxisAlignedBB.clearBoundingBoxPool();
    Vec3D.initialize();
  }

  void resetArena(int floorBlockId) {
    clearEntities();
    world.setWorldTime(6000L);
    world.difficultySetting = 2;
    for (int x = -8; x <= 8; x++) {
      for (int z = -8; z <= 8; z++) {
        for (int y = 63; y <= 92; y++) {
          int target = y <= 64 ? floorBlockId : 0;
          if (world.getBlockId(x, y, z) != target || world.getBlockMetadata(x, y, z) != 0) {
            world.setBlockAndMetadata(x, y, z, target, 0);
          }
        }
      }
    }
    for (int x = -6; x <= 6; x++) {
      for (int z = -6; z <= 6; z++) {
        for (int y = 93; y <= 127; y++) {
          if (world.getBlockId(x, y, z) != 0) {
            world.setBlockAndMetadata(x, y, z, 0, 0);
          }
        }
      }
    }
    world.calculateInitialSkylight();
    drainLighting();
    CensusReflect.seedMathRandom(CensusConfig.MATH_SEED);
    world.rand.setSeed(CensusConfig.RAND_SEED);
  }

  EntityPlayerMP freshPlayer(String name, double x, double y, double z, String armorTier) {
    EntityPlayerMP player = new EntityPlayerMP(server, world, name, new ItemInWorldManager(world));
    player.playerNetServerHandler = MappedCensusNet.create();
    CensusReflect.writeInt(player, EntityPlayerMP.class, "ticksOfInvuln", 0);
    CensusReflect.writeInt(player, EntityPlayer.class, "damageRemainder", 0);
    player.health = 20;
    player.field_9083_ac = 0;
    player.hurtTime = 0;
    player.setLocationAndAngles(x, y, z, 0.0F, 0.0F);
    player.motionX = 0.0D;
    player.motionY = 0.0D;
    player.motionZ = 0.0D;
    player.onGround = true;
    int[] armor = CensusConstants.armorSet(armorTier);
    for (int slot = 0; slot < armor.length; slot++) {
      player.inventory.armorInventory[slot] = new ItemStack(Item.itemsList[armor[slot]], 1, 0);
    }
    return player;
  }

  static void seedEntityRand(Entity entity, long seed) {
    ((Random) CensusReflect.read(entity, Entity.class, "rand")).setSeed(seed);
  }

  static void setBlockSilent(World w, int x, int y, int z, int id, int meta) {
    if (w.getBlockId(x, y, z) != id || w.getBlockMetadata(x, y, z) != meta) {
      w.setBlockAndMetadata(x, y, z, id, meta);
    }
  }
}
