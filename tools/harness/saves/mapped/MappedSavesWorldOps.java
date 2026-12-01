import net.minecraft.server.MinecraftServer;
import net.minecraft.src.ChunkCoordinates;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityArrow;
import net.minecraft.src.EntityItem;
import net.minecraft.src.EntityList;
import net.minecraft.src.EntityLiving;
import net.minecraft.src.EntityMinecart;
import net.minecraft.src.EntityPig;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.ItemInWorldManager;
import net.minecraft.src.ItemStack;
import net.minecraft.src.TileEntityChest;
import net.minecraft.src.TileEntityDispenser;
import net.minecraft.src.TileEntityFurnace;
import net.minecraft.src.TileEntityMobSpawner;
import net.minecraft.src.TileEntityNote;
import net.minecraft.src.TileEntityRecordPlayer;
import net.minecraft.src.TileEntitySign;
import net.minecraft.src.WorldServer;

/** TileEntity and Entity scripting helpers for the RetroMCP-mapped save twin. */
final class MappedSavesWorldOps {
  private MappedSavesWorldOps() {
  }

  static void setChestSlot(WorldServer w, int x, int y, int z, int slot, int itemId, int count,
      int dmg) {
    TileEntityChest chest = (TileEntityChest) w.getBlockTileEntity(x, y, z);
    chest.setInventorySlotContents(slot, new ItemStack(itemId, count, dmg));
  }

  static void configureFurnace(WorldServer w, int x, int y, int z, int burnTime,
      int currentBurnTime, int cookTime) {
    TileEntityFurnace furnace = (TileEntityFurnace) w.getBlockTileEntity(x, y, z);
    furnace.furnaceBurnTime = burnTime;
    furnace.currentItemBurnTime = currentBurnTime;
    furnace.furnaceCookTime = cookTime;
    furnace.onInventoryChanged();
  }

  static void setFurnaceSlot(WorldServer w, int x, int y, int z, int slot, int itemId, int count,
      int dmg) {
    TileEntityFurnace furnace = (TileEntityFurnace) w.getBlockTileEntity(x, y, z);
    furnace.setInventorySlotContents(slot, new ItemStack(itemId, count, dmg));
    furnace.onInventoryChanged();
  }

  static void configureSign(WorldServer w, int x, int y, int z, String[] lines) {
    TileEntitySign sign = (TileEntitySign) w.getBlockTileEntity(x, y, z);
    for (int index = 0; index < 4; index++) {
      sign.signText[index] = lines[index];
    }
    sign.onInventoryChanged();
  }

  static void configureSpawner(WorldServer w, int x, int y, int z, String mobId, int delay) {
    TileEntityMobSpawner spawner = (TileEntityMobSpawner) w.getBlockTileEntity(x, y, z);
    spawner.setMobID(mobId);
    spawner.delay = delay;
    spawner.onInventoryChanged();
  }

  static void setDispenserSlot(WorldServer w, int x, int y, int z, int slot, int itemId,
      int count, int dmg) {
    TileEntityDispenser trap = (TileEntityDispenser) w.getBlockTileEntity(x, y, z);
    trap.setInventorySlotContents(slot, new ItemStack(itemId, count, dmg));
  }

  static void configureNoteBlock(WorldServer w, int x, int y, int z, byte note) {
    TileEntityNote music = (TileEntityNote) w.getBlockTileEntity(x, y, z);
    music.note = note;
    music.onInventoryChanged();
  }

  static void configureJukebox(WorldServer w, int x, int y, int z, int recordId) {
    TileEntityRecordPlayer jukebox = (TileEntityRecordPlayer) w.getBlockTileEntity(x, y, z);
    jukebox.field_28009_a = recordId;
    jukebox.onInventoryChanged();
  }

  static void spawnDroppedItem(WorldServer w, double x, double y, double z, int itemId, int count,
      int damage, int age, int pickupDelay) {
    EntityItem item = new EntityItem(w, x, y, z, new ItemStack(itemId, count, damage));
    item.age = age;
    item.delayBeforeCanPickup = pickupDelay;
    if (!w.entityJoinedWorld(item)) {
      throw new IllegalStateException("failed to spawn Item");
    }
  }

  static void spawnArrow(WorldServer w, double x, double y, double z, double mx, double my,
      double mz, boolean playerPickup, int shake) {
    EntityArrow arrow = new EntityArrow(w, x, y, z);
    arrow.motionX = mx;
    arrow.motionY = my;
    arrow.motionZ = mz;
    arrow.field_28012_a = playerPickup;
    arrow.arrowShake = shake;
    if (!w.entityJoinedWorld(arrow)) {
      throw new IllegalStateException("failed to spawn Arrow");
    }
  }

  static void spawnMinecart(WorldServer w, double x, double y, double z, int type, int fuel,
      double pushX, double pushZ, int[][] cargoSlots) {
    EntityMinecart cart = new EntityMinecart(w, x, y, z, type);
    cart.fuel = fuel;
    cart.pushX = pushX;
    cart.pushZ = pushZ;
    for (int[] s : cargoSlots) {
      cart.setInventorySlotContents(s[0], new ItemStack(s[1], s[2], s[3]));
    }
    if (!w.entityJoinedWorld(cart)) {
      throw new IllegalStateException("failed to spawn Minecart");
    }
  }

  static void spawnMob(WorldServer w, String entityName, double x, double y, double z, float yaw,
      int health, boolean saddled) {
    EntityLiving mob = (EntityLiving) EntityList.createEntityInWorld(entityName, w);
    mob.setLocationAndAngles(x, y, z, yaw, 0F);
    mob.health = health;
    if (saddled && mob instanceof EntityPig) {
      ((EntityPig) mob).setSaddled(true);
    }
    if (!w.entityJoinedWorld(mob)) {
      throw new IllegalStateException("failed to spawn " + entityName);
    }
  }

  static void createAndLoginPlayer(MinecraftServer server, WorldServer overworld, String username,
      double x, double y, double z, float yaw, float pitch, double mx, double my, double mz,
      int health, float fallDistance, int[] bedSpawn, int[][] mainSlots, int[][] armorSlots) {
    EntityPlayerMP player =
        new EntityPlayerMP(server, overworld, username, new ItemInWorldManager(overworld));
    player.playerNetServerHandler = MappedSavesNet.create();
    player.setLocationAndAngles(x, y, z, yaw, pitch);
    player.motionX = mx;
    player.motionY = my;
    player.motionZ = mz;
    player.health = health;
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

  static void reloadAndLoginPlayer(MinecraftServer server, WorldServer overworld, String username) {
    EntityPlayerMP player =
        new EntityPlayerMP(server, overworld, username, new ItemInWorldManager(overworld));
    player.playerNetServerHandler = MappedSavesNet.create();
    server.configManager.readPlayerDataFromFile(player);
    server.configManager.playerLoggedIn(player);
  }

  static void logoutPlayer(MinecraftServer server, String username) {
    EntityPlayerMP player = server.configManager.getPlayerEntity(username);
    if (player == null) {
      throw new IllegalStateException("player not logged in: " + username);
    }
    server.configManager.playerLoggedOut(player);
  }
}
