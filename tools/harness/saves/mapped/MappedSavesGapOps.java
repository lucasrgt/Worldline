import java.io.File;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.ConvertProgressUpdater;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.Item;
import net.minecraft.src.ItemInWorldManager;
import net.minecraft.src.ItemStack;
import net.minecraft.src.MapData;
import net.minecraft.src.MinecraftException;
import net.minecraft.src.SaveConverterMcRegion;
import net.minecraft.src.StatList;
import net.minecraft.src.TileEntityNote;
import net.minecraft.src.TileEntityPiston;
import net.minecraft.src.WorldInfo;
import net.minecraft.src.WorldServer;

/** Gap-closing Beta 1.7.3 operations for the RetroMCP-mapped save twin. */
final class MappedSavesGapOps {
  private MappedSavesGapOps() {
  }

  static void configureNoteBlockEx(WorldServer w, int x, int y, int z, byte note,
      boolean prevRed) {
    TileEntityNote music = (TileEntityNote) w.getBlockTileEntity(x, y, z);
    music.note = note;
    music.previousRedstoneState = prevRed;
    music.onInventoryChanged();
  }

  static void placeMovingPiston(WorldServer w, int x, int y, int z, int blockId, int meta,
      int facing, boolean extending, boolean renderHead, float progress) {
    w.setBlockAndMetadataWithNotify(x, y, z, 36, facing);
    TileEntityPiston te = new TileEntityPiston(blockId, meta, facing, extending, renderHead);
    SavesSeeds.writeFloat(te, TileEntityPiston.class, "progress", progress);
    SavesSeeds.writeFloat(te, TileEntityPiston.class, "lastProgress", progress);
    w.setBlockTileEntity(x, y, z, te);
    te.onInventoryChanged();
  }

  static void createAndLoginPlayerEx(MinecraftServer server, WorldServer targetWorld, int dim,
      String username, double x, double y, double z, float yaw, float pitch, int health, int fire,
      int air, float fallDistance, boolean sleeping, int sleepTimer, int[] bedSpawn,
      int[][] mainSlots, int[][] armorSlots) {
    EntityPlayerMP player = new EntityPlayerMP(server, targetWorld, username,
        new ItemInWorldManager(targetWorld));
    player.playerNetServerHandler = MappedSavesNet.create();
    player.dimension = dim;
    player.setLocationAndAngles(x, y, z, yaw, pitch);
    player.health = health;
    player.fire = fire;
    player.air = air;
    player.onGround = true;
    SavesSeeds.writeFloat(player, Entity.class, "fallDistance", fallDistance);
    SavesSeeds.writeBoolean(player, EntityPlayer.class, "sleeping", sleeping);
    SavesSeeds.writeInt(player, EntityPlayer.class, "sleepTimer", sleepTimer);
    if (bedSpawn != null) {
      player.setSpawnChunk(new ChunkCoordinates(bedSpawn[0], bedSpawn[1], bedSpawn[2]));
    }
    for (int[] s : mainSlots) {
      player.inventory.mainInventory[s[0]] = new ItemStack(s[1], s[2], s[3]);
    }
    for (int[] s : armorSlots) {
      player.inventory.armorInventory[s[0]] = new ItemStack(s[1], s[2], s[3]);
    }
    server.configManager.playerLoggedIn(player);
  }

  static void reloadAndLoginPlayerEx(MinecraftServer server, WorldServer overworld,
      String username) {
    EntityPlayerMP player = new EntityPlayerMP(server, overworld, username,
        new ItemInWorldManager(overworld));
    player.playerNetServerHandler = MappedSavesNet.create();
    server.configManager.readPlayerDataFromFile(player);
    player.setWorldHandler(server.getWorldManager(player.dimension));
    server.configManager.playerLoggedIn(player);
  }

  static void updatePlayerHealthAndFire(MinecraftServer server, String username, int health,
      int fire) {
    EntityPlayerMP player = server.configManager.getPlayerEntity(username);
    if (player == null) {
      throw new IllegalStateException("player not logged in: " + username);
    }
    player.health = health;
    player.fire = fire;
  }

  static long probeSaveFormatWorldTime(File runDir, String worldName) {
    WorldInfo info = new SaveConverterMcRegion(runDir).getWorldInfo(worldName);
    return info == null ? -1L : info.getWorldTime();
  }

  static void convertAlphaToMcRegion(File runDir) {
    StatList.func_27092_a(); // MinecraftServer.main offset 0
    MinecraftServer tempServer = new MinecraftServer();
    SaveConverterMcRegion converter = new SaveConverterMcRegion(runDir);
    if (converter.isOldSaveType("nonexistent")) {
      throw new IllegalStateException("nonexistent world reported as old save type");
    }
    if (!converter.isOldSaveType("world")) {
      throw new IllegalStateException("Alpha world was not recognized as old save type");
    }
    if (!converter.converMapToMCRegion("world", new ConvertProgressUpdater(tempServer))) {
      throw new IllegalStateException("SaveConverterMcRegion.converMapToMCRegion returned false");
    }
    if (converter.isOldSaveType("world")) {
      throw new IllegalStateException("Converted world still reported as old save type");
    }
  }

  static String checkSessionLockGuard(MappedSavesGame game, WorldServer w, boolean viaSaveAll,
      boolean viaUnload, int dim, int cx, int cz) {
    try {
      if (viaSaveAll && !viaUnload) {
        Throwable logged = SavesSeeds.captureSaveAllError(game);
        if (logged != null) {
          Throwable root = SavesSeeds.unwrap(logged);
          if (root instanceof MinecraftException) {
            return "DoTickLogged:MinecraftException:" + root.getMessage();
          }
          throw new IllegalStateException("unexpected logged lock error: " + root, logged);
        }
      } else if (viaSaveAll) {
        game.stopServer();
      } else if (viaUnload) {
        game.queueChunkUnload(dim, cx, cz);
        game.tickServer();
      } else {
        w.checkSessionLock();
      }
      return "OK";
    } catch (Throwable error) {
      Throwable root = SavesSeeds.unwrap(error);
      if (root instanceof MinecraftException) {
        return "MinecraftException:" + root.getMessage();
      }
      throw new IllegalStateException("unexpected lock exception: " + root, error);
    }
  }

  static void createAndUseMap(MinecraftServer server, WorldServer w, int mapId, int xCenter,
      int zCenter, byte mapDim, byte scale, byte[] colors, String holderUsername) {
    String name = "map_" + mapId;
    MapData data = new MapData(name);
    data.field_28164_b = xCenter;
    data.field_28163_c = zCenter;
    data.field_28162_d = mapDim;
    data.field_28161_e = scale;
    System.arraycopy(colors, 0, data.field_28160_f, 0,
        Math.min(colors.length, data.field_28160_f.length));
    data.func_28146_a();
    w.func_28102_a(name, data);
    if (holderUsername != null) {
      EntityPlayerMP player = server.configManager.getPlayerEntity(holderUsername);
      if (player != null) {
        ItemStack stack = new ItemStack(358, 1, mapId);
        Item.field_28021_bb.func_28018_a(stack, w, player, 0, true);
        Item.field_28021_bb.func_28022_b(stack, w, player);
        Item.field_28021_bb.func_28022_b(stack, w, player);
      }
    }
  }

  static void markMapDirty(WorldServer w, String mapName) {
    MapData data = (MapData) w.func_28103_a(MapData.class, mapName);
    if (data == null) {
      throw new IllegalStateException("missing map: " + mapName);
    }
    data.func_28146_a();
  }
}
