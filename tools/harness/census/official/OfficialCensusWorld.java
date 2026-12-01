import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.server.MinecraftServer;

/** Official-JAR twin of MappedCensusWorld against untouched Beta 1.7.3 server symbols. */
final class OfficialCensusWorld {
  MinecraftServer server;
  dp world; // WorldServer
  int slimeChunkX;
  int nonSlimeChunkX;

  void create(long seed, File workDir) {
    gg.a(); // StatList.func_27092_a: MinecraftServer.main offset 0 (Block, Item <clinit>)
    server = new MinecraftServer();
    server.d = new ky(new File(workDir, "server.properties")); // propertyManagerObj
    server.m = false; // spawnPeacefulMobs
    server.n = true; // pvpOn
    server.f = new fc(server); // configManager
    server.k[0] = new nl(server, 0); // entityTracker
    server.k[1] = new nl(server, -1);
    server.e = new dp[2]; // worldMngr
    ie save = new ie(workDir, "world", true); // SaveOldDir
    ct info = new ct(seed, "world"); // WorldInfo
    info.a(-22, 64, -22); // setSpawnPosition (outside 16-block arena spawn protection)
    save.a(info); // func_22094_a
    world = new dp(server, save, "world", 0, seed);
    server.e[0] = world;
    server.e[1] = world;
    world.a(new dm(server, world)); // addWorldAccess(WorldManager)
    world.q = 2; // difficultySetting
    world.a(false, false); // setAllowedSpawnTypes
    server.f.a(server.e); // setPlayerManager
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
    world.C.c(cx, cz); // chunkProviderServer.loadChunk
    drainLighting();
  }

  private int findChunk(boolean wantSlime) {
    for (int cx = 3; cx <= 40; cx++) {
      hi chunk = world.C.c(cx, 0);
      boolean isSlime = chunk.a(987234911L).nextInt(10) == 0; // func_334_a
      if (isSlime == wantSlime) {
        return cx;
      }
    }
    throw new IllegalStateException("no chunk found for wantSlime=" + wantSlime);
  }

  void drainLighting() {
    while (world.f()) { // func_6156_d
    }
  }

  void clearEntities() {
    List<Object> copy = new ArrayList<>();
    for (Object e : world.b) { // loadedEntityList
      copy.add(e);
    }
    for (Object obj : copy) {
      world.f((lq) obj); // removePlayer
    }
    world.b.clear();
    world.d.clear(); // playerEntities
    cz.a(); // AxisAlignedBB.clearBoundingBoxPool
    ba.a(); // Vec3D.initialize
  }

  void resetArena(int floorBlockId) {
    clearEntities();
    world.a(6000L); // setWorldTime
    world.q = 2; // difficultySetting
    for (int x = -8; x <= 8; x++) {
      for (int z = -8; z <= 8; z++) {
        for (int y = 63; y <= 92; y++) {
          int target = y <= 64 ? floorBlockId : 0;
          if (world.a(x, y, z) != target || world.c(x, y, z) != 0) {
            world.a(x, y, z, target, 0); // setBlockAndMetadata
          }
        }
      }
    }
    for (int x = -6; x <= 6; x++) {
      for (int z = -6; z <= 6; z++) {
        for (int y = 93; y <= 127; y++) {
          if (world.a(x, y, z) != 0) {
            world.a(x, y, z, 0, 0);
          }
        }
      }
    }
    world.g(); // calculateInitialSkylight
    drainLighting();
    CensusReflect.seedMathRandom(CensusConfig.MATH_SEED);
    world.r.setSeed(CensusConfig.RAND_SEED);
  }

  dl freshPlayer(String name, double x, double y, double z, String armorTier) {
    dl player = new dl(server, world, name, new pu(world)); // EntityPlayerMP
    player.a = OfficialCensusNet.create(); // playerNetServerHandler
    CensusReflect.writeInt(player, dl.class, "bM", 0); // ticksOfInvuln
    CensusReflect.writeInt(player, em.class, "d", 0); // damageRemainder
    player.ab = 20; // health
    player.bB = 0; // field_9083_ac
    player.ad = 0; // hurtTime
    player.c(x, y, z, 0.0F, 0.0F); // setLocationAndAngles
    player.aS = 0.0D;
    player.aT = 0.0D;
    player.aU = 0.0D;
    player.ba = true; // onGround
    int[] armor = CensusConstants.armorSet(armorTier);
    for (int slot = 0; slot < armor.length; slot++) {
      player.i.b[slot] = new fy(ej.c[armor[slot]], 1, 0); // inventory.armorInventory
    }
    return player;
  }

  static void seedEntityRand(lq entity, long seed) {
    ((Random) CensusReflect.read(entity, lq.class, "bv")).setSeed(seed);
  }

  static void setBlockSilent(dj w, int x, int y, int z, int id, int meta) {
    if (w.a(x, y, z) != id || w.c(x, y, z) != meta) {
      w.a(x, y, z, id, meta);
    }
  }
}
