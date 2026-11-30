import java.io.File;
import net.minecraft.server.MinecraftServer;

/** Official-JAR 1.2.5 Player, MapData, and AnvilSaveConverter helpers matching mappings.tiny. */
final class OfficialSaves125PlayerOps {
  private OfficialSaves125PlayerOps() {
  }

  static void createAndLogin(MinecraftServer server, gp overworld, String username, double x,
      double y, double z, float yaw, float pitch, double mx, double my, double mz, int health,
      float fallDistance, int[] bedSpawn, int[][] mainSlots, int[][] armorSlots) {
    gi player = new gi(server, overworld, username, new wd(overworld)); // EntityPlayerMP
    player.a = OfficialSaves125Net.create();
    player.c(x, y, z, yaw, pitch);
    player.bp = mx;
    player.bq = my;
    player.br = mz;
    player.h(health);
    player.bx = true; // onGround
    SavesSeeds.writeFloat(player, tv.class, "bK", fallDistance); // fallDistance
    if (bedSpawn != null) {
      player.a(new cf(bedSpawn[0], bedSpawn[1], bedSpawn[2])); // setSpawnChunk
    }
    for (int[] s : mainSlots) {
      player.k.a[s[0]] = new kp(s[1], s[2], s[3]); // inventory.mainInventory
    }
    for (int[] s : armorSlots) {
      player.k.b[s[0]] = new kp(s[1], s[2], s[3]); // inventory.armorInventory
    }
    server.h.c(player); // configManager.playerLoggedIn
  }

  static void configure125(MinecraftServer server, String username, int foodLevel,
      float saturation, float exhaustion, int foodTimer, int xpLevel, int xpTotal,
      float xpProgress, int gameType, boolean allowFly, boolean flying, int[][] mainEnchants,
      int[][] potions) {
    gi player = server.h.i(username); // getPlayerEntity
    ti food = player.af(); // getFoodStats
    SavesSeeds.writeInt(food, ti.class, "a", foodLevel);
    SavesSeeds.writeFloat(food, ti.class, "b", saturation);
    SavesSeeds.writeFloat(food, ti.class, "c", exhaustion);
    SavesSeeds.writeInt(food, ti.class, "d", foodTimer);
    player.M = xpLevel;
    player.N = xpTotal;
    player.O = xpProgress;
    player.c.a(gameType); // itemInWorldManager.toggleGameType
    player.L.c = allowFly; // capabilities.allowFlying
    player.L.b = flying; // capabilities.isFlying
    for (int[] e : mainEnchants) {
      OfficialSaves125WorldOps.applyEnchants(player.k.a[e[0]], new int[][] {{e[1], e[2]}});
    }
    for (int[] p : potions) {
      player.e(new zv(p[0], p[1], p[2])); // addPotionEffect(PotionEffect)
    }
  }

  static void createMapData(gp w, int xCenter, int zCenter, byte mapDim, byte scale,
      byte[] colors) {
    int id = w.b("map"); // getUniqueDataId
    String name = "map_" + id;
    km data = new km(name); // MapData
    data.b = xCenter;
    data.c = zCenter;
    data.d = mapDim;
    data.e = scale;
    System.arraycopy(colors, 0, data.f, 0, Math.min(colors.length, data.f.length));
    data.a(); // markDirty
    w.a(name, data); // setItemData
  }

  static void reloadMapData(gp w, String mapName) {
    km data = (km) w.a(km.class, mapName); // loadItemData
    if (data == null) {
      throw new IllegalStateException("failed to reload " + mapName);
    }
    data.a(); // markDirty
  }

  static void convertMcRegionToAnvil(File runDirectory) {
    iz converter = new iz(runDirectory); // AnvilSaveConverter
    if (!converter.a("world")) { // isOldMapFormat
      throw new IllegalStateException("expected McRegion seed world to be old map format");
    }
    aam progress = new aam() { // IProgressUpdate
      @Override public void a(String s) { }
      @Override public void b(String s) { }
      @Override public void a(int p) { }
    };
    if (!converter.a("world", progress)) { // convertMapFormat
      throw new IllegalStateException("AnvilSaveConverter failed on seed world");
    }
  }
}
