import java.io.File;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.AnvilSaveConverter;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.FoodStats;
import net.minecraft.src.IProgressUpdate;
import net.minecraft.src.ItemInWorldManager;
import net.minecraft.src.ItemStack;
import net.minecraft.src.MapData;
import net.minecraft.src.PotionEffect;
import net.minecraft.src.WorldServer;

/** Player, MapData, and AnvilSaveConverter helpers for the mapped Minecraft 1.2.5 save twin. */
final class MappedSaves125PlayerOps {
  private MappedSaves125PlayerOps() {
  }

  static void createAndLogin(MinecraftServer server, WorldServer overworld, String username,
      double x, double y, double z, float yaw, float pitch, double mx, double my, double mz,
      int health, float fallDistance, int[] bedSpawn, int[][] mainSlots, int[][] armorSlots) {
    EntityPlayerMP player =
        new EntityPlayerMP(server, overworld, username, new ItemInWorldManager(overworld));
    player.playerNetServerHandler = MappedSaves125Net.create();
    player.setLocationAndAngles(x, y, z, yaw, pitch);
    player.motionX = mx;
    player.motionY = my;
    player.motionZ = mz;
    player.setEntityHealth(health);
    player.onGround = true;
    SavesSeeds.writeFloat(player, Entity.class, "fallDistance", fallDistance);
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

  static void configure125(MinecraftServer server, String username, int foodLevel,
      float saturation, float exhaustion, int foodTimer, int xpLevel, int xpTotal,
      float xpProgress, int gameType, boolean allowFly, boolean flying, int[][] mainEnchants,
      int[][] potions) {
    EntityPlayerMP player = server.configManager.getPlayerEntity(username);
    FoodStats food = player.getFoodStats();
    SavesSeeds.writeInt(food, FoodStats.class, "foodLevel", foodLevel);
    SavesSeeds.writeFloat(food, FoodStats.class, "foodSaturationLevel", saturation);
    SavesSeeds.writeFloat(food, FoodStats.class, "foodExhaustionLevel", exhaustion);
    SavesSeeds.writeInt(food, FoodStats.class, "foodTimer", foodTimer);
    player.experienceLevel = xpLevel;
    player.experienceTotal = xpTotal;
    player.experience = xpProgress;
    player.itemInWorldManager.toggleGameType(gameType);
    player.capabilities.allowFlying = allowFly;
    player.capabilities.isFlying = flying;
    for (int[] e : mainEnchants) {
      MappedSaves125WorldOps.applyEnchants(player.inventory.mainInventory[e[0]],
          new int[][] {{e[1], e[2]}});
    }
    for (int[] p : potions) {
      player.addPotionEffect(new PotionEffect(p[0], p[1], p[2]));
    }
  }

  static void createMapData(WorldServer w, int xCenter, int zCenter, byte mapDim, byte scale,
      byte[] colors) {
    int id = w.getUniqueDataId("map");
    String name = "map_" + id;
    MapData data = new MapData(name);
    data.xCenter = xCenter;
    data.zCenter = zCenter;
    data.dimension = mapDim;
    data.scale = scale;
    System.arraycopy(colors, 0, data.colors, 0, Math.min(colors.length, data.colors.length));
    data.markDirty();
    w.setItemData(name, data);
  }

  static void reloadMapData(WorldServer w, String mapName) {
    MapData data = (MapData) w.loadItemData(MapData.class, mapName);
    if (data == null) {
      throw new IllegalStateException("failed to reload " + mapName);
    }
    data.markDirty();
  }

  static void convertMcRegionToAnvil(File runDirectory) {
    AnvilSaveConverter converter = new AnvilSaveConverter(runDirectory);
    if (!converter.isOldMapFormat("world")) {
      throw new IllegalStateException("expected McRegion seed world to be old map format");
    }
    IProgressUpdate progress = new IProgressUpdate() {
      @Override public void displaySavingString(String s) { }
      @Override public void displayLoadingString(String s) { }
      @Override public void setLoadingProgress(int p) { }
    };
    if (!converter.convertMapFormat("world", progress)) {
      throw new IllegalStateException("AnvilSaveConverter failed on seed world");
    }
  }
}
