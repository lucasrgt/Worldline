import net.minecraft.src.BlockPistonMoving;
import net.minecraft.src.Enchantment;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityArrow;
import net.minecraft.src.EntityEnderman;
import net.minecraft.src.EntityItem;
import net.minecraft.src.EntityList;
import net.minecraft.src.EntityLiving;
import net.minecraft.src.EntityMinecart;
import net.minecraft.src.EntityPig;
import net.minecraft.src.EntityTameable;
import net.minecraft.src.EntityVillager;
import net.minecraft.src.ItemStack;
import net.minecraft.src.TileEntityBrewingStand;
import net.minecraft.src.TileEntityChest;
import net.minecraft.src.TileEntityDispenser;
import net.minecraft.src.TileEntityFurnace;
import net.minecraft.src.TileEntityMobSpawner;
import net.minecraft.src.TileEntityNote;
import net.minecraft.src.TileEntityPiston;
import net.minecraft.src.TileEntityRecordPlayer;
import net.minecraft.src.TileEntitySign;
import net.minecraft.src.WorldServer;

/** TileEntity and Entity scripting helpers for the RetroMCP-mapped 1.2.5 save twin. */
final class MappedSaves125WorldOps {
  private MappedSaves125WorldOps() {
  }

  static void setChestSlot(WorldServer w, int x, int y, int z, int slot, int itemId, int count,
      int dmg, int[][] enchants) {
    TileEntityChest chest = (TileEntityChest) w.getBlockTileEntity(x, y, z);
    ItemStack stack = new ItemStack(itemId, count, dmg);
    applyEnchants(stack, enchants);
    chest.setInventorySlotContents(slot, stack);
  }

  static void applyEnchants(ItemStack stack, int[][] enchants) {
    if (enchants == null) {
      return;
    }
    for (int[] e : enchants) {
      stack.addEnchantment(Enchantment.enchantmentsList[e[0]], e[1]);
    }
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
    jukebox.record = recordId;
    jukebox.onInventoryChanged();
  }

  static void configureBrewingStand(WorldServer w, int x, int y, int z, int brewTime) {
    TileEntityBrewingStand stand = (TileEntityBrewingStand) w.getBlockTileEntity(x, y, z);
    SavesSeeds.writeInt(stand, TileEntityBrewingStand.class, "brewTime", brewTime);
    stand.onInventoryChanged();
  }

  static void setBrewingSlot(WorldServer w, int x, int y, int z, int slot, int itemId, int count,
      int dmg) {
    TileEntityBrewingStand stand = (TileEntityBrewingStand) w.getBlockTileEntity(x, y, z);
    stand.setInventorySlotContents(slot, new ItemStack(itemId, count, dmg));
    stand.onInventoryChanged();
  }

  static void placeMovingPiston(WorldServer w, int x, int y, int z, int storedBlockId,
      int storedMeta, int facing, boolean extending, boolean renderHead, float progress) {
    w.setBlockAndMetadataWithNotify(x, y, z, 36, facing);
    TileEntityPiston piston = (TileEntityPiston) BlockPistonMoving.getTileEntity(
        storedBlockId, storedMeta, facing, extending, renderHead);
    SavesSeeds.writeFloat(piston, TileEntityPiston.class, "progress", progress);
    SavesSeeds.writeFloat(piston, TileEntityPiston.class, "lastProgress", progress);
    w.setBlockTileEntity(x, y, z, piston);
  }

  static void spawnDroppedItem(WorldServer w, double x, double y, double z, int itemId, int count,
      int damage, int age, int pickupDelay, int[][] enchants) {
    ItemStack stack = new ItemStack(itemId, count, damage);
    applyEnchants(stack, enchants);
    EntityItem item = new EntityItem(w, x, y, z, stack);
    item.age = age;
    item.delayBeforeCanPickup = pickupDelay;
    if (!w.spawnEntityInWorld(item)) {
      throw new IllegalStateException("failed to spawn Item");
    }
  }

  static void spawnArrow(WorldServer w, double x, double y, double z, double mx, double my,
      double mz, boolean playerPickup, int shake) {
    EntityArrow arrow = new EntityArrow(w, x, y, z);
    arrow.motionX = mx;
    arrow.motionY = my;
    arrow.motionZ = mz;
    arrow.doesArrowBelongToPlayer = playerPickup;
    arrow.arrowShake = shake;
    arrow.setDamage(2.5D);
    if (!w.spawnEntityInWorld(arrow)) {
      throw new IllegalStateException("failed to spawn Arrow");
    }
  }

  static void spawnMinecart(WorldServer w, double x, double y, double z, int type, int fuel,
      double pushX, double pushZ, int[][] cargoSlots) {
    EntityMinecart cart = new EntityMinecart(w, x, y, z, type);
    SavesSeeds.writeInt(cart, EntityMinecart.class, "fuel", fuel);
    cart.pushX = pushX;
    cart.pushZ = pushZ;
    for (int[] s : cargoSlots) {
      cart.setInventorySlotContents(s[0], new ItemStack(s[1], s[2], s[3]));
    }
    if (!w.spawnEntityInWorld(cart)) {
      throw new IllegalStateException("failed to spawn Minecart");
    }
  }

  static void spawnMob(WorldServer w, String entityName, double x, double y, double z, float yaw,
      int health, boolean saddled) {
    EntityLiving mob = (EntityLiving) EntityList.createEntityByName(entityName, w);
    mob.setLocationAndAngles(x, y, z, yaw, 0F);
    mob.setEntityHealth(health);
    if (saddled && mob instanceof EntityPig) {
      ((EntityPig) mob).setSaddled(true);
    }
    if (!w.spawnEntityInWorld(mob)) {
      throw new IllegalStateException("failed to spawn " + entityName);
    }
  }

  static void spawn125Entity(WorldServer w, String entityName, double x, double y, double z,
      float yaw, int health, int variant, String owner) {
    Entity entity = EntityList.createEntityByName(entityName, w);
    entity.setLocationAndAngles(x, y, z, yaw, 0F);
    if (entity instanceof EntityLiving) {
      ((EntityLiving) entity).setEntityHealth(health);
    }
    if (entity instanceof EntityVillager) {
      ((EntityVillager) entity).setProfession(variant);
    }
    if (entity instanceof EntityEnderman && variant > 0) {
      ((EntityEnderman) entity).setCarried(variant);
      ((EntityEnderman) entity).setCarryingData(0);
    }
    if (entity instanceof EntityTameable && owner != null) {
      ((EntityTameable) entity).setTamed(true);
      ((EntityTameable) entity).setOwner(owner);
    }
    if (!w.spawnEntityInWorld(entity)) {
      throw new IllegalStateException("failed to spawn " + entityName);
    }
  }
}
